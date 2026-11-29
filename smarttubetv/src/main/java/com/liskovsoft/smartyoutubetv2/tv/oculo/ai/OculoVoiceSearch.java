package com.liskovsoft.smartyoutubetv2.tv.oculo.ai;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.leanback.widget.SearchBar;
import androidx.leanback.widget.SpeechOrbView;

import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAi;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiModels;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.stt.Vad;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.stt.VoiceRecorder;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.io.File;
import java.io.FileInputStream;
import java.util.Locale;

/**
 * Oculo (0.15.0): the search mic heard by an AI provider (« Voice recognition: Gemini », OCULO.md « AI key, voice and
 * smart search »; Frank's Bar's engine). Oculo records itself (16 kHz mono, {@link VoiceRecorder}), the end of speech
 * is found by silence ({@link Vad}: 0.8 s after speech, 7 s without speech = nothing heard, 12 s at most; OK or the mic
 * again ends at once), the recording goes to the provider and the words go into the search field and are submitted,
 * exactly like Android's recognizer's. While it listens, a card in the middle of the screen shows a mic disc that
 * follows the voice level, « Listening… », then « Writing it down… ». Back cancels.
 * <p>
 * Never a dead end: any failure of the provider (no network, timeout, quota, key refused) hands the attempt to
 * Android's recognizer (upstream's path, listening again) with one sentence on the card; a microphone that gives
 * nothing does too, and twice in a row puts the setting back on Android by itself. Without a key, or with « Android »
 * chosen, {@link #start()} returns false and upstream's recognizer runs as before.
 */
public final class OculoVoiceSearch {
    private static final int STT_DEADLINE_MS = 5_000;
    private static final int PERMISSION_REQUEST = 0; // SearchSupportFragment.AUDIO_PERMISSION_REQUEST_CODE

    /** The words heard: put them in the field and search. */
    public interface Host {
        void onVoiceText(String text);
    }

    private final Fragment mFragment;
    private final SearchBar mBar;
    @Nullable private final SpeechOrbView mOrb;
    private final Host mHost;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private VoiceRecorder mRec;
    private int mToken;
    private boolean mTranscribing;
    /** The key that hears this voice search (set when it starts). */
    private OculoAi.Binding mBinding;
    private FrameLayout mOverlay;
    private View mDisc;
    private TextView mTitle;
    private TextView mHint;
    private TextView mEngine;

    private OculoVoiceSearch(Fragment fragment, SearchBar bar, @Nullable SpeechOrbView orb, Host host) {
        mFragment = fragment;
        mBar = bar;
        mOrb = orb;
        mHost = host;
    }

    /** From {@code SearchSupportFragment.onCreateView()}; null when the AI features are off in this build. */
    @Nullable
    public static OculoVoiceSearch attach(Fragment fragment, @Nullable ViewGroup frame, @Nullable SearchBar bar, @Nullable SpeechOrbView orb,
                                          Runnable startRecognition, Host host) {
        if (frame == null || bar == null || !OculoAi.isEnabled(frame.getContext())) {
            return null;
        }
        OculoVoiceSearch v = new OculoVoiceSearch(fragment, bar, orb, host);
        v.buildOverlay(frame);
        if (orb != null) {
            // The orb goes through the fragment's startRecognition() (and so through start() below), not straight to
            // SearchBar's own recognizer
            orb.setOnOrbClickedListener(view -> {
                if (v.active()) {
                    v.stopNow();
                } else if (bar.isRecognizing()) {
                    bar.stopRecognition();
                } else {
                    startRecognition.run();
                }
            });
        }
        return v;
    }

    /** A voice search can run without Android's recognizer (the top bar's mic opens search listening). */
    public static boolean isAvailable(@Nullable Context c) {
        return c != null && OculoAi.isEnabled(c) && OculoAi.speechBinding(c) != null;
    }

    public boolean active() {
        return mRec != null || mTranscribing;
    }

    /**
     * From {@code SearchSupportFragment.startRecognitionInt()}: true when Oculo handles this voice search (an AI
     * provider is chosen and has a key), false for upstream's recognizer.
     */
    public boolean start() {
        Context c = mFragment.getContext();
        if (c == null) {
            return false;
        }
        OculoAi.Binding binding = OculoAi.speechBinding(c);
        if (binding == null) {
            return false;
        }
        mBinding = binding;
        OculoAiProvider provider = binding.provider;
        if (active()) {
            stopNow();
            return true;
        }
        byte[] testWav = debugWav(c);
        if (testWav == null && Build.VERSION.SDK_INT >= 23
                && c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            // upstream's onRequestPermissionsResult() calls startRecognition() again once granted
            OculoAi.log("voice: asking for the microphone permission");
            mFragment.requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, PERMISSION_REQUEST);
            return true;
        }
        record(c, provider, testWav);
        return true;
    }

    /** OK or the mic again while recording: send what was said so far. */
    public void stopNow() {
        if (mRec != null) {
            OculoAi.log("voice: stopped by the user");
            mRec.stopNow();
        }
    }

    /** Back, or the screen goes away: nothing is sent. */
    public void cancel() {
        mToken++;
        if (mRec != null) {
            mRec.cancel();
            mRec = null;
        }
        mTranscribing = false;
        hideCard(0);
        if (mOrb != null) {
            mOrb.showNotListening();
        }
    }

    // ------------------------------------------------------------------ recording

    private void record(Context c, OculoAiProvider provider, @Nullable byte[] testWav) {
        final int token = ++mToken;
        final long t0 = SystemClock.elapsedRealtime();
        mRec = new VoiceRecorder(new VoiceRecorder.Callback() {
            @Override
            public void onLevel(float level) {
                mMain.post(() -> {
                    if (token == mToken) {
                        showLevel(level);
                    }
                });
            }

            @Override
            public void onSpeechStart() {
            }

            @Override
            public void onPause(byte[] wav, int lastSpeechFrame) {
            }

            @Override
            public void onDone(VoiceRecorder.Result r) {
                mMain.post(() -> {
                    if (token == mToken) {
                        done(c, provider, r, token, t0);
                    }
                });
            }
        });
        showCard(c.getString(R.string.oculo_ai_voice_listening), c.getString(R.string.oculo_ai_voice_hint), provider);
        if (mOrb != null) {
            mOrb.showListening();
        }
        OculoAi.log("voice: %s listening%s", provider.id(), testWav != null ? " (debug: from a test file)" : "");
        mRec.start(testWav, 0);
    }

    private void done(Context c, OculoAiProvider provider, VoiceRecorder.Result r, int token, long t0) {
        mRec = null;
        if (mOrb != null) {
            mOrb.showNotListening();
        }
        switch (r.outcome) {
            case SPEECH:
                OculoAi.micWorks(c);
                transcribe(c, provider, r, token);
                return;
            case NO_SPEECH:
            case STOPPED_EMPTY:
                if (r.peak > 1) {
                    OculoAi.micWorks(c);
                }
                OculoAi.log("voice: nothing said (%s; peak %d, %d ms)", r.why, r.peak, r.totalMs);
                showCard(c.getString(R.string.oculo_ai_voice_nothing), null, null);
                hideCard(2_500);
                return;
            case SILENT:
            case REFUSED:
            default:
                boolean switched = OculoAi.micStrike(c);
                OculoAi.log("voice: recording got nothing (%s, %s): android recognizer%s", r.outcome, r.why, switched ? ", setting back to android" : "");
                fallback(c.getString(switched ? R.string.oculo_ai_voice_switched : R.string.oculo_ai_voice_fb_mic));
        }
    }

    private void transcribe(Context c, OculoAiProvider provider, VoiceRecorder.Result r, int token) {
        mTranscribing = true;
        showCard(c.getString(R.string.oculo_ai_voice_transcribing), null, provider);
        final Context app = c.getApplicationContext();
        final OculoAi.Binding binding = mBinding;
        final String key = OculoAi.apiKey(app, binding);
        final String base = OculoAi.baseUrl(app, provider);
        final String model = OculoAiModels.speech(app, provider);
        final String lang = OculoAi.appLang(c);
        new Thread(() -> {
            long t0 = SystemClock.elapsedRealtime();
            OculoAiProvider.Transcript t = null;
            OculoAiFailure fail = null;
            try {
                t = provider.transcribe(base, key, model, r.wav, lang, STT_DEADLINE_MS);
            } catch (OculoAiFailure f) {
                fail = f;
            }
            long ms = SystemClock.elapsedRealtime() - t0;
            final OculoAiProvider.Transcript ft = t;
            final OculoAiFailure ff = fail;
            if (ff != null) {
                OculoAi.log("voice: %s %s failed after %d ms: %s (audio %.1f s)", provider.id(), model, ms, ff.shortReason(), r.audioMs / 1000f);
                if (ff.kind == OculoAiFailure.Kind.AUTH) {
                    OculoAi.markRefused(app, binding, true);
                }
            } else {
                OculoAi.log("voice: %s %s %d ms (%s, audio %.1f s, %d kB, end by %s, %d words)", provider.id(), model, ms,
                        ft.usage, r.audioMs / 1000f, r.wav.length / 1024, r.why, ft.text.isEmpty() ? 0 : ft.text.split("\\s+").length);
            }
            mMain.post(() -> {
                if (token != mToken || !mTranscribing) {
                    return;
                }
                mTranscribing = false;
                if (ff != null) {
                    fallback(c.getString(ff.isKeyProblem() ? R.string.oculo_ai_voice_fb_key : R.string.oculo_ai_voice_fb_network, provider.displayName()));
                } else if (ft.text.isEmpty()) {
                    showCard(c.getString(R.string.oculo_ai_voice_nothing), null, null);
                    hideCard(2_500);
                } else {
                    hideCard(0);
                    mHost.onVoiceText(ft.text);
                }
            });
        }, "oculo-voice-stt").start();
    }

    /** Android's recognizer for this attempt (upstream's, listening again), with one sentence on the card. */
    private void fallback(String sentence) {
        showCard(sentence, null, null);
        hideCard(3_500);
        try {
            mBar.startRecognition();
        } catch (RuntimeException e) {
            OculoAi.log("voice: android recognizer unavailable (%s)", e.getClass().getSimpleName());
        }
    }

    @Nullable
    private static byte[] debugWav(Context c) {
        String path = OculoAi.debug(c, "voiceWav");
        if (path == null) {
            return null;
        }
        File f = new File(path);
        if (!f.canRead() || f.length() > 4 << 20) {
            return null;
        }
        byte[] b = new byte[(int) f.length()];
        try (FileInputStream in = new FileInputStream(f)) {
            int off = 0;
            while (off < b.length) {
                int n = in.read(b, off, b.length - off);
                if (n < 0) {
                    return null;
                }
                off += n;
            }
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ the card

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, mBar.getResources().getDisplayMetrics());
    }

    private void buildOverlay(ViewGroup frame) {
        Context c = frame.getContext();
        mOverlay = new FrameLayout(c);
        mOverlay.setBackgroundColor(Color.argb(150, 0, 0, 0));
        mOverlay.setVisibility(View.GONE);
        mOverlay.setClickable(true);
        mOverlay.setFocusable(true);
        mOverlay.setFocusableInTouchMode(true);
        mOverlay.setOnKeyListener(this::onKey);

        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackgroundResource(R.drawable.oculo_panel_card);
        card.setPadding(dp(36), dp(32), dp(36), dp(28));

        FrameLayout discBox = new FrameLayout(c);
        mDisc = new View(c);
        GradientDrawable disc = new GradientDrawable();
        disc.setShape(GradientDrawable.OVAL);
        disc.setColor(ContextCompat.getColor(c, R.color.oculo_ai_teal));
        mDisc.setBackground(disc);
        discBox.addView(mDisc, new FrameLayout.LayoutParams(dp(72), dp(72), Gravity.CENTER));
        ImageView mic = new ImageView(c);
        mic.setImageResource(R.drawable.oculo_ic_mic);
        mic.setColorFilter(Color.parseColor("#0F0F0F"));
        discBox.addView(mic, new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER));
        card.addView(discBox, new LinearLayout.LayoutParams(dp(110), dp(110)));

        mTitle = text(c, "sans-serif-condensed", 24, ContextCompat.getColor(c, R.color.oculo_white_focus));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = dp(10);
        card.addView(mTitle, tLp);
        mHint = text(c, "sans-serif", 15, ContextCompat.getColor(c, R.color.oculo_ai_muted));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.topMargin = dp(8);
        card.addView(mHint, hLp);
        mEngine = text(c, "sans-serif", 13, ContextCompat.getColor(c, R.color.oculo_ai_teal));
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        eLp.topMargin = dp(16);
        card.addView(mEngine, eLp);

        mOverlay.addView(card, new FrameLayout.LayoutParams(dp(460), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        frame.addView(mOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private TextView text(Context c, String family, float sp, int color) {
        TextView t = new TextView(c);
        t.setTypeface(android.graphics.Typeface.create(family, android.graphics.Typeface.NORMAL));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setLineSpacing(0, 1.2f);
        return t;
    }

    private final Runnable mHide = this::hideNow;

    private void hideNow() {
        if (mOverlay != null && !active()) {
            boolean hadFocus = mOverlay.hasFocus();
            mOverlay.setVisibility(View.GONE);
            if (hadFocus && mOrb != null) {
                mOrb.requestFocus();
            }
        }
    }

    private void showCard(String title, @Nullable String hint, @Nullable OculoAiProvider provider) {
        if (mOverlay == null) {
            return;
        }
        mMain.removeCallbacks(mHide);
        mTitle.setText(title);
        mHint.setText(hint);
        mHint.setVisibility(hint != null ? View.VISIBLE : View.GONE);
        if (provider != null) {
            mEngine.setText(mBar.getContext().getString(R.string.oculo_ai_voice_engine, provider.displayName()));
        }
        mEngine.setVisibility(provider != null ? View.VISIBLE : View.GONE);
        mDisc.setScaleX(1f);
        mDisc.setScaleY(1f);
        mDisc.setAlpha(provider != null ? 1f : 0.35f);
        mOverlay.setVisibility(View.VISIBLE);
        mOverlay.bringToFront();
        if (active()) {
            mOverlay.requestFocus();
        }
    }

    private void hideCard(long delayMs) {
        mMain.removeCallbacks(mHide);
        if (delayMs <= 0) {
            mHide.run();
        } else {
            mMain.postDelayed(mHide, delayMs);
        }
    }

    /** The disc grows with the voice (Android's onRmsChanged scale, about -2 to 10). */
    private void showLevel(float level) {
        if (mDisc == null) {
            return;
        }
        float s = 1f + Math.max(0f, Math.min(10f, level)) / 10f * 0.45f;
        mDisc.animate().scaleX(s).scaleY(s).setDuration(80).start();
        if (mOrb != null) {
            mOrb.setSoundLevel(Math.max(0, (int) (10 * level)));
        }
    }

    private boolean onKey(View v, int keyCode, KeyEvent event) {
        if (!active()) {
            return false;
        }
        if (event.getAction() != KeyEvent.ACTION_UP) {
            return true; // nothing moves behind the card while it listens
        }
        switch (keyCode) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
                OculoAi.log("voice: cancelled");
                cancel();
                if (mOrb != null) {
                    mOrb.requestFocus();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_SEARCH:
            case KeyEvent.KEYCODE_VOICE_ASSIST:
                stopNow();
                return true;
            default:
                return true;
        }
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "OculoVoiceSearch(active=%s)", active());
    }
}
