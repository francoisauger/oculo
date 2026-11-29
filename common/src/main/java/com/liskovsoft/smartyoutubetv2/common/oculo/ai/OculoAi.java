package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.util.Log;

import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.anthropic.AnthropicProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.gemini.GeminiProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.openai.OpenAiProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.openrouter.OpenRouterProvider;

import java.io.File;
import java.io.FileInputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * Oculo (0.15.0, slots and four providers since 0.16.0): the optional AI features (OCULO.md « AI key, voice and smart
 * search »): the providers, the key slots, the one place a key is read ({@link #apiKey}), the settings (voice engine,
 * smart search, one key or two) and the log.
 * <p>
 * Nothing runs without a key the user added himself (Settings › AI). Two slots ({@link OculoAiSlot}): by default the
 * MAIN key serves both uses (smart search and voice); with « Use a different key for voice » the VOICE slot hears the
 * mic instead. Each slot holds one key of one provider (its own encrypted entry, the provider id in preferences). A
 * 0.15.0 Gemini key moves into MAIN by itself ({@link #migrate}).
 */
public final class OculoAi {
    public static final String TAG = "OculoAI";
    /** Voice engine value: the TV's own recognizer (upstream's behaviour). */
    public static final String VOICE_ANDROID = "android";
    /** Voice engine value: the key's provider (MAIN, or VOICE in split mode), when it can hear. */
    public static final String VOICE_AI = "ai";
    /** Recordings in a row that got nothing from the microphone before the voice goes back to Android by itself. */
    public static final int STRIKES_TO_SWITCH = 2;
    private static final String PREFS = "oculo_ai";
    private static final String DEBUG_FILE = "/data/local/tmp/oculo-ai-debug.properties";
    /** In the order they are offered. */
    private static final List<OculoAiProvider> PROVIDERS = Collections.unmodifiableList(Arrays.<OculoAiProvider>asList(
            new GeminiProvider(), new OpenAiProvider(), new AnthropicProvider(), new OpenRouterProvider()));
    private static volatile boolean sMigrated;

    private OculoAi() {
    }

    /** A slot with a usable key, and its provider. */
    public static final class Binding {
        public final OculoAiSlot slot;
        public final OculoAiProvider provider;

        Binding(OculoAiSlot slot, OculoAiProvider provider) {
            this.slot = slot;
            this.provider = provider;
        }
    }

    /** The feature flag ({@code oculo_ai}: false upstream, true in the flavor). */
    public static boolean isEnabled(@Nullable Context c) {
        return c != null && c.getResources().getBoolean(R.bool.oculo_ai) && Build.VERSION.SDK_INT >= 23;
    }

    public static List<OculoAiProvider> providers() {
        return PROVIDERS;
    }

    /** The providers that can hear (speech-to-text), for the voice slot. */
    public static List<OculoAiProvider> speechProviders() {
        List<OculoAiProvider> out = new ArrayList<>();
        for (OculoAiProvider p : PROVIDERS) {
            if (p.hasSpeechToText()) {
                out.add(p);
            }
        }
        return out;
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

    // ------------------------------------------------------------------ slots

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The provider of the key in (or last put in) {@code slot}, or null. */
    @Nullable
    public static OculoAiProvider slotProvider(Context c, OculoAiSlot slot) {
        migrate(c);
        return provider(prefs(c).getString("slot." + slot.id + ".provider", null));
    }

    /** Stores a key in a slot for a provider (encrypted; the provider id beside it). False when the Keystore refuses. */
    public static boolean putKey(Context c, OculoAiSlot slot, OculoAiProvider p, String key) {
        migrate(c);
        if (!OculoAiKeys.put(c, slot.id, key)) {
            return false;
        }
        prefs(c).edit().putString("slot." + slot.id + ".provider", p.id()).apply();
        log("keys: %s slot now %s", slot.id, p.id());
        return true;
    }

    public static void removeKey(Context c, OculoAiSlot slot) {
        migrate(c);
        OculoAiKeys.remove(c, slot.id);
        prefs(c).edit().remove("slot." + slot.id + ".provider").apply();
    }

    public static OculoAiKeys.State keyState(Context c, OculoAiSlot slot) {
        migrate(c);
        return OculoAiKeys.state(c, slot.id);
    }

    /** « …a1b2 », or null. */
    @Nullable
    public static String keyHint(Context c, OculoAiSlot slot) {
        migrate(c);
        return OculoAiKeys.hint(c, slot.id);
    }

    /** The slot's key and provider, or null when the slot has no readable key. */
    @Nullable
    public static Binding binding(@Nullable Context c, OculoAiSlot slot) {
        if (!isEnabled(c)) {
            return null;
        }
        OculoAiProvider p = slotProvider(c, slot);
        return p != null && OculoAiKeys.has(c, slot.id) ? new Binding(slot, p) : null;
    }

    /** The key: the ONE place it is read (encrypted store). Never cached, so a key added or removed counts at once. */
    public static String apiKey(Context c, Binding b) {
        String k = OculoAiKeys.get(c, b.slot.id);
        return k == null ? "" : k.trim();
    }

    /** « Use a different key for voice »: the VOICE slot hears the mic. Off by default. */
    public static boolean isSplit(Context c) {
        return prefs(c).getBoolean("split", false);
    }

    public static void setSplit(Context c, boolean on) {
        prefs(c).edit().putBoolean("split", on).putInt("micStrikes", 0).apply();
        log("keys: %s", on ? "a different key for voice" : "one key for everything");
    }

    /** The key smart search uses: MAIN's, or null (no AI at all). */
    @Nullable
    public static Binding smartBinding(@Nullable Context c) {
        return binding(c, OculoAiSlot.MAIN);
    }

    public static boolean hasKey(@Nullable Context c) {
        return smartBinding(c) != null || (c != null && isSplit(c) && binding(c, OculoAiSlot.VOICE) != null);
    }

    /**
     * The key that could hear the mic: VOICE's in split mode, else MAIN's; when that one's provider cannot hear (or the
     * slot is empty), the other slot's when its provider can (the VOICE slot only counts in split mode). Null: only
     * Android's recognizer is possible.
     */
    @Nullable
    public static Binding speechCandidate(@Nullable Context c) {
        if (!isEnabled(c)) {
            return null;
        }
        boolean split = isSplit(c);
        Binding b = binding(c, split ? OculoAiSlot.VOICE : OculoAiSlot.MAIN);
        if (b != null && b.provider.hasSpeechToText()) {
            return b;
        }
        if (!split) {
            return null;
        }
        b = binding(c, OculoAiSlot.MAIN);
        return b != null && b.provider.hasSpeechToText() ? b : null;
    }

    // ------------------------------------------------------------------ settings

    /** « Voice recognition » choices now: Android, then the AI when a key's provider can hear. */
    public static List<String> voiceChoices(Context c) {
        List<String> out = new ArrayList<>();
        out.add(VOICE_ANDROID);
        if (speechCandidate(c) != null) {
            out.add(VOICE_AI);
        }
        return out;
    }

    /** The voice engine as chosen (default: the AI when a key can hear, else Android). */
    public static String voiceChoice(Context c) {
        migrate(c);
        if (speechCandidate(c) == null) {
            return VOICE_ANDROID;
        }
        return VOICE_ANDROID.equals(prefs(c).getString("voice", null)) ? VOICE_ANDROID : VOICE_AI;
    }

    /** The key that hears the next voice search, or null for Android's recognizer. */
    @Nullable
    public static Binding speechBinding(Context c) {
        return VOICE_AI.equals(voiceChoice(c)) ? speechCandidate(c) : null;
    }

    public static void setVoice(Context c, String choice) {
        prefs(c).edit().putString("voice", VOICE_ANDROID.equals(choice) ? VOICE_ANDROID : VOICE_AI).putInt("micStrikes", 0).apply();
        log("voice engine: %s", choice);
    }

    /** « Smart search »: on by default once there is a key. */
    public static boolean isSmartSearchOn(Context c) {
        return smartBinding(c) != null && prefs(c).getBoolean("smart", true);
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
    public static void markRefused(Context c, Binding b, boolean refused) {
        OculoAiKeys.markRefused(c, b.slot.id, refused);
    }

    public static void markRefused(Context c, OculoAiSlot slot, boolean refused) {
        OculoAiKeys.markRefused(c, slot.id, refused);
    }

    /** "fr" when the app speaks French, else "en" (the pairing page, the prompts' language hint). */
    public static String appLang(Context c) {
        Locale l = c.getResources().getConfiguration().locale;
        return l != null && "fr".equals(l.getLanguage()) ? "fr" : "en";
    }

    // ------------------------------------------------------------------ 0.15.0 → 0.16.0

    /**
     * Once: a 0.15.0 key (one encrypted entry per provider, « gemini ») moves into the MAIN slot, re-encrypted under the
     * slot's name (the name is the AES-GCM additional data), its « refused » mark kept; 0.15.0's voice choice « gemini »
     * becomes « ai ». Nothing for the user to do. Cheap after the first time (a flag).
     */
    public static synchronized void migrate(Context c) {
        if (sMigrated || c == null) {
            return;
        }
        SharedPreferences p = prefs(c);
        if (p.getBoolean("migrated016", false)) {
            sMigrated = true;
            return;
        }
        SharedPreferences.Editor e = p.edit();
        String voice = p.getString("voice", null);
        if (voice != null && !VOICE_ANDROID.equals(voice)) {
            e.putString("voice", VOICE_AI);
        }
        for (OculoAiProvider old : PROVIDERS) {
            OculoAiKeys.State st = OculoAiKeys.state(c, old.id());
            if (st == OculoAiKeys.State.NONE) {
                continue;
            }
            String key = OculoAiKeys.get(c, old.id());
            if (key != null && !OculoAiKeys.has(c, OculoAiSlot.MAIN.id)) {
                if (!OculoAiKeys.put(c, OculoAiSlot.MAIN.id, key)) {
                    log("keys: 0.15.0 %s key not moved yet (Keystore refused): kept, tried again later", old.id());
                    e.apply();
                    return; // the old entry stays readable; next call tries again
                }
                if (st == OculoAiKeys.State.REFUSED) {
                    OculoAiKeys.markRefused(c, OculoAiSlot.MAIN.id, true);
                }
                e.putString("slot." + OculoAiSlot.MAIN.id + ".provider", old.id());
                log("keys: 0.15.0 %s key moved to the main slot", old.id());
            }
            OculoAiKeys.remove(c, old.id());
        }
        e.putBoolean("migrated016", true).commit();
        sMigrated = true;
    }

    // ------------------------------------------------------------------ debug (debuggable builds only)

    /**
     * Debuggable builds only: {@code /data/local/tmp/oculo-ai-debug.properties} (pushed by adb, chmod 644) may hold
     * {@code stub=http://10.0.2.2:8799} (every call of every provider goes to the local stand-in
     * scripts/ai/ai-stub.mjs instead of the service, at {@code /<provider id>} + the path of the real base URL),
     * {@code baseUrl.<provider>=…} (one provider's base URL), {@code model.<provider>.<smart|speech>=…}
     * ({@link OculoAiModels}), {@code voiceWav=/data/local/tmp/x.wav} (the voice search hears this 16 kHz mono file
     * instead of the microphone). A release build never reads it.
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
        String d = debug(c, "baseUrl." + p.id());
        if (d == null) {
            String stub = debug(c, "stub");
            if (stub != null) {
                d = stubUrl(stub, p);
            }
        }
        if (d != null) {
            log("debug: %s calls go to %s", p.id(), d);
            return d.replaceAll("/+$", "");
        }
        return p.defaultBaseUrl();
    }

    /** {@code http://10.0.2.2:8799} + {@code /openai} + {@code /v1}: the stub's address for a provider (pure, tested). */
    static String stubUrl(String stub, OculoAiProvider p) {
        String path;
        try {
            path = new URL(p.defaultBaseUrl()).getPath();
        } catch (Exception e) {
            path = "";
        }
        return stub.replaceAll("/+$", "") + "/" + p.id() + path;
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
