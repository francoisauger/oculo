package com.liskovsoft.smartyoutubetv2.common.oculo.ai.keys;

import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigInteger;
import java.security.AlgorithmParameters;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** The pairing protocol: the TV opens what the page's seal.js sealed (a vector made by the shipped bundle). */
public class KeyPairingTest {
    static final String FAKE = "FAKE-test-key-0123456789abcdef";

    static JSONObject vector() throws Exception {
        try (InputStream in = KeyPairingTest.class.getResourceAsStream("/oculo/keys/seal-vector.json")) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                b.write(buf, 0, n);
            }
            return new JSONObject(new String(b.toByteArray(), "UTF-8"));
        }
    }

    private static KeyPairing fromVector(JSONObject v, long expiresAt) throws Exception {
        return KeyPairing.forTest(new BigInteger(v.getString("tvSecretHex"), 16), v.getString("tvPub"), v.getString("session"),
                "K7QM4XHP", "gemini", expiresAt);
    }

    /** The phone's side in Java (what seal.js and tools/provision-key.mjs do), for the other tests. */
    static JSONObject seal(String tvPubB64u, String session, String plaintext) throws Exception {
        AlgorithmParameters ap = AlgorithmParameters.getInstance("EC");
        ap.init(new ECGenParameterSpec("secp256r1"));
        ECParameterSpec params = ap.getParameterSpec(ECParameterSpec.class);
        byte[] tvPub = B64u.decode(tvPubB64u);
        PublicKey tv = KeyPairing.decodePoint(tvPub, params);
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair e = g.generateKeyPair();
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(e.getPrivate());
        ka.doPhase(tv, true);
        byte[] ePub = KeyPairing.encodePoint(((ECPublicKey) e.getPublic()).getW());
        byte[] salt = new byte[130];
        System.arraycopy(tvPub, 0, salt, 0, 65);
        System.arraycopy(ePub, 0, salt, 65, 65);
        byte[] key = KeyPairing.hkdf(ka.generateSecret(), salt, "oculo key v1".getBytes("UTF-8"), 32);
        byte[] nonce = new byte[12];
        new SecureRandom().nextBytes(nonce);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        c.updateAAD(session.getBytes("UTF-8"));
        byte[] ct = c.doFinal(plaintext.getBytes("UTF-8"));
        return new JSONObject().put("e", B64u.encode(ePub)).put("n", B64u.encode(nonce)).put("c", B64u.encode(ct));
    }

    static String inner(String code, String key) throws Exception {
        return new JSONObject().put("v", 1).put("code", code).put("name", "gemini").put("key", key).toString();
    }

    @Test
    public void opensWhatTheShippedPageSealed() throws Exception {
        JSONObject v = vector();
        KeyPairing p = fromVector(v, Long.MAX_VALUE);
        assertEquals(v.getString("tvPub"), p.publicKey());
        JSONObject s = v.getJSONObject("sealed");
        assertEquals(v.getString("plaintext"), p.open(s.getString("e"), s.getString("n"), s.getString("c")));
    }

    @Test
    public void theShippedPagesBoxIsAcceptedWithItsCode() throws Exception {
        // The vector's box carries the code "K7QM4XHP" and a fake key: the whole submission goes through.
        JSONObject v = vector();
        KeyPairing p = fromVector(v, Long.MAX_VALUE);
        KeyPairing.Verdict r = p.submit(v.getJSONObject("sealed"), 0);
        assertEquals(KeyPairing.Status.OK, r.status);
        assertEquals(FAKE, r.key);
    }

    @Test
    public void theShippedPagesBoxIsAWrongCodeForAnotherSessionCode() throws Exception {
        JSONObject v = vector();
        KeyPairing p = KeyPairing.forTest(new BigInteger(v.getString("tvSecretHex"), 16), v.getString("tvPub"), v.getString("session"),
                "ZZZZ9999", "gemini", Long.MAX_VALUE);
        KeyPairing.Verdict r = p.submit(v.getJSONObject("sealed"), 0);
        assertEquals(KeyPairing.Status.WRONG_CODE, r.status);
        assertEquals(KeyPairing.MAX_WRONG - 1, r.left);
        assertNull(r.key);
    }

    @Test
    public void acceptsTheRightCodeTypedLoosely() throws Exception {
        KeyPairing p = KeyPairing.create("gemini", new SecureRandom(), 0);
        String typed = p.displayCode().toLowerCase().replace('0', 'o').replace('1', 'l');
        KeyPairing.Verdict r = p.submit(seal(p.publicKey(), p.session(), inner(typed, "  " + FAKE + "\n")), 1000);
        assertEquals(KeyPairing.Status.OK, r.status);
        assertEquals(FAKE, r.key);
        assertTrue(!r.toString().contains(FAKE));
    }

    @Test
    public void wrongCodesLockTheSession() throws Exception {
        KeyPairing p = KeyPairing.create("gemini", new SecureRandom(), 0);
        String wrong = p.code().charAt(0) == 'A' ? "BBBBBBBB" : "AAAAAAAA";
        for (int i = 1; i < KeyPairing.MAX_WRONG; i++) {
            KeyPairing.Verdict r = p.submit(seal(p.publicKey(), p.session(), inner(wrong, FAKE)), 1);
            assertEquals(KeyPairing.Status.WRONG_CODE, r.status);
            assertEquals(KeyPairing.MAX_WRONG - i, r.left);
        }
        assertEquals(KeyPairing.Status.LOCKED, p.submit(seal(p.publicKey(), p.session(), inner(wrong, FAKE)), 1).status);
        // even the right code is refused now
        assertEquals(KeyPairing.Status.LOCKED, p.submit(seal(p.publicKey(), p.session(), inner(p.code(), FAKE)), 1).status);
    }

    @Test
    public void garbageAndForeignBoxesCountAsWrong() throws Exception {
        KeyPairing p = KeyPairing.create("gemini", new SecureRandom(), 0);
        KeyPairing other = KeyPairing.create("gemini", new SecureRandom(), 0);
        assertEquals(KeyPairing.Status.WRONG_CODE, p.submit(new JSONObject(), 1).status);
        assertEquals(KeyPairing.Status.WRONG_CODE, p.submit(new JSONObject().put("e", "!!").put("n", "x").put("c", "y"), 1).status);
        // sealed for another TV key, or for another session id
        assertEquals(KeyPairing.Status.WRONG_CODE, p.submit(seal(other.publicKey(), p.session(), inner(p.code(), FAKE)), 1).status);
        assertEquals(KeyPairing.Status.WRONG_CODE, p.submit(seal(p.publicKey(), other.session(), inner(p.code(), FAKE)), 1).status);
        assertEquals(1, KeyPairing.MAX_WRONG - p.wrongAttempts());
    }

    @Test
    public void wrongNameFormatExpiryAndClose() throws Exception {
        KeyPairing p = KeyPairing.create("gemini", new SecureRandom(), 0);
        String wrongName = new JSONObject().put("v", 1).put("code", p.code()).put("name", "other").put("key", FAKE).toString();
        assertEquals(KeyPairing.Status.WRONG_CODE, p.submit(seal(p.publicKey(), p.session(), wrongName), 1).status);
        KeyPairing.Verdict f = p.submit(seal(p.publicKey(), p.session(), inner(p.code(), "not a key")), 1);
        assertEquals(KeyPairing.Status.FORMAT, f.status);
        assertEquals(1, p.wrongAttempts()); // a bad paste is not an attempt
        assertEquals(KeyPairing.Status.EXPIRED, p.submit(seal(p.publicKey(), p.session(), inner(p.code(), FAKE)), KeyPairing.TTL_MS + 1).status);
        p.close();
        assertEquals(KeyPairing.Status.LOCKED, p.submit(seal(p.publicKey(), p.session(), inner(p.code(), FAKE)), 1).status);
    }

    @Test
    public void rejectsPointsOffTheCurve() throws Exception {
        KeyPairing p = KeyPairing.create("gemini", new SecureRandom(), 0);
        byte[] pt = B64u.decode(p.publicKey());
        pt[64] ^= 1; // y changed: not on P-256 any more
        AlgorithmParameters ap = AlgorithmParameters.getInstance("EC");
        ap.init(new ECGenParameterSpec("secp256r1"));
        try {
            KeyPairing.decodePoint(pt, ap.getParameterSpec(ECParameterSpec.class));
            fail();
        } catch (java.security.GeneralSecurityException expected) {
            // ok
        }
    }

    @Test
    public void codesAndSessionsAreRandom() throws Exception {
        SecureRandom r = new SecureRandom();
        KeyPairing a = KeyPairing.create("gemini", r, 0);
        KeyPairing b = KeyPairing.create("gemini", r, 0);
        assertNotEquals(a.code(), b.code());
        assertNotEquals(a.session(), b.session());
        assertNotEquals(a.publicKey(), b.publicKey());
        assertEquals(8, a.code().length());
        assertTrue(a.code().matches("[0-9A-HJKMNP-TV-Z]{8}"));
        assertTrue(a.displayCode().matches("[0-9A-Z]{4}-[0-9A-Z]{4}"));
        assertEquals(65, B64u.decode(a.publicKey()).length);
        assertEquals("01234567", KeyPairing.normalize(" o1-2 3 4\n5-6 7"));
        assertEquals("011", KeyPairing.normalize("OIL"));
    }
}
