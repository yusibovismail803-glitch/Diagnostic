/* Paroli — шифрование хранилища (AES-256-GCM + PBKDF2-SHA256).
 *
 * Схема:
 *   DEK — случайный ключ 32 байта, им зашифрованы записи.
 *   DEK обёрнут двумя способами:
 *     1) ключом Android Keystore (неэкспортируемый, привязан к устройству)
 *        — приложение и автозаполнение открываются без мастер-пароля;
 *     2) ключом из мастер-пароля (PBKDF2-SHA256, 210 000 итераций)
 *        — переносимый ключ для другого устройства.
 *   Смена мастер-пароля перешифровывает только обёртку DEK: сами записи
 *   и их IV остаются как были.
 *
 * В SharedPreferences / localStorage лежит только конверт с шифротекстом.
 *
 * Формат конверта (JSON-строка):
 *   {"v":1,"alg":"A256GCM",
 *    "iv":"b64","ct":"b64",           // записи
 *    "k":"b64"|null,                  // DEK, запечатанный ключом Keystore
 *    "p":"b64"|null,"piv":"b64"|null, // DEK, зашифрованный ключом из пароля
 *    "kdf":{"iter":210000,"salt":"b64"}|null,
 *    "check":"b64"|null}              // HMAC: проверка пароля без расшифровки
 *
 * Криптопримитивы приходят извне (provider), чтобы один и тот же код работал
 * и в браузере (WebCrypto), и в Android WebView (нативные примитивы через мост).
 */
function createVaultCrypto(opts) {
  "use strict";
  opts = opts || {};
  var provider = opts.provider;
  var device = opts.device || null;      // {available(), seal(b64), open(blob)}
  var ITERATIONS = opts.iterations || 210000;
  var MAGIC = "paroli.vault.v1";

  if (!provider) throw new Error("no-provider");

  /* ---------- кодировки ---------- */
  function toB64(bytes) {
    var s = "", i;
    bytes = new Uint8Array(bytes);
    for (i = 0; i < bytes.length; i++) s += String.fromCharCode(bytes[i]);
    return btoa(s);
  }
  function fromB64(b64) {
    var s = atob(b64 || ""), out = new Uint8Array(s.length), i;
    for (i = 0; i < s.length; i++) out[i] = s.charCodeAt(i);
    return out;
  }
  function randomBytes(n) {
    var b = new Uint8Array(n);
    crypto.getRandomValues(b);
    return b;
  }
  function utf8(text) {
    if (typeof TextEncoder !== "undefined") return new TextEncoder().encode(text);
    var out = [], i, c;
    for (i = 0; i < text.length; i++) {
      c = text.charCodeAt(i);
      if (c < 0x80) out.push(c);
      else if (c < 0x800) out.push(0xc0 | (c >> 6), 0x80 | (c & 63));
      else out.push(0xe0 | (c >> 12), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63));
    }
    return new Uint8Array(out);
  }
  function fromUtf8(buf) {
    if (typeof TextDecoder !== "undefined") return new TextDecoder().decode(new Uint8Array(buf));
    var bytes = new Uint8Array(buf), out = "", i, c;
    for (i = 0; i < bytes.length; i++) {
      c = bytes[i];
      if (c < 0x80) out += String.fromCharCode(c);
      else if (c < 0xe0) out += String.fromCharCode(((c & 31) << 6) | (bytes[++i] & 63));
      else out += String.fromCharCode(((c & 15) << 12) | ((bytes[++i] & 63) << 6) | (bytes[++i] & 63));
    }
    return out;
  }

  /* ---------- примитивы ---------- */
  function derive(password, saltB64, iterations) {
    return Promise.resolve(provider.derive(password, saltB64, iterations)).then(fromB64);
  }
  function aesSeal(keyBytes, ivBytes, text, aad) {
    return Promise.resolve(provider.aesSeal(toB64(keyBytes), toB64(ivBytes), text, aad))
      .then(function (b64) { return b64; });
  }
  function aesOpen(keyBytes, ivB64, ctB64, aad) {
    return Promise.resolve(provider.aesOpen(toB64(keyBytes), ivB64, ctB64, aad))
      .then(function (text) {
        if (text === null || text === undefined) throw new Error("decrypt-failed");
        return text;
      });
  }
  function hmac(keyBytes, text) {
    return Promise.resolve(provider.hmac(toB64(keyBytes), text)).then(function (b64) {
      return b64;
    });
  }

  function deviceAvailable() {
    if (!device || typeof device.available !== "function") return false;
    try { return !!device.available(); } catch (e) { return false; }
  }
  function wrapWithDevice(dek) {
    if (!deviceAvailable() || typeof device.seal !== "function") return Promise.resolve(null);
    return Promise.resolve(device.seal(toB64(dek)))
      .then(function (sealed) { return sealed || null; })
      .catch(function () { return null; });
  }
  function unwrapWithDevice(blob) {
    if (!device || typeof device.open !== "function" || !blob) return Promise.resolve(null);
    return Promise.resolve(device.open(blob))
      .then(function (b64) { return b64 ? fromB64(b64) : null; })
      .catch(function () { return null; });
  }

  /* ---------- конверт ---------- */
  var AAD_DATA = MAGIC + "|data";
  function aadDek(kdf) { return MAGIC + "|dek|" + kdf.iter + "|" + kdf.salt; }
  function checkData(kdf) { return MAGIC + "|check|" + kdf.iter + "|" + kdf.salt; }

  function isEnvelope(raw) {
    if (!raw) return false;
    var t = String(raw).replace(/^\s+/, "");
    if (t.charAt(0) !== "{") return false;
    return t.indexOf('"alg":"A256GCM"') !== -1 || t.indexOf('"alg": "A256GCM"') !== -1;
  }
  function parse(raw) {
    if (!isEnvelope(raw)) return null;
    try {
      var obj = JSON.parse(raw);
      if (obj && obj.alg === "A256GCM" && obj.ct && obj.iv) return obj;
    } catch (e) {}
    return null;
  }
  function envelope(f) {
    return JSON.stringify({
      v: 1, alg: "A256GCM",
      iv: f.iv, ct: f.ct,
      k: f.k || null,
      p: f.p || null, piv: f.piv || null,
      kdf: f.kdf || null, check: f.check || null
    });
  }

  function sealDeviceWith(plain, dek) {
    var key = dek || randomBytes(32);
    var iv = randomBytes(12);
    return Promise.all([
      aesSeal(key, iv, plain, AAD_DATA),
      wrapWithDevice(key)
    ]).then(function (r) {
      return envelope({ iv: toB64(iv), ct: r[0], k: r[1] });
    });
  }

  function sealPassWith(plain, password, dek) {
    if (!password) return Promise.reject(new Error("need-password"));
    var key = dek || randomBytes(32);
    var salt = randomBytes(16);
    var kdf = { iter: ITERATIONS, salt: toB64(salt) };
    var iv = randomBytes(12), piv = randomBytes(12);
    return Promise.all([
      derive(password, kdf.salt, ITERATIONS),
      aesSeal(key, iv, plain, AAD_DATA),
      wrapWithDevice(key)
    ]).then(function (r) {
      var kek = r[0];
      return Promise.all([
        aesSeal(kek, piv, toB64(key), aadDek(kdf)),
        hmac(kek, checkData(kdf))
      ]).then(function (rr) {
        return envelope({
          iv: toB64(iv), ct: r[1], k: r[2],
          p: rr[0], piv: toB64(piv),
          kdf: kdf, check: rr[1]
        });
      });
    });
  }

  /* Открыть конверт: сначала Keystore (без ввода), потом мастер-пароль.
   * Возвращает {text, dek, via}. */
  function openEnvelope(raw, password) {
    var env = parse(raw);
    if (!env) return Promise.reject(new Error("not-envelope"));

    var viaDevice = env.k
      ? unwrapWithDevice(env.k).then(function (dek) {
          if (!dek) return null;
          return aesOpen(dek, env.iv, env.ct, AAD_DATA).then(function (text) {
            return { text: text, dek: dek, via: "device" };
          }).catch(function () { return null; });
        })
      : Promise.resolve(null);

    return viaDevice.then(function (res) {
      if (res) return res;
      if (!env.p || !env.kdf) return Promise.reject(new Error("locked"));
      if (!password) return Promise.reject(new Error("need-password"));
      return openWithPassword(env, password).then(function (dek) {
        return aesOpen(dek, env.iv, env.ct, AAD_DATA).then(function (text) {
          return { text: text, dek: dek, via: "pass" };
        });
      });
    });
  }

  function openWithPassword(env, password) {
    return derive(password, env.kdf.salt, env.kdf.iter || ITERATIONS).then(function (kek) {
      return hmac(kek, checkData(env.kdf)).then(function (tag) {
        if (env.check && tag !== env.check) throw new Error("bad-password");
        return aesOpen(kek, env.piv, env.p, aadDek(env.kdf)).catch(function () {
          throw new Error("bad-password");
        });
      }).then(function (dekText) {
        var dekBytes = fromB64(dekText);
        if (dekBytes.length !== 32) throw new Error("bad-password");
        return dekBytes;
      });
    });
  }

  /* Смена мастер-пароля: проверяем старый, перешифровываем только обёртку DEK. */
  function rewrapPassword(raw, newPassword, oldPassword) {
    var env = parse(raw);
    if (!env) return Promise.reject(new Error("not-envelope"));
    if (!newPassword) return Promise.reject(new Error("need-password"));
    if (!oldPassword) return Promise.reject(new Error("need-password"));
    if (!env.p || !env.kdf) return Promise.reject(new Error("no-password-set"));
    return openWithPassword(env, oldPassword).then(function (dek) {
      var salt = randomBytes(16);
      var kdf = { iter: ITERATIONS, salt: toB64(salt) };
      var piv = randomBytes(12);
      return derive(newPassword, kdf.salt, ITERATIONS).then(function (kek) {
        return Promise.all([
          aesSeal(kek, piv, toB64(dek), aadDek(kdf)),
          hmac(kek, checkData(kdf)),
          env.k ? null : wrapWithDevice(dek)
        ]).then(function (rr) {
          return envelope({
            iv: env.iv, ct: env.ct,
            k: env.k || rr[2],
            p: rr[0], piv: toB64(piv),
            kdf: kdf, check: rr[1]
          });
        });
      });
    });
  }

  /* Добавить быстрый вход через Keystore (первый вход по паролю). */
  function attachDevice(raw, password) {
    var env = parse(raw);
    if (!env) return Promise.reject(new Error("not-envelope"));
    if (env.k) return Promise.resolve(raw);
    var dekPromise = password
      ? openWithPassword(env, password)
      : aesOpen(null, env.iv, env.ct, AAD_DATA).then(function () { return null; }).catch(function () { return null; });
    return dekPromise.then(function (dek) {
      if (!dek) return raw;
      return wrapWithDevice(dek).then(function (sealed) {
        if (!sealed) return raw;
        env.k = sealed;
        return JSON.stringify(env);
      });
    });
  }

  /* Перешифровать записи существующим ключом, сохранив обёртки ключа.
   * Так сохранение не прогоняет PBKDF2 заново. */
  function reseal(envRaw, dek, plain) {
    var env = parse(envRaw);
    if (!env) return Promise.reject(new Error("not-envelope"));
    if (!dek) return Promise.reject(new Error("need-key"));
    var iv = randomBytes(12);
    return aesSeal(dek, iv, plain, AAD_DATA).then(function (ct) {
      env.iv = toB64(iv);
      env.ct = ct;
      return JSON.stringify(env);
    });
  }

  /* Записи без мастер-пароля: только Keystore. */
  function sealDeviceOnly(plain) { return sealDeviceWith(plain); }
  function sealWithPassword(plain, password) { return sealPassWith(plain, password); }

  return {
    ITERATIONS: ITERATIONS,
    isEnvelope: isEnvelope,
    parse: parse,
    scopeOf: function (raw) {
      var env = parse(raw);
      if (!env) return null;
      return env.p ? "pass" : "device";
    },
    hasPassword: function (raw) {
      var env = parse(raw);
      return !!(env && env.p);
    },
    sealDevice: sealDeviceOnly,
    sealPass: sealWithPassword,
    reseal: reseal,
    open: openEnvelope,
    rewrapPassword: rewrapPassword,
    attachDevice: attachDevice,
    deviceAvailable: deviceAvailable,
    _toB64: toB64,
    _fromB64: fromB64
  };
}

/* ---------- бэкенды ---------- */

/* Браузер: WebCrypto. */
function webCryptoProvider(subtle) {
  function b2u(b64) {
    var s = atob(b64 || ""), out = new Uint8Array(s.length), i;
    for (i = 0; i < s.length; i++) out[i] = s.charCodeAt(i);
    return out;
  }
  function enc(value) {
    if (typeof value === "string") return new TextEncoder().encode(value);
    return value;
  }
  return {
    derive: function (password, saltB64, iterations) {
      return subtle.importKey("raw", new TextEncoder().encode(password),
        { name: "PBKDF2" }, false, ["deriveBits"])
        .then(function (base) {
          return subtle.deriveBits(
            { name: "PBKDF2", hash: "SHA-256", salt: b2u(saltB64), iterations: iterations },
            base, 256);
        })
        .then(function (bits) { return btoa(String.fromCharCode.apply(null, new Uint8Array(bits))); });
    },
    aesSeal: function (keyB64, ivB64, plain, aad) {
      return subtle.importKey("raw", b2u(keyB64), { name: "AES-GCM" }, false, ["encrypt"])
        .then(function (key) {
          return subtle.encrypt(
            { name: "AES-GCM", iv: b2u(ivB64), additionalData: aad ? new TextEncoder().encode(aad) : undefined },
            key, enc(plain));
        })
        .then(function (ct) { return btoa(String.fromCharCode.apply(null, new Uint8Array(ct))); });
    },
    aesOpen: function (keyB64, ivB64, ctB64, aad) {
      return subtle.importKey("raw", b2u(keyB64), { name: "AES-GCM" }, false, ["decrypt"])
        .then(function (key) {
          return subtle.decrypt(
            { name: "AES-GCM", iv: b2u(ivB64), additionalData: aad ? new TextEncoder().encode(aad) : undefined },
            key, b2u(ctB64));
        })
        .then(function (buf) { return new TextDecoder().decode(new Uint8Array(buf)); })
        .catch(function () { return null; });
    },
    hmac: function (keyB64, data) {
      return subtle.importKey("raw", b2u(keyB64), { name: "HMAC", hash: "SHA-256" }, false, ["sign"])
        .then(function (key) { return subtle.sign("HMAC", key, enc(data)); })
        .then(function (sig) { return btoa(String.fromCharCode.apply(null, new Uint8Array(sig))); });
    }
  };
}

/* Android: нативные примитивы через мост window.Android (Java/Kotlin). */
function bridgeCryptoProvider(bridge) {
  return {
    derive: function (password, saltB64, iterations) {
      return bridge.cryptoDerive(password, saltB64, iterations);
    },
    aesSeal: function (keyB64, ivB64, plain, aad) {
      return bridge.cryptoSeal(keyB64, ivB64, plain, aad || "");
    },
    aesOpen: function (keyB64, ivB64, ctB64, aad) {
      return bridge.cryptoOpen(keyB64, ivB64, ctB64, aad || "");
    },
    hmac: function (keyB64, data) {
      return bridge.cryptoHmac(keyB64, data);
    }
  };
}

if (typeof module !== "undefined" && module.exports) {
  module.exports = { createVaultCrypto: createVaultCrypto, webCryptoProvider: webCryptoProvider, bridgeCryptoProvider: bridgeCryptoProvider };
}
