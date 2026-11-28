package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.util.Log;

import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.gemini.GeminiProvider;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * Oculo (0.15.0): the optional AI features (OCULO.md « AI key, voice and smart search »): the providers, the one place
 * a key is read ({@link #apiKey}), the two settings (voice engine, smart search) and the log.
 * <p>
 * Nothing runs without a key the user added himself (Settings › System › « AI key »). Providers in the order they are
 * offered; Gemini is the only one today. Adding one (Anthropic, OpenAI): a new {@link OculoAiProvider} class here, its
 * strings, and a row of the key chooser; the storage, the pairing and the settings rows take any provider id.
 */
public final class OculoAi {
    public static final String TAG = "OculoAI";
    /** Voice engine value: the TV's own recognizer (upstream's behaviour). */
    public static final String VOICE_ANDROID = "android";
    /** Recordings in a row that got nothing from the microphone before the voice goes back to Android by itself. */
    public static final int STRIKES_TO_SWITCH = 2;
    private static final String PREFS = "oculo_ai";
    private static final String DEBUG_FILE = "/data/local/tmp/oculo-ai-debug.properties";
    private static final List<OculoAiProvider> PROVIDERS = Collections.unmodifiableList(Arrays.<OculoAiProvider>asList(new GeminiProvider()));

    private OculoAi() {
    }

    /** The feature flag ({@code oculo_ai}: false upstream, true in the flavor). */
    public static boolean isEnabled(@Nullable Context c) {
        return c != null && c.getResources().getBoolean(R.bool.oculo_ai) && Build.VERSION.SDK_INT >= 23;
    }

    public static List<OculoAiProvider> providers() {
        return PROVIDERS;
    }

    @Nullable
    public static OculoAiProvider provider(@Nullable String id) {
        for (OculoAiProvider p : PROVIDERS) {
            if (p.id().equals(id)) {
                return p;
            }
        }
        return null;
    }

    /** The key: the ONE place it is read (encrypted store). Never cached, so a key added or removed counts at once. */
    public static String apiKey(Context c, OculoAiProvider p) {
        String k = OculoAiKeys.get(c, p.id());
        return k == null ? "" : k.trim();
    }

    /** The provider whose key smart search uses: the first one with a key, or null (no AI at all). */
    @Nullable
    public static OculoAiProvider active(@Nullable Context c) {
        if (!isEnabled(c)) {
            return null;
        }
        for (OculoAiProvider p : PROVIDERS) {
            if (OculoAiKeys.has(c, p.id())) {
                return p;
            }
        }
        return null;
    }

    public static boolean hasKey(@Nullable Context c) {
        return active(c) != null;
    }

    // ------------------------------------------------------------------ settings

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** « Voice recognition » choices now: Android, then each provider with speech-to-text and a key. */
    public static List<String> voiceChoices(Context c) {
        List<String> out = new ArrayList<>();
        out.add(VOICE_ANDROID);
        if (isEnabled(c)) {
            for (OculoAiProvider p : PROVIDERS) {
                if (p.hasSpeechToText() && OculoAiKeys.has(c, p.id())) {
                    out.add(p.id());
                }
            }
        }
        return out;
    }

    /** The voice engine as chosen (or the default: the first provider with speech-to-text and a key, else Android). */
    public static String voiceChoice(Context c) {
        List<String> choices = voiceChoices(c);
        String stored = prefs(c).getString("voice", null);
        if (stored != null && choices.contains(stored)) {
            return stored;
        }
        if (stored != null && VOICE_ANDROID.equals(stored)) {
            return VOICE_ANDROID;
        }
        return choices.size() > 1 ? choices.get(1) : VOICE_ANDROID;
    }

    /** The provider that hears the next voice search, or null for Android's recognizer. */
    @Nullable
    public static OculoAiProvider speechProvider(Context c) {
        OculoAiProvider p = provider(voiceChoice(c));
        return p != null && p.hasSpeechToText() ? p : null;
    }

    public static void setVoice(Context c, String choice) {
        prefs(c).edit().putString("voice", choice).putInt("micStrikes", 0).apply();
        log("voice engine: %s", choice);
    }

    /** « Smart search »: on by default once there is a key. */
    public static boolean isSmartSearchOn(Context c) {
        return hasKey(c) && prefs(c).getBoolean("smart", true);
    }

    public static boolean isSmartSearchChosen(Context c) {
        return prefs(c).getBoolean("smart", true);
    }

    public static void setSmartSearch(Context c, boolean on) {
        prefs(c).edit().putBoolean("smart", on).apply();
        log("smart search: %s", on ? "on" : "off");
    }

    /** The recording got nothing (refused, or nothing but zeros). True when the voice has just gone back to Android. */
    public static boolean micStrike(Context c) {
        int n = prefs(c).getInt("micStrikes", 0) + 1;
        if (n >= STRIKES_TO_SWITCH && !VOICE_ANDROID.equals(voiceChoice(c))) {
            prefs(c).edit().putString("voice", VOICE_ANDROID).putInt("micStrikes", 0).apply();
            log("voice: %d recordings in a row without microphone: engine back to android", n);
            return true;
        }
        prefs(c).edit().putInt("micStrikes", n).apply();
        return false;
    }

    public static void micWorks(Context c) {
        if (prefs(c).getInt("micStrikes", 0) != 0) {
            prefs(c).edit().putInt("micStrikes", 0).apply();
        }
    }

    /** The service said the key is not valid (or, with false, that it works again). */
    public static void markRefused(Context c, OculoAiProvider p, boolean refused) {
        OculoAiKeys.markRefused(c, p.id(), refused);
    }

    /** "fr" when the app speaks French, else "en" (the pairing page, the prompts' language hint). */
    public static String appLang(Context c) {
        Locale l = c.getResources().getConfiguration().locale;
        return l != null && "fr".equals(l.getLanguage()) ? "fr" : "en";
    }

    // ------------------------------------------------------------------ debug (debuggable builds only)

    /**
     * Debuggable builds only: {@code /data/local/tmp/oculo-ai-debug.properties} (pushed by adb, chmod 644) may hold
     * {@code baseUrl=http://10.0.2.2:8799/v1beta} (every call of every provider goes to a local stub instead of the
     * service: how the emulator demo runs without any real call), {@code voiceWav=/data/local/tmp/x.wav} (the voice
     * search hears this 16 kHz mono file instead of the microphone). A release build never reads it.
     */
    @Nullable
    public static String debug(Context c, String name) {
        if ((c.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) {
            return null;
        }
        File f = new File(DEBUG_FILE);
        if (!f.canRead()) {
            return null;
        }
        Properties p = new Properties();
        try (FileInputStream in = new FileInputStream(f)) {
            p.load(in);
        } catch (Exception e) {
            return null;
        }
        String v = p.getProperty(name);
        return v == null || v.trim().isEmpty() ? null : v.trim();
    }

    /** The provider's base URL, or the debug stub's. */
    public static String baseUrl(Context c, OculoAiProvider p) {
        String d = debug(c, "baseUrl");
        if (d != null) {
            log("debug: %s calls go to %s", p.id(), d);
            return d.replaceAll("/+$", "");
        }
        return p.defaultBaseUrl();
    }

    /** One line, tag {@code OculoAI} ({@code adb logcat -s OculoAI}). Never a key, never the user's words. */
    public static void log(String format, Object... args) {
        try {
            Log.i(TAG, String.format(Locale.ROOT, format, args));
        } catch (RuntimeException ignored) {
            // JVM unit tests: android.util.Log is not there
        }
    }
}
