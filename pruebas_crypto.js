// Проверка vaultcrypto.js в Node (не входит в сборку приложения).
const fs = require('fs');
const vm = require('vm');
const CRYPTO_FILE = __dirname + '/app/src/main/assets/web/vaultcrypto.js';
const { webCryptoProvider } = require(CRYPTO_FILE);

const src = fs.readFileSync(CRYPTO_FILE, 'utf8');
const sandbox = {
  crypto: globalThis.crypto, btoa, atob, TextEncoder, TextDecoder,
  Promise, console, JSON, Uint8Array, Error
};
vm.createContext(sandbox);
vm.runInContext(src, sandbox);
const createVaultCrypto = sandbox.createVaultCrypto;

// Имитация Android Keystore: ключ живёт вне приложения.
const deviceStore = new Map();
const fakeDevice = {
  n: 0,
  available: () => true,
  seal(b64) {
    const id = 'ks' + (++this.n);
    deviceStore.set(id, b64);
    return Promise.resolve(id);
  },
  open(id) { return Promise.resolve(deviceStore.get(id) || null); }
};

let failures = 0;
function assert(cond, msg) {
  if (!cond) { console.error('FAIL — ' + msg); failures++; }
  else console.log('ok — ' + msg);
}

(async () => {
  const plain = JSON.stringify([{ id: 'a', site: 'example.com', login: 'me', password: 'S3cret!' }]);
  const provider = webCryptoProvider(globalThis.crypto.subtle);
  const c1 = createVaultCrypto({ provider, device: fakeDevice, iterations: 1000 });
  const other = createVaultCrypto({ provider, device: null, iterations: 1000 }); // «чужое устройство»

  // 1. Только Keystore
  const env1 = await c1.sealDevice(plain);
  assert(!env1.includes('S3cret') && !env1.includes('example.com'), 'шифротекст не содержит ни сайт, ни пароль');
  const r1 = await c1.open(env1);
  assert(r1.text === plain && r1.via === 'device', 'конверт устройства открывается без пароля');
  let foreign = null;
  try { await other.open(env1, 'x'); } catch (e) { foreign = e.message; }
  assert(foreign !== null, 'без Keystore и без пароля записи недоступны');

  // 2. Мастер-пароль
  const env2 = await c1.sealPass(plain, 'master-parol-1');
  assert(!env2.includes('S3cret'), 'pass-конверт не содержит пароль');
  const r2 = await other.open(env2, 'master-parol-1');
  assert(r2.text === plain && r2.via === 'pass', 'открывается мастер-паролем на другом устройстве');
  const r2b = await c1.open(env2);
  assert(r2b.via === 'device', 'на своём устройстве тот же конверт открывается через Keystore');

  // 3. Неверный пароль
  let bad = null;
  try { await other.open(env2, 'wrong'); } catch (e) { bad = e.message; }
  assert(bad === 'bad-password', 'неверный пароль отклонён (' + bad + ')');

  // 4. Без пароля просим пароль
  const noDeviceEnv = await other.sealPass(plain, 'x');
  let need = null;
  try { await other.open(noDeviceEnv, null); } catch (e) { need = e.message; }
  assert(need === 'need-password' || need === 'locked', 'без пароля просит пароль (' + need + ')');

  // 5. Смена мастер-пароля не трогает шифротекст записей
  const rewrapped = await c1.rewrapPassword(env2, 'master-parol-2', 'master-parol-1');
  const envA = JSON.parse(env2), envB = JSON.parse(rewrapped);
  assert(envA.ct === envB.ct && envA.iv === envB.iv, 'смена пароля не трогает шифротекст записей');
  let old = null;
  try { await other.open(rewrapped, 'master-parol-1'); } catch (e) { old = e.message; }
  assert(old !== null, 'старый пароль после смены не работает');
  const r5 = await other.open(rewrapped, 'master-parol-2');
  assert(r5.text === plain, 'новый пароль открывает те же записи');
  let wrongOld = null;
  try { await c1.rewrapPassword(env2, 'n2', 'не-тот'); } catch (e) { wrongOld = e.message; }
  assert(wrongOld === 'bad-password', 'смена пароля требует верный старый пароль');

  // 6. Подмена шифротекста ловится
  const env3 = JSON.parse(env2);
  const arr = Buffer.from(env3.ct, 'base64');
  arr[0] ^= 0xff;
  env3.ct = arr.toString('base64');
  let tampered = null;
  try { await other.open(JSON.stringify(env3), 'master-parol-1'); } catch (e) { tampered = e.message; }
  assert(tampered !== null, 'испорченный шифротекст не расшифровывается');

  // 7. attachDevice добавляет быстрый вход
  const noDev = await other.sealPass(plain, 'pw');
  const attached = await c1.attachDevice(noDev, 'pw');
  const r7 = await c1.open(attached);
  assert(r7.via === 'device' && JSON.parse(attached).p, 'attachDevice: работают и Keystore, и пароль');

  // 8. Пароль не попадает в конверт
  assert(!env2.includes('master-parol-1') && !rewrapped.includes('master-parol-2'), 'мастер-пароль не попадает в конверт');

  // 9. Разные хранилища с одним паролем дают разные шифротексты (соль/IV)
  const a = JSON.parse(await other.sealPass(plain, 'same'));
  const b = JSON.parse(await other.sealPass(plain, 'same'));
  assert(a.ct !== b.ct && a.kdf.salt !== b.kdf.salt, 'соль и IV свои у каждого хранилища');

  // 10. Экспорт без k открывается только паролем на другом устройстве
  const exported = JSON.parse(await c1.sealPass(plain, 'export-pw'));
  delete exported.k;
  const r10 = await other.open(JSON.stringify(exported), 'export-pw');
  assert(r10.text === plain && r10.via === 'pass', 'экспорт без k открывается паролем на другом устройстве');
  let exportNoPw = null;
  try { await other.open(JSON.stringify(exported)); } catch (e) { exportNoPw = e.message; }
  assert(exportNoPw !== null, 'экспорт без k не открывается без пароля');

  // 11. Снятие мастер-пароля сохраняет доступ по Keystore
  const removed = JSON.parse(await c1.rewrapPassword(env2, 'master-parol-1', 'master-parol-1'));
  delete removed.p; delete removed.piv; delete removed.kdf; delete removed.check;
  const r11 = await c1.open(JSON.stringify(removed));
  assert(r11.text === plain && r11.via === 'device', 'после снятия мастер-пароля Keystore открывает хранилище');

  console.log(failures ? '\nПРОВАЛОВ: ' + failures : '\nвсе проверки пройдены');
  process.exitCode = failures ? 1 : 0;
})();
