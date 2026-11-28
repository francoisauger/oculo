// The phone page's sealing (OCULO.md « AI key, voice and smart search »): the key is encrypted in the page, to the TV's one-time public
// key, because the page is served over plain HTTP where the browser's WebCrypto (crypto.subtle) is not available.
// crypto.getRandomValues IS available on plain HTTP; noble uses it for every random byte.
//
//   ECIES on P-256: ephemeral key pair e; shared = x(e * TV)
//   key   = HKDF-SHA256(ikm = shared, salt = TVpub || Epub, info = "oculo key v1", 32 bytes)
//   box   = AES-256-GCM(key, nonce 12 random bytes, aad = session id, plaintext)
//
// The TV side is KeyPairing.open (Java, standard JCA). Keep both in step.
import { p256 } from '@noble/curves/nist.js';
import { gcm } from '@noble/ciphers/aes.js';
import { hkdf } from '@noble/hashes/hkdf.js';
import { sha256 } from '@noble/hashes/sha2.js';
import { randomBytes, utf8ToBytes, concatBytes } from '@noble/hashes/utils.js';

const INFO = 'oculo key v1';

function b64u(bytes) {
  let s = '';
  for (let i = 0; i < bytes.length; i++) s += String.fromCharCode(bytes[i]);
  return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function unb64u(s) {
  const b = atob(s.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((s.length + 3) % 4));
  const out = new Uint8Array(b.length);
  for (let i = 0; i < b.length; i++) out[i] = b.charCodeAt(i);
  return out;
}

/**
 * Seals {@code plaintext} (a string) to the TV's public key (base64url, uncompressed P-256 point, 65 bytes).
 * Returns {e, n, c}: the ephemeral public key, the nonce and the ciphertext with its tag, all base64url.
 * {@code ephSecret} and {@code nonce} are for test vectors only.
 */
function seal(tvPubB64u, sessionId, plaintext, ephSecret, nonce) {
  const tv = unb64u(tvPubB64u);
  p256.Point.fromBytes(tv).assertValidity(); // throws on a point that is not on the curve
  const esk = ephSecret || p256.utils.randomSecretKey();
  const epub = p256.getPublicKey(esk, false);
  const shared = p256.getSharedSecret(esk, tv, true).slice(1); // x coordinate, 32 bytes
  const key = hkdf(sha256, shared, concatBytes(tv, epub), utf8ToBytes(INFO), 32);
  const n = nonce || randomBytes(12);
  const c = gcm(key, n, utf8ToBytes(sessionId)).encrypt(utf8ToBytes(plaintext));
  key.fill(0);
  shared.fill(0);
  return { e: b64u(epub), n: b64u(n), c: b64u(c) };
}

const api = { seal, b64u, unb64u };
if (typeof window !== 'undefined') window.OculoSeal = api;
export default api;
