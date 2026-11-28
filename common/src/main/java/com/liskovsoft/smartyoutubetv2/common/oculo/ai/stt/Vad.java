package com.liskovsoft.smartyoutubetv2.common.oculo.ai.stt;

/**
 * End of speech by silence, on 20 ms frames of 16 kHz mono PCM (the recording for Gemini). An adaptive noise floor:
 * speech is a frame clearly above it (12 dB to start, 8 dB to go on, and never quieter than -50 / -54 dBFS). Speech
 * starts after 5 loud frames out of 8 (100 ms); it ends after {@link #END_SILENCE_MS} without speech. A blip shorter
 * than 200 ms (a click of the remote) is forgotten. Also: nothing said for {@link #NO_SPEECH_MS}, a capture that is
 * nothing but digital zeros for its first {@link #SILENT_CHECK_MS} (the TV did not hand the microphone over), and a
 * maximum length. Pure Java, one instance per recording.
 */
public final class Vad {
    public static final int RATE = 16_000;
    public static final int FRAME = 320; // 20 ms
    public static final int FRAME_MS = 20;
    public static final int END_SILENCE_MS = 800;
    public static final int NO_SPEECH_MS = 7_000;
    public static final int MAX_MS = 12_000;
    public static final int SILENT_CHECK_MS = 1_500;
    private static final int MIN_SPEECH_MS = 200;

    public enum Event { NONE, SPEECH_START, END, NO_SPEECH, SILENT }

    private double mFloor = -90;
    private int mFrames;
    private boolean mStarted;
    private int mStartFrame = -1;
    private int mLastSpeechFrame = -1;
    private int mQuietRun;
    private int mRecent; // bit i = frame (now - i) loud
    private int mPeak;
    private double mSumSq;
    private long mSamples;
    private int mLoudFrames;
    private double mLastDb = -90;
    private double mMaxDb = -90;

    /** Feeds one frame (any length, normally {@link #FRAME} samples); returns what it decided. */
    public Event feed(short[] s, int n) {
        double sum = 0;
        int peak = 0;
        for (int i = 0; i < n; i++) {
            int v = s[i];
            sum += (double) v * v;
            int a = v < 0 ? -v : v;
            if (a > peak) {
                peak = a;
            }
        }
        mSumSq += sum;
        mSamples += n;
        mPeak = Math.max(mPeak, peak);
        double rms = n > 0 ? Math.sqrt(sum / n) : 0;
        double db = rms < 1 ? -90 : 20 * Math.log10(rms / 32768.0);
        mLastDb = db;
        mMaxDb = Math.max(mMaxDb, db);
        int f = mFrames++;
        boolean loudStart = db > Math.max(mFloor + 12, -50);
        boolean loudGoOn = db > Math.max(mFloor + 8, -54);
        boolean loud = mStarted ? loudGoOn : loudStart;
        if (loud) {
            mLoudFrames++;
        }
        mRecent = ((mRecent << 1) | (loudStart ? 1 : 0)) & 0xFF;
        if (!loud) {
            // the floor follows the quiet frames: down at once, up slowly
            mFloor = db < mFloor ? db : mFloor * 0.95 + db * 0.05;
        } else if (f < 10) {
            mFloor = Math.min(mFloor, db - 12); // a voice from the first frame does not become the floor
        }
        if (!mStarted && f + 1 == SILENT_CHECK_MS / FRAME_MS && mPeak <= 1) {
            return Event.SILENT;
        }
        if (!mStarted) {
            if (Integer.bitCount(mRecent) >= 5) {
                mStarted = true;
                mStartFrame = Math.max(0, f - 7);
                mLastSpeechFrame = f;
                mQuietRun = 0;
                return Event.SPEECH_START;
            }
            if ((f + 1) * FRAME_MS >= NO_SPEECH_MS) {
                return Event.NO_SPEECH;
            }
            return Event.NONE;
        }
        if (loud) {
            mLastSpeechFrame = f;
            mQuietRun = 0;
        } else if (++mQuietRun * FRAME_MS >= END_SILENCE_MS) {
            if ((mLastSpeechFrame - mStartFrame + 1) * FRAME_MS < MIN_SPEECH_MS) {
                // a blip, not speech: wait on
                mStarted = false;
                mStartFrame = -1;
                mLastSpeechFrame = -1;
                mQuietRun = 0;
                mRecent = 0;
                return (f + 1) * FRAME_MS >= NO_SPEECH_MS ? Event.NO_SPEECH : Event.NONE;
            }
            return Event.END;
        }
        if ((f + 1) * FRAME_MS >= MAX_MS) {
            return Event.END;
        }
        return Event.NONE;
    }

    public boolean started() {
        return mStarted;
    }

    public int frames() {
        return mFrames;
    }

    /** First frame kept (300 ms before speech began), or -1. */
    public int keepFrom() {
        return mStartFrame < 0 ? -1 : Math.max(0, mStartFrame - 15 + 7);
    }

    /** Frame after the last one kept (200 ms after the last speech frame). */
    public int keepTo() {
        return mLastSpeechFrame < 0 ? mFrames : Math.min(mFrames, mLastSpeechFrame + 1 + 10);
    }

    /** Silence since the last speech frame, in ms (0 while speaking or before speech). */
    public int quietMs() {
        return mStarted ? mQuietRun * FRAME_MS : 0;
    }

    public int lastSpeechFrame() {
        return mLastSpeechFrame;
    }

    public int peak() {
        return mPeak;
    }

    /** RMS of everything fed, in dBFS. */
    public double rmsDb() {
        double rms = mSamples > 0 ? Math.sqrt(mSumSq / mSamples) : 0;
        return rms < 1 ? -90 : 20 * Math.log10(rms / 32768.0);
    }

    public double lastDb() {
        return mLastDb;
    }

    public double maxFrameDb() {
        return mMaxDb;
    }

    public double floorDb() {
        return mFloor;
    }

    /** Share of frames heard as speech. */
    public double loudShare() {
        return mFrames == 0 ? 0 : mLoudFrames / (double) mFrames;
    }

    /** The level for the listening wave, on the scale of Android's onRmsChanged (about -2 quiet to 10 loud). */
    public static float waveLevel(double db) {
        return (float) Math.max(-2, Math.min(10, (db + 55) / 4 - 2));
    }
}
