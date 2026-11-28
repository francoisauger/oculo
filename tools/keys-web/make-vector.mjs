// node make-vector.mjs: a fixed sealing done by the very bundle the page ships (common/src/main/assets/oculo/keys/seal.js),
// so the Java unit test (KeyPairingTest) proves the TV opens what the phone seals. Fake key string, fixed keys and nonce:
// test data only. Needs no npm install (the TV's public key comes from Node's own crypto).
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { createECDH } from 'node:crypto';
import vm from 'node:vm';

const here = dirname(fileURLToPath(import.meta.url));
const bundle = readFileSync(join(here, '../../common/src/main/assets/oculo/keys/seal.js'), 'utf8');
const sandbox = { window: {}, btoa, atob, crypto: globalThis.crypto, Uint8Array, TextEncoder };
vm.runInNewContext(bundle, sandbox);
const api = sandbox.window.OculoSeal;

const hex = (h) => Uint8Array.from(h.match(/../g).map((x) => parseInt(x, 16)));
const tvSecretHex = '1f2e3d4c5b6a79881f2e3d4c5b6a79881f2e3d4c5b6a79881f2e3d4c5b6a7988';
const ecdh = createECDH('prime256v1');
ecdh.setPrivateKey(Buffer.from(tvSecretHex, 'hex'));
const tvPub = api.b64u(new Uint8Array(ecdh.getPublicKey(null, 'uncompressed')));
const session = 'test-session-0001';
const plaintext = JSON.stringify({ v: 1, code: 'K7QM4XHP', name: 'gemini', key: 'FAKE-test-key-0123456789abcdef' });
const sealed = api.seal(tvPub, session, plaintext,
  hex('0102030405060708091011121314151617181920212223242526272829303132'), hex('a1a2a3a4a5a6a7a8a9aaabac'));
const dir = join(here, '../../common/src/test/resources/oculo/keys');
mkdirSync(dir, { recursive: true });
const out = join(dir, 'seal-vector.json');
writeFileSync(out, JSON.stringify({ tvSecretHex, tvPub, session, plaintext, sealed }, null, 2) + '\n');
console.log('wrote', out);
