package com.liskovsoft.smartyoutubetv2.common.oculo.ai.stt;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** 16-bit mono PCM in and out of a WAV container (the format sent to Gemini, and the debug files read back). Pure Java. */
public final class Wav {
    private Wav() {
    }

    /** A WAV file of 16-bit little-endian mono PCM at {@code rate}. */
    public static byte[] encode(byte[] pcm, int off, int len, int rate) {
        ByteBuffer b = ByteBuffer.allocate(44 + len).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[]{'R', 'I', 'F', 'F'}).putInt(36 + len).put(new byte[]{'W', 'A', 'V', 'E'});
        b.put(new byte[]{'f', 'm', 't', ' '}).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16);
        b.put(new byte[]{'d', 'a', 't', 'a'}).putInt(len).put(pcm, off, len);
        return b.array();
    }

    /** The PCM of a WAV file, as 16-bit mono at its rate; null when the file is not 16-bit PCM mono. */
    public static Pcm decode(byte[] wav) {
        if (wav == null || wav.length < 44 || wav[0] != 'R' || wav[8] != 'W') {
            return null;
        }
        ByteBuffer b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        int pos = 12, rate = 0, channels = 0, bits = 0;
        while (pos + 8 <= wav.length) {
            String id = new String(wav, pos, 4, java.nio.charset.StandardCharsets.US_ASCII);
            int size = b.getInt(pos + 4);
            if ("fmt ".equals(id)) {
                channels = b.getShort(pos + 10);
                rate = b.getInt(pos + 12);
                bits = b.getShort(pos + 22);
            } else if ("data".equals(id)) {
                if (channels != 1 || bits != 16) {
                    return null;
                }
                int len = Math.min(size, wav.length - pos - 8);
                byte[] pcm = new byte[len & ~1];
                System.arraycopy(wav, pos + 8, pcm, 0, pcm.length);
                return new Pcm(pcm, rate);
            }
            pos += 8 + size + (size & 1);
        }
        return null;
    }

    public static final class Pcm {
        public final byte[] data;
        public final int rate;

        Pcm(byte[] data, int rate) {
            this.data = data;
            this.rate = rate;
        }
    }
}
