package com.liskovsoft.smartyoutubetv2.common.oculo.ai.keys;

import org.junit.Test;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** The stored form (OculoAiKeys) with a software AES key standing in for the Keystore's. Fake key strings only. */
public class KeyBoxTest {
    private static final String FAKE = "FAKE-test-key-0123456789abcdef";

    private static SecretKey aes() throws Exception {
        KeyGenerator g = KeyGenerator.getInstance("AES");
        g.init(256, new SecureRandom());
        return g.generateKey();
    }

    @Test
    public void roundTrip() throws Exception {
        SecretKey k = aes();
        byte[] blob = KeyBox.seal(k, "gemini", FAKE);
        assertEquals(FAKE, KeyBox.open(k, "gemini", blob));
        // the value is not in the file
        assertFalse(new String(blob, "ISO-8859-1").contains("0123456789"));
        // a fresh IV each time
        assertNotEquals(new String(blob, "ISO-8859-1"), new String(KeyBox.seal(k, "gemini", FAKE), "ISO-8859-1"));
    }

    @Test
    public void refusesWrongKeyNameOrDamage() throws Exception {
        SecretKey k = aes();
        byte[] blob = KeyBox.seal(k, "gemini", FAKE);
        expectFail(() -> KeyBox.open(aes(), "gemini", blob)); // Keystore reset: another key
        expectFail(() -> KeyBox.open(k, "other", blob));      // copied over another name
        byte[] bad = blob.clone();
        bad[bad.length - 1] ^= 1;
        expectFail(() -> KeyBox.open(k, "gemini", bad));
        byte[] magic = blob.clone();
        magic[0] = 'X';
        expectFail(() -> KeyBox.open(k, "gemini", magic));
        expectFail(() -> KeyBox.open(k, "gemini", new byte[5]));
        expectFail(() -> KeyBox.open(k, "gemini", null));
    }

    private interface Op {
        void run() throws Exception;
    }

    private static void expectFail(Op op) throws Exception {
        try {
            op.run();
            fail("expected a GeneralSecurityException");
        } catch (GeneralSecurityException expected) {
            // ok
        }
    }

    @Test
    public void hintShowsOnlyTheLastFour() {
        assertEquals("…cdef", KeyBox.hint(FAKE));
        assertEquals("…", KeyBox.hint("short"));
        assertEquals("…", KeyBox.hint(null));
    }

    @Test
    public void cleanAndPlausible() {
        assertEquals(FAKE, KeyBox.clean("  " + FAKE + "\n"));
        assertEquals(FAKE, KeyBox.clean("\"" + FAKE + "\""));
        assertEquals(FAKE, KeyBox.clean("​" + FAKE.substring(0, 10) + " " + FAKE.substring(10) + " "));
        assertNull(KeyBox.clean(" \n "));
        assertTrue(KeyBox.plausible(FAKE));
        assertTrue(KeyBox.plausible("AQ.placeholder-not-a-real-key"));
        assertFalse(KeyBox.plausible("too-short"));
        assertFalse(KeyBox.plausible("has space inside the key string"));
        assertFalse(KeyBox.plausible("é" + FAKE));
        assertFalse(KeyBox.plausible(null));
    }

    @Test
    public void names() {
        assertTrue(KeyBox.validName("gemini"));
        assertTrue(KeyBox.validName("anthropic_2"));
        assertFalse(KeyBox.validName("../gemini"));
        assertFalse(KeyBox.validName("Gemini"));
        assertFalse(KeyBox.validName(""));
        assertFalse(KeyBox.validName(null));
    }

    @Test
    public void base64url() {
        SecureRandom r = new SecureRandom();
        for (int n = 0; n < 70; n++) {
            byte[] b = new byte[n];
            r.nextBytes(b);
            String s = B64u.encode(b);
            assertFalse(s.contains("=") || s.contains("+") || s.contains("/"));
            assertArrayEquals(b, B64u.decode(s));
        }
        assertEquals("oaKjpKWmp6ipqqus", B64u.encode(new byte[]{(byte) 0xa1, (byte) 0xa2, (byte) 0xa3, (byte) 0xa4, (byte) 0xa5, (byte) 0xa6,
                (byte) 0xa7, (byte) 0xa8, (byte) 0xa9, (byte) 0xaa, (byte) 0xab, (byte) 0xac}));
        try {
            B64u.decode("ab$d");
            fail();
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }
}
