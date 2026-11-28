package com.liskovsoft.smartyoutubetv2.common.oculo.ai.keys;

import org.json.JSONObject;

import java.math.BigInteger;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * One pairing session of the key screen (pure Java, standard JCA: unit-tested on the JVM). It holds:
 * <ul>
 * <li>a one-time P-256 key pair, in memory only; its public half is written into the page the TV serves;</li>
 * <li>a random session id (the AES-GCM additional data: a box sealed for another session does not open);</li>
 * <li>the pairing code, 8 characters of Crockford base32 (40 bits), shown on the TV and carried in the QR code's
 * {@code #fragment} (a browser never sends the fragment over the network); the phone puts it INSIDE the sealed box,
 * so it never travels readable either;</li>
 * <li>the attempt counter: {@link #MAX_WRONG} wrong codes (or boxes that do not open) and the session is locked.</li>
 * </ul>
 * The sealing is the page's assets/oculo/keys/seal.js (tools/keys-web/seal-entry.mjs): ECDH P-256, HKDF-SHA256
 * (salt = TV public key || phone's ephemeral public key, info "oculo key v1"), AES-256-GCM.
 */
public final class KeyPairing {
    public static final int MAX_WRONG = 5;
    public static final long TTL_MS = 10 * 60_000L;
    static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"; // Crockford: no I, L, O, U
    private static final byte[] INFO = "oculo key v1".getBytes(KeyBox.UTF_8);
    // P-256 field prime and b, for the on-curve check of the phone's point (y² = x³ - 3x + b mod p)
    private static final BigInteger P = new BigInteger("ffffffff00000001000000000000000000000000ffffffffffffffffffffffff", 16);
    private static final BigInteger B = new BigInteger("5ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b", 16);

    public enum Status {
        /** The box opened, the code matched: {@link Verdict#key} holds the pasted key. */
        OK,
        /** Wrong code (or a box that does not open): {@link Verdict#left} attempts remain. */
        WRONG_CODE,
        /** Too many wrong codes, or the key was already received: nothing more is accepted. */
        LOCKED,
        EXPIRED,
        /** The code matched but what was pasted does not look like a key (not counted as an attempt). */
        FORMAT
    }

    public static final class Verdict {
        public final Status status;
        public final int left;
        public final String key;

        Verdict(Status status, int left, String key) {
            this.status = status;
            this.left = left;
            this.key = key;
        }

        @Override
        public String toString() { // never the key
            return status + (status == Status.WRONG_CODE ? " (" + left + " left)" : "");
        }
    }

    private final KeyPair mTv;
    private final ECParameterSpec mParams;
    private final byte[] mTvPub;
    private final String mSession;
    private final String mCode;
    private final String mName;
    private final long mExpiresAt;
    private int mWrong;
    private boolean mClosed;

    private KeyPairing(KeyPair tv, String session, String code, String name, long expiresAt) {
        mTv = tv;
        mParams = ((ECPublicKey) tv.getPublic()).getParams();
        mTvPub = encodePoint(((ECPublicKey) tv.getPublic()).getW());
        mSession = session;
        mCode = code;
        mName = name;
        mExpiresAt = expiresAt;
    }

    /** A new session for the key {@code name}, valid {@link #TTL_MS} from {@code now}. */
    public static KeyPairing create(String name, SecureRandom rnd, long now) throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"), rnd);
        byte[] sid = new byte[16];
        rnd.nextBytes(sid);
        StringBuilder code = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            code.append(ALPHABET.charAt(rnd.nextInt(32)));
        }
        return new KeyPairing(g.generateKeyPair(), B64u.encode(sid), code.toString(), name, now + TTL_MS);
    }

    /** For tests: a session over a known TV key pair (the vector made by tools/keys-web/make-vector.mjs). */
    static KeyPairing forTest(BigInteger tvSecret, String tvPubB64u, String session, String code, String name, long expiresAt) throws GeneralSecurityException {
        AlgorithmParameters ap = AlgorithmParameters.getInstance("EC");
        ap.init(new ECGenParameterSpec("secp256r1"));
        ECParameterSpec params = ap.getParameterSpec(ECParameterSpec.class);
        PrivateKey priv = KeyFactory.getInstance("EC").generatePrivate(new java.security.spec.ECPrivateKeySpec(tvSecret, params));
        PublicKey pub = decodePoint(B64u.decode(tvPubB64u), params);
        return new KeyPairing(new KeyPair(pub, priv), session, code, name, expiresAt);
    }

    public String code() {
        return mCode;
    }

    /** « K7QM-4XHP », as the TV shows it. */
    public String displayCode() {
        return mCode.substring(0, 4) + "-" + mCode.substring(4);
    }

    public String session() {
        return mSession;
    }

    public String name() {
        return mName;
    }

    public String publicKey() {
        return B64u.encode(mTvPub);
    }

    public long expiresAt() {
        return mExpiresAt;
    }

    public synchronized int wrongAttempts() {
        return mWrong;
    }

    public synchronized boolean isClosed() {
        return mClosed;
    }

    /** No more submissions (the key was received, or the screen closed). */
    public synchronized void close() {
        mClosed = true;
    }

    /** A code as typed: spaces and dashes dropped, upper case, the Crockford look-alikes (O → 0, I and L → 1). */
    static String normalize(String typed) {
        if (typed == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (char ch : typed.toUpperCase(java.util.Locale.ROOT).toCharArray()) {
            if (ch == 'O') {
                ch = '0';
            } else if (ch == 'I' || ch == 'L') {
                ch = '1';
            }
            if (ALPHABET.indexOf(ch) >= 0) {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    /**
     * One submission from the page: {@code {"e": phone's ephemeral public key, "n": nonce, "c": box}}, all base64url.
     * The box holds {@code {"v":1, "code", "name", "key"}}.
     */
    public synchronized Verdict submit(JSONObject body, long now) {
        if (mClosed || mWrong >= MAX_WRONG) {
            return new Verdict(Status.LOCKED, 0, null);
        }
        if (now > mExpiresAt) {
            return new Verdict(Status.EXPIRED, 0, null);
        }
        String plain;
        try {
            plain = open(body.optString("e"), body.optString("n"), body.optString("c"));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return wrong();
        }
        JSONObject inner;
        try {
            inner = new JSONObject(plain);
        } catch (Exception e) {
            return wrong();
        }
        byte[] want = mCode.getBytes(KeyBox.UTF_8);
        byte[] got = normalize(inner.optString("code")).getBytes(KeyBox.UTF_8);
        boolean codeOk = MessageDigest.isEqual(want, got);
        if (!codeOk || !mName.equals(inner.optString("name"))) {
            return wrong();
        }
        String key = KeyBox.clean(inner.optString("key", null));
        if (!KeyBox.plausible(key)) {
            return new Verdict(Status.FORMAT, MAX_WRONG - mWrong, null);
        }
        return new Verdict(Status.OK, MAX_WRONG - mWrong, key);
    }

    private Verdict wrong() {
        mWrong++;
        return mWrong >= MAX_WRONG ? new Verdict(Status.LOCKED, 0, null) : new Verdict(Status.WRONG_CODE, MAX_WRONG - mWrong, null);
    }

    /** Opens a box sealed by the page (seal.js); throws when it does not open. */
    String open(String eB64u, String nB64u, String cB64u) throws GeneralSecurityException {
        byte[] e = B64u.decode(eB64u);
        byte[] n = B64u.decode(nB64u);
        byte[] c = B64u.decode(cB64u);
        if (n.length != 12 || c.length < 16 || c.length > 4096) {
            throw new GeneralSecurityException("bad box");
        }
        PublicKey phone = decodePoint(e, mParams);
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(mTv.getPrivate());
        ka.doPhase(phone, true);
        byte[] shared = ka.generateSecret();
        byte[] salt = new byte[mTvPub.length + e.length];
        System.arraycopy(mTvPub, 0, salt, 0, mTvPub.length);
        System.arraycopy(e, 0, salt, mTvPub.length, e.length);
        byte[] aesKey = hkdf(shared, salt, INFO, 32);
        Arrays.fill(shared, (byte) 0);
        try {
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new GCMParameterSpec(128, n));
            ci.updateAAD(mSession.getBytes(KeyBox.UTF_8));
            byte[] plain = ci.doFinal(c);
            try {
                return new String(plain, KeyBox.UTF_8);
            } finally {
                Arrays.fill(plain, (byte) 0);
            }
        } finally {
            Arrays.fill(aesKey, (byte) 0);
        }
    }

    /** RFC 5869 with HMAC-SHA256, output up to 32 bytes (one block is all this needs). */
    static byte[] hkdf(byte[] ikm, byte[] salt, byte[] info, int len) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(salt, "HmacSHA256"));
        byte[] prk = mac.doFinal(ikm);
        mac.init(new SecretKeySpec(prk, "HmacSHA256"));
        mac.update(info);
        mac.update((byte) 1);
        byte[] t = mac.doFinal();
        Arrays.fill(prk, (byte) 0);
        return Arrays.copyOf(t, len);
    }

    static byte[] encodePoint(ECPoint w) {
        byte[] out = new byte[65];
        out[0] = 4;
        fixed(w.getAffineX(), out, 1);
        fixed(w.getAffineY(), out, 33);
        return out;
    }

    private static void fixed(BigInteger v, byte[] out, int off) {
        byte[] b = v.toByteArray();
        int len = Math.min(b.length, 32);
        System.arraycopy(b, b.length - len, out, off + 32 - len, len);
    }

    /** An uncompressed P-256 point from the page, checked to lie on the curve (no invalid-curve tricks). */
    static PublicKey decodePoint(byte[] e, ECParameterSpec params) throws GeneralSecurityException {
        if (e.length != 65 || e[0] != 4) {
            throw new GeneralSecurityException("bad point encoding");
        }
        BigInteger x = new BigInteger(1, Arrays.copyOfRange(e, 1, 33));
        BigInteger y = new BigInteger(1, Arrays.copyOfRange(e, 33, 65));
        if (x.compareTo(P) >= 0 || y.compareTo(P) >= 0) {
            throw new GeneralSecurityException("point out of range");
        }
        BigInteger lhs = y.multiply(y).mod(P);
        BigInteger rhs = x.pow(3).subtract(x.multiply(BigInteger.valueOf(3))).add(B).mod(P);
        if (!lhs.equals(rhs)) {
            throw new GeneralSecurityException("point not on P-256");
        }
        return KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), params));
    }
}
