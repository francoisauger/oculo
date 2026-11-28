package com.liskovsoft.smartyoutubetv2.common.oculo.ai.stt;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;

/**
 * Records one spoken request for Gemini: 16 kHz mono 16-bit PCM from the microphone (AudioRecord, source
 * VOICE_RECOGNITION, else MIC), cut into 20 ms frames for the end-of-speech rule ({@link Vad}). Or, for tests, the
 * same frames read from a WAV file at real-time pace (then silence), so the whole path runs without a voice.
 * Callbacks come on the recording thread.
 */
public final class VoiceRecorder {
    /** Silence after speech at which the recording is sent early (the end of speech is decided at Vad.END_SILENCE_MS). */
    public static final int SPECULATE_MS = 300;

    public interface Callback {
        /** About every 60 ms: the level on Android's onRmsChanged scale (for the listening wave). */
        void onLevel(float level);

        void onSpeechStart();

        /** {@link #SPECULATE_MS} of silence after speech: the recording so far (WAV), to send early. */
        void onPause(byte[] wav, int lastSpeechFrame);

        /** Once, unless cancelled. */
        void onDone(Result r);
    }

    public enum Outcome { SPEECH, NO_SPEECH, SILENT, REFUSED, STOPPED_EMPTY }

    public static final class Result {
        public Outcome outcome;
        /** The WAV to send (speech only, 300 ms before to 200 ms after), when SPEECH. */
        public byte[] wav;
        /** The kept PCM (16 kHz mono 16-bit), for the Android fallback. */
        public byte[] pcm;
        public int audioMs;
        /** elapsedRealtime of the end of the last speech frame (the end of speech as heard). */
        public long speechEndAt;
        /** elapsedRealtime when the recording was decided over. */
        public long decidedAt;
        public String why = "";
        public int peak;
        public double rmsDb;
        public double maxFrameDb;
        public double floorDb;
        public double loudShare;
        public int totalMs;
        public String source = "";
        /** The last speech frame (matches the early call made on the same pause). */
        public int lastSpeechFrame = -1;
        /** The answer came from the call started early. */
        public boolean early;
    }

    private final Callback mCb;
    private volatile boolean mCancel;
    private volatile boolean mStopNow;
    private Thread mThread;
    /** Level statistics only (debug): record for this many ms, ignore the end-of-speech rule. */
    private int mFixedMs;

    public VoiceRecorder(Callback cb) {
        mCb = cb;
    }

    /** Starts recording from the microphone. */
    public void start() {
        start(null, 0);
    }

    /** wavForTest: frames read from this WAV (16 kHz mono 16-bit) instead of the mic. fixedMs > 0: stats only. */
    public void start(final byte[] wavForTest, int fixedMs) {
        mFixedMs = fixedMs;
        mThread = new Thread(() -> run(wavForTest), "oculo-voice-rec");
        mThread.start();
    }

    /** Ends now (OK or the mic key pressed again): what was said so far is sent. */
    public void stopNow() {
        mStopNow = true;
    }

    /** Ends without any callback. */
    public void cancel() {
        mCancel = true;
    }

    private void run(byte[] wavForTest) {
        Result r = new Result();
        Vad vad = new Vad();
        ByteArrayOutputStream pcm = new ByteArrayOutputStream(Vad.RATE * 2 * 6);
        short[] frame = new short[Vad.FRAME];
        byte[] fb = new byte[Vad.FRAME * 2];
        AudioRecord rec = null;
        Wav.Pcm test = wavForTest != null ? Wav.decode(wavForTest) : null;
        int testPos = 0;
        long t0 = SystemClock.elapsedRealtime();
        try {
            if (wavForTest != null) {
                if (test == null || test.rate != Vad.RATE) {
                    r.outcome = Outcome.REFUSED;
                    r.why = "test file is not 16 kHz mono 16-bit WAV";
                    finish(r);
                    return;
                }
                r.source = "file";
            } else {
                int min = AudioRecord.getMinBufferSize(Vad.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                int size = Math.max(min, Vad.RATE); // half a second
                for (int src : new int[]{MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC}) {
                    try {
                        rec = new AudioRecord(src, Vad.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size);
                        if (rec.getState() == AudioRecord.STATE_INITIALIZED) {
                            r.source = src == MediaRecorder.AudioSource.MIC ? "mic" : "voice_recognition";
                            break;
                        }
                        rec.release();
                    } catch (Throwable t) {
                        if (rec != null) {
                            rec.release();
                        }
                    }
                    rec = null;
                }
                if (rec == null) {
                    r.outcome = Outcome.REFUSED;
                    r.why = "AudioRecord refused";
                    finish(r);
                    return;
                }
                rec.startRecording();
                if (rec.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                    r.outcome = Outcome.REFUSED;
                    r.why = "startRecording refused";
                    finish(r);
                    return;
                }
            }
            int levelEvery = 0;
            long lastLoudAt = 0;
            long nextFrameAt = SystemClock.elapsedRealtime();
            while (!mCancel) {
                int n;
                if (test != null) {
                    // real-time pace, as a microphone would deliver it
                    long wait = nextFrameAt - SystemClock.elapsedRealtime();
                    if (wait > 0) {
                        SystemClock.sleep(wait);
                    }
                    nextFrameAt += Vad.FRAME_MS;
                    int len = Math.min(fb.length, test.data.length - testPos);
                    java.util.Arrays.fill(fb, (byte) 0);
                    if (len > 0) {
                        System.arraycopy(test.data, testPos, fb, 0, len);
                        testPos += len;
                    }
                    n = Vad.FRAME;
                } else {
                    n = 0;
                    while (n < fb.length && !mCancel) {
                        int k = rec.read(fb, n, fb.length - n);
                        if (k < 0) {
                            r.outcome = Outcome.REFUSED;
                            r.why = "read error " + k;
                            finish(r, vad);
                            return;
                        }
                        n += k;
                    }
                    n /= 2;
                }
                for (int i = 0; i < n; i++) {
                    frame[i] = (short) ((fb[2 * i] & 0xFF) | (fb[2 * i + 1] << 8));
                }
                pcm.write(fb, 0, n * 2);
                Vad.Event e = vad.feed(frame, n);
                if (vad.started() && vad.lastSpeechFrame() == vad.frames() - 1) {
                    lastLoudAt = SystemClock.elapsedRealtime();
                }
                if (++levelEvery % 3 == 0) {
                    mCb.onLevel(Vad.waveLevel(vad.lastDb()));
                }
                if (mFixedMs > 0) {
                    if (vad.frames() * Vad.FRAME_MS >= mFixedMs) {
                        r.outcome = Outcome.STOPPED_EMPTY;
                        r.why = "level check over";
                        break;
                    }
                    continue;
                }
                if (vad.started() && vad.quietMs() == SPECULATE_MS && !mStopNow) {
                    byte[] all = pcm.toByteArray();
                    int from = vad.keepFrom() * Vad.FRAME * 2, to = Math.min(all.length, vad.keepTo() * Vad.FRAME * 2);
                    byte[] part = java.util.Arrays.copyOfRange(all, from, to);
                    mCb.onPause(Wav.encode(part, 0, part.length, Vad.RATE), vad.lastSpeechFrame());
                }
                if (e == Vad.Event.SPEECH_START) {
                    mCb.onSpeechStart();
                } else if (e == Vad.Event.END) {
                    r.outcome = Outcome.SPEECH;
                    r.why = vad.frames() * Vad.FRAME_MS >= Vad.MAX_MS ? "max length" : "silence";
                    break;
                } else if (e == Vad.Event.NO_SPEECH) {
                    r.outcome = Outcome.NO_SPEECH;
                    r.why = "nothing said";
                    break;
                } else if (e == Vad.Event.SILENT) {
                    r.outcome = Outcome.SILENT;
                    r.why = "digital silence: the microphone gives nothing";
                    break;
                }
                if (mStopNow) {
                    r.outcome = vad.started() ? Outcome.SPEECH : Outcome.STOPPED_EMPTY;
                    r.why = "stopped";
                    break;
                }
            }
            if (mCancel) {
                return;
            }
            byte[] all = pcm.toByteArray();
            if (r.outcome == Outcome.SPEECH) {
                int from = vad.keepFrom() * Vad.FRAME * 2, to = Math.min(all.length, vad.keepTo() * Vad.FRAME * 2);
                r.pcm = java.util.Arrays.copyOfRange(all, from, to);
                r.wav = Wav.encode(r.pcm, 0, r.pcm.length, Vad.RATE);
                r.audioMs = r.pcm.length / 2 * 1000 / Vad.RATE;
                r.speechEndAt = lastLoudAt;
                r.lastSpeechFrame = vad.lastSpeechFrame();
            }
            finish(r, vad);
        } catch (Throwable t) {
            r.outcome = Outcome.REFUSED;
            r.why = t.getClass().getSimpleName();
            finish(r, vad);
        } finally {
            if (rec != null) {
                try {
                    rec.stop();
                } catch (Throwable ignored) {
                }
                rec.release();
            }
        }
    }

    private void finish(Result r, Vad vad) {
        r.peak = vad.peak();
        r.rmsDb = vad.rmsDb();
        r.maxFrameDb = vad.maxFrameDb();
        r.floorDb = vad.floorDb();
        r.loudShare = vad.loudShare();
        r.totalMs = vad.frames() * Vad.FRAME_MS;
        finish(r);
    }

    private void finish(Result r) {
        r.decidedAt = SystemClock.elapsedRealtime();
        if (!mCancel) {
            mCb.onDone(r);
        }
    }
}
