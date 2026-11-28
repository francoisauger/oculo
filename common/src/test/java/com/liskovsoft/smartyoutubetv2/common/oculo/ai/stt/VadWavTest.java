package com.liskovsoft.smartyoutubetv2.common.oculo.ai.stt;

import org.junit.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The end-of-speech rule and the WAV container of the AI voice search (ported from Frank's Bar). */
public class VadWavTest {
    private static short[] tone(int n, double amp, Random rnd) {
        short[] s = new short[n];
        for (int i = 0; i < n; i++) {
            s[i] = (short) (amp * Math.sin(i * 0.2) + rnd.nextGaussian() * 30);
        }
        return s;
    }

    @Test
    public void endsAfterTheSilence() {
        Vad v = new Vad();
        Random rnd = new Random(1);
        int f = 0;
        Vad.Event e = Vad.Event.NONE;
        // 300 ms of room noise, 1 s of « speech », then noise until the VAD decides
        for (; f < 15; f++) {
            assertEquals(Vad.Event.NONE, v.feed(tone(Vad.FRAME, 0, rnd), Vad.FRAME));
        }
        boolean began = false;
        for (; f < 65; f++) {
            e = v.feed(tone(Vad.FRAME, 6000, rnd), Vad.FRAME);
            began |= e == Vad.Event.SPEECH_START;
        }
        assertTrue(began);
        int endAt = -1;
        for (; f < 200 && endAt < 0; f++) {
            if (v.feed(tone(Vad.FRAME, 0, rnd), Vad.FRAME) == Vad.Event.END) {
                endAt = f;
            }
        }
        // 800 ms of silence after the last speech frame (64)
        assertEquals(64 + Vad.END_SILENCE_MS / Vad.FRAME_MS, endAt);
        assertTrue(v.keepFrom() >= 0 && v.keepFrom() <= 15);
        assertEquals(64 + 11, v.keepTo());
    }

    @Test
    public void aClickIsNotSpeechAndNothingSaidEnds() {
        Vad v = new Vad();
        Random rnd = new Random(2);
        Vad.Event last = Vad.Event.NONE;
        int f = 0;
        for (; f < 20; f++) {
            v.feed(tone(Vad.FRAME, 0, rnd), Vad.FRAME);
        }
        for (int k = 0; k < 6; k++, f++) {
            v.feed(tone(Vad.FRAME, 8000, rnd), Vad.FRAME); // 120 ms click
        }
        for (; f < 1000 && last != Vad.Event.NO_SPEECH && last != Vad.Event.END; f++) {
            last = v.feed(tone(Vad.FRAME, 0, rnd), Vad.FRAME);
        }
        assertEquals(Vad.Event.NO_SPEECH, last);
        assertEquals(Vad.NO_SPEECH_MS / Vad.FRAME_MS, f);
    }

    @Test
    public void digitalZerosMeanNoMicrophone() {
        Vad v = new Vad();
        Vad.Event e = Vad.Event.NONE;
        int f = 0;
        for (; f < 200 && e == Vad.Event.NONE; f++) {
            e = v.feed(new short[Vad.FRAME], Vad.FRAME);
        }
        assertEquals(Vad.Event.SILENT, e);
        assertEquals(Vad.SILENT_CHECK_MS / Vad.FRAME_MS, f);
    }

    @Test
    public void wavRoundTrip() {
        byte[] pcm = new byte[640];
        new Random(3).nextBytes(pcm);
        Wav.Pcm p = Wav.decode(Wav.encode(pcm, 0, pcm.length, 16000));
        assertEquals(16000, p.rate);
        assertTrue(Arrays.equals(pcm, p.data));
    }
}
