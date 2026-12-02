package com.hefesto.paroli;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Хранилище паролей: AES-256-GCM для записей, ключ устройства в Android Keystore.
 *
 * Ключ записей (DEK) случайный, в Keystore лежит только его копия, запечатанная
 * AES-GCM ключом, который физически не покидает устройство. Потеря ключа или
 * сброс приложения означают, что записи без мастер-пароля уже не прочитать —
 * поэтому мастер-пароль (PBKDF2) хранится отдельной обёрткой в том же конверте.
 */
final class VaultStore {

    static final String PREFS = "vault";
    static final String KEY_ENVELOPE = "vault.envelope.v1";
    static final String KEY_LEGACY_ENTRIES = "vault.entries.v1";
    static final String KEY_ALIAS = "paroli.dek.v1";

    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String MAC = "HmacSHA256";
    private static final String AES = "AES/GCM/NoPadding";

    private VaultStore() {
    }

    static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /* ---------- base64 ---------- */
    static String b64(byte[] data) {
        return Base64.encodeToString(data, Base64.NO_WRAP);
    }

    static byte[] unb64(String data) {
        if (data == null || data.isEmpty()) return new byte[0];
        try {
            return Base64.decode(data, Base64.NO_WRAP);
        } catch (Exception e) {
            return new byte[0];
        }
    }

    /* ---------- ключ в Keystore ---------- */
    static boolean hasDeviceKey() {
        try {
            KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
            ks.load(null);
            return ks.containsAlias(KEY_ALIAS);
        } catch (Exception e) {
            return false;
        }
    }

    private static SecretKey deviceKey() {
        try {
            KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
            ks.load(null);
            KeyStore.Entry entry = ks.getEntry(KEY_ALIAS, null);
            if (entry instanceof KeyStore.SecretKeyEntry) {
                return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static SecretKey createDeviceKey() throws Exception {
        KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build();
        gen.init(spec);
        return gen.generateKey();
    }

    /** Запечатать base64-ключ ключом устройства. Возвращает "iv|ct" в base64 или null. */
    static String sealWithDevice(String keyB64) {
        try {
            SecretKey key = deviceKey();
            if (key == null) key = createDeviceKey();
            Cipher cipher = Cipher.getInstance(AES);
            cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] ct = cipher.doFinal(keyB64.getBytes(StandardCharsets.UTF_8));
            return b64(cipher.getIV()) + "|" + b64(ct);
        } catch (Exception e) {
            return null;
        }
    }

    /** Снять защиту с ключа. null, если ключа нет или он не подходит. */
    static String openWithDevice(String blob) {
        if (blob == null || blob.indexOf('|') <= 0) return null;
        try {
            String[] parts = blob.split("\\|", 2);
            SecretKey key = deviceKey();
            if (key == null) return null;
            Cipher cipher = Cipher.getInstance(AES);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, unb64(parts[0])));
            return new String(cipher.doFinal(unb64(parts[1])), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    /* ---------- примитивы для JS ---------- */
    static String derive(String password, String saltB64, int iterations) {
        try {
            javax.crypto.SecretKeyFactory factory = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            javax.crypto.spec.PBEKeySpec spec = new javax.crypto.spec.PBEKeySpec(
                    password.toCharArray(), unb64(saltB64), Math.max(1, iterations), 256);
            return b64(factory.generateSecret(spec).getEncoded());
        } catch (Exception e) {
            return null;
        }
    }

    static String aesSeal(String keyB64, String ivB64, String plain, String aad) {
        try {
            Cipher cipher = Cipher.getInstance(AES);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(unb64(keyB64), "AES"),
                    new GCMParameterSpec(128, unb64(ivB64)));
            if (aad != null && !aad.isEmpty()) cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
            return b64(cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return null;
        }
    }

    static String aesOpen(String keyB64, String ivB64, String ctB64, String aad) {
        try {
            Cipher cipher = Cipher.getInstance(AES);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(unb64(keyB64), "AES"),
                    new GCMParameterSpec(128, unb64(ivB64)));
            if (aad != null && !aad.isEmpty()) cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(unb64(ctB64)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    static String hmac(String keyB64, String text) {
        try {
            Mac mac = Mac.getInstance(MAC);
            mac.init(new SecretKeySpec(unb64(keyB64), MAC));
            return b64(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return null;
        }
    }

    /* ---------- ключ записей из конверта ---------- */
    private static final String MAGIC = "paroli.vault.v1";

    static boolean isEnvelope(String raw) {
        if (raw == null) return false;
        String t = raw.trim();
        if (!t.startsWith("{")) return false;
        return t.contains("\"alg\":\"A256GCM\"") || t.contains("\"alg\": \"A256GCM\"");
    }

    private static String aadData() {
        return MAGIC + "|data";
    }

    /** Ключ записей из обёртки Keystore. null — нужен мастер-пароль. */
    static String deviceKeyFromEnvelope(String raw) {
        try {
            org.json.JSONObject env = new org.json.JSONObject(raw);
            String sealed = env.optString("k", "");
            if (sealed.isEmpty()) return null;
            return openWithDevice(sealed);
        } catch (Exception e) {
            return null;
        }
    }

    /** Расшифровать записи. null — нет доступа (нет ключа или шифротекст испорчен). */
    static String decryptEntries(String raw, String keyB64) {
        if (raw == null) return null;
        if (!isEnvelope(raw)) return raw;
        if (keyB64 == null) return null;
        try {
            org.json.JSONObject env = new org.json.JSONObject(raw);
            return aesOpen(keyB64, env.getString("iv"), env.getString("ct"), aadData());
        } catch (Exception e) {
            return null;
        }
    }

    /** Прочитать записи ключом устройства. Возвращает JSON-массив или null. */
    static String readEntries(Context ctx, String keyB64) {
        String raw = prefs(ctx).getString(KEY_ENVELOPE, null);
        if (raw == null) {
            // До миграции записи могли лежать открытым текстом.
            return prefs(ctx).getString(KEY_LEGACY_ENTRIES, null);
        }
        String key = keyB64 != null ? keyB64 : deviceKeyFromEnvelope(raw);
        return decryptEntries(raw, key);
    }

    /** Зашифровать записи и записать конверт, сохранив обёртки ключа. */
    static boolean writeEntries(Context ctx, String plain, String keyB64) {
        if (keyB64 == null) return false;
        String raw = prefs(ctx).getString(KEY_ENVELOPE, null);
        if (raw == null || !isEnvelope(raw)) return false;
        try {
            org.json.JSONObject env = new org.json.JSONObject(raw);
            byte[] iv = new byte[12];
            new SecureRandom().nextBytes(iv);
            String ct = aesSeal(keyB64, b64(iv), plain, aadData());
            if (ct == null) return false;
            env.put("iv", b64(iv));
            env.put("ct", ct);
            return prefs(ctx).edit().putString(KEY_ENVELOPE, env.toString()).commit();
        } catch (Exception e) {
            return false;
        }
    }

    /* ---------- сборка ключа записей ---------- */
    static byte[] randomKey() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return key;
    }

    static void wipe(byte[] data) {
        if (data != null) Arrays.fill(data, (byte) 0);
    }
}
