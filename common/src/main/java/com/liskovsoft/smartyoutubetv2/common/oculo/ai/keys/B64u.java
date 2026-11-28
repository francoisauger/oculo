package com.liskovsoft.smartyoutubetv2.common.oculo.ai.keys;

/** Base64url without padding (RFC 4648 §5), the encoding of the pairing page. Own code: java.util.Base64 is API 26+. */
final class B64u {
    private static final char[] ALPHA = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".toCharArray();
    private static final int[] REV = new int[128];

    static {
        java.util.Arrays.fill(REV, -1);
        for (int i = 0; i < ALPHA.length; i++) {
            REV[ALPHA[i]] = i;
        }
        // tolerate standard base64 too
        REV['+'] = 62;
        REV['/'] = 63;
    }

    private B64u() {
    }

    static String encode(byte[] b) {
        StringBuilder sb = new StringBuilder((b.length * 4 + 2) / 3);
        int i = 0;
        for (; i + 2 < b.length; i += 3) {
            int v = ((b[i] & 255) << 16) | ((b[i + 1] & 255) << 8) | (b[i + 2] & 255);
            sb.append(ALPHA[v >>> 18]).append(ALPHA[(v >>> 12) & 63]).append(ALPHA[(v >>> 6) & 63]).append(ALPHA[v & 63]);
        }
        int rest = b.length - i;
        if (rest == 1) {
            int v = (b[i] & 255) << 16;
            sb.append(ALPHA[v >>> 18]).append(ALPHA[(v >>> 12) & 63]);
        } else if (rest == 2) {
            int v = ((b[i] & 255) << 16) | ((b[i + 1] & 255) << 8);
            sb.append(ALPHA[v >>> 18]).append(ALPHA[(v >>> 12) & 63]).append(ALPHA[(v >>> 6) & 63]);
        }
        return sb.toString();
    }

    /** Decodes; throws IllegalArgumentException on a character outside the alphabet or an impossible length. */
    static byte[] decode(String s) {
        int n = s.length();
        while (n > 0 && s.charAt(n - 1) == '=') {
            n--;
        }
        if (n % 4 == 1) {
            throw new IllegalArgumentException("bad base64url length");
        }
        byte[] out = new byte[n * 3 / 4];
        int acc = 0, bits = 0, o = 0;
        for (int i = 0; i < n; i++) {
            char ch = s.charAt(i);
            int v = ch < 128 ? REV[ch] : -1;
            if (v < 0) {
                throw new IllegalArgumentException("bad base64url character");
            }
            acc = (acc << 6) | v;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                out[o++] = (byte) (acc >>> bits);
            }
        }
        return out;
    }
}
