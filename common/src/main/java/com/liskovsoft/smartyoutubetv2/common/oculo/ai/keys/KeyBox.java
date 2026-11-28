package com.liskovsoft.smartyoutubetv2.common.oculo.ai.keys;

import java.nio.charset.Charset;
import java.security.GeneralSecurityException;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The stored form of one API key (OculoAiKeys), pure Java so it is unit-tested on the JVM with a software AES key; on the TV
 * the key is the Android Keystore's (never leaves it). Format: "OAK1" | iv length (1 byte, 12) | iv | AES-256-GCM
 * ciphertext with its 128-bit tag. The additional data binds a blob to its name: a "gemini" blob copied over another
 * name's file does not open.
 */
public final class KeyBox {
    static final Charset UTF_8 = Charset.forName("UTF-8");
    private static final byte[] MAGIC = {'O', 'A', 'K', '1'};
    private static final String TRANSFORM = "AES/GCM/NoPadding";

    private KeyBox() {
    }

    /** Encrypts {@code value}; the IV is chosen by the cipher (the Keystore refuses a caller-chosen one). */
    public static byte[] seal(SecretKey key, String name, String value) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance(TRANSFORM);
        c.init(Cipher.ENCRYPT_MODE, key);
        c.updateAAD(aad(name));
        byte[] plain = value.getBytes(UTF_8);
        byte[] ct;
        try {
            ct = c.doFinal(plain);
        } finally {
            Arrays.fill(plain, (byte) 0);
        }
        byte[] iv = c.getIV();
        if (iv == null || iv.length != 12) {
            throw new GeneralSecurityException("unexpected GCM IV");
        }
        byte[] out = new byte[MAGIC.length + 1 + iv.length + ct.length];
        System.arraycopy(MAGIC, 0, out, 0, MAGIC.length);
        out[MAGIC.length] = (byte) iv.length;
        System.arraycopy(iv, 0, out, MAGIC.length + 1, iv.length);
        System.arraycopy(ct, 0, out, MAGIC.length + 1 + iv.length, ct.length);
        return out;
    }

    /** Decrypts a blob of {@link #seal}; throws on a wrong key, a wrong name, a damaged or foreign file. */
    public static String open(SecretKey key, String name, byte[] blob) throws GeneralSecurityException {
        if (blob == null || blob.length < MAGIC.length + 1 + 12 + 16) {
            throw new GeneralSecurityException("short key file");
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (blob[i] != MAGIC[i]) {
                throw new GeneralSecurityException("not a key file");
            }
        }
        int ivLen = blob[MAGIC.length] & 0xFF;
        if (ivLen != 12) {
            throw new GeneralSecurityException("bad IV length");
        }
        Cipher c = Cipher.getInstance(TRANSFORM);
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, blob, MAGIC.length + 1, ivLen));
        c.updateAAD(aad(name));
        int off = MAGIC.length + 1 + ivLen;
        byte[] plain = c.doFinal(blob, off, blob.length - off);
        try {
            return new String(plain, UTF_8);
        } finally {
            Arrays.fill(plain, (byte) 0);
        }
    }

    private static byte[] aad(String name) {
        return ("oculo-key:" + name).getBytes(UTF_8);
    }

    /** Names are file names: lower-case letters, digits, '-' and '_', 1 to 32. */
    public static boolean validName(String name) {
        return name != null && name.matches("[a-z0-9_-]{1,32}");
    }

    /** What is shown of a key: « …a1b2 » (its last four characters), never more. */
    public static String hint(String value) {
        if (value == null || value.length() < 8) {
            return "…";
        }
        return "…" + value.substring(value.length() - 4);
    }

    /**
     * A pasted key, cleaned: spaces, line breaks, zero-width characters and surrounding quotes removed (what a password
     * manager or a copy from a web page may add). Null when nothing is left.
     */
    public static String clean(String pasted) {
        if (pasted == null) {
            return null;
        }
        String s = pasted.replaceAll("[\\s\\u200B-\\u200D\\uFEFF\\u00A0]", "");
        while (s.length() >= 2 && (s.charAt(0) == '"' || s.charAt(0) == '\'') && s.charAt(s.length() - 1) == s.charAt(0)) {
            s = s.substring(1, s.length() - 1);
        }
        return s.isEmpty() ? null : s;
    }

    /**
     * Looks like an API key: 20 to 256 printable ASCII characters, no spaces. Google's keys today are « AIza… » (39)
     * or « AQ.… » (53); the format is not assumed further, Google is the judge (KeyCheck).
     */
    public static boolean plausible(String key) {
        if (key == null || key.length() < 20 || key.length() > 256) {
            return false;
        }
        for (int i = 0; i < key.length(); i++) {
            char ch = key.charAt(i);
            if (ch <= 0x20 || ch >= 0x7F) {
                return false;
            }
        }
        return true;
    }
}
