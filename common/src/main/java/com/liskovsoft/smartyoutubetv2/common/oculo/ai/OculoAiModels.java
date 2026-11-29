package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import android.content.Context;

import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.common.BuildConfig;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.openrouter.OpenRouterProvider;

/**
 * Oculo (0.16.0): which model each call uses. The defaults live in one place per provider
 * ({@link OculoAiProvider#smartSearchModel()}, {@link OculoAiProvider#speechModel()}); they can be changed without
 * touching any code path, first match wins:
 * <ol>
 * <li>debuggable builds: {@code model.<provider>.<smart|speech>=…} in {@code /data/local/tmp/oculo-ai-debug.properties};</li>
 * <li>OpenRouter only, smart search: the model id typed in Settings › AI › « OpenRouter model » (advanced mode);</li>
 * <li>the build: {@code oculo.ai.model.<provider>.<smart|speech>=…} in {@code local.properties}, baked into
 * {@code BuildConfig.OCULO_AI_MODELS} by common/build.gradle;</li>
 * <li>the provider's default.</li>
 * </ol>
 */
public final class OculoAiModels {
    public static final String SMART = "smart";
    public static final String SPEECH = "speech";
    private static final String PREFS = "oculo_ai";
    private static final String OPENROUTER_MODEL = "openrouter.model";

    private OculoAiModels() {
    }

    public static String smart(Context c, OculoAiProvider p) {
        return resolve(c, p, SMART, p.smartSearchModel());
    }

    @Nullable
    public static String speech(Context c, OculoAiProvider p) {
        return p.speechModel() == null ? null : resolve(c, p, SPEECH, p.speechModel());
    }

    private static String resolve(Context c, OculoAiProvider p, String use, String fallback) {
        String d = OculoAi.debug(c, "model." + p.id() + "." + use);
        if (valid(d)) {
            return d;
        }
        if (SMART.equals(use) && OpenRouterProvider.ID.equals(p.id())) {
            String typed = openRouterModel(c);
            if (typed != null) {
                return typed;
            }
        }
        String built = pick(BuildConfig.OCULO_AI_MODELS, p.id(), use);
        return built != null ? built : fallback;
    }

    /** The model id typed for OpenRouter, or null (the default). */
    @Nullable
    public static String openRouterModel(Context c) {
        String v = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(OPENROUTER_MODEL, null);
        return valid(v) ? v.trim() : null;
    }

    /** Sets (or, with an empty or invalid value, clears) the OpenRouter model. True when the value was kept. */
    public static boolean setOpenRouterModel(Context c, @Nullable String id) {
        String v = id == null ? "" : id.trim();
        boolean ok = valid(v);
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(OPENROUTER_MODEL, ok ? v : null).apply();
        OculoAi.log("models: openrouter smart model %s", ok ? v : "default");
        return ok;
    }

    /**
     * A model id as the services write them: « gpt-6.1-terra », « claude-haiku-5-5 », « google/gemini-3.8-flash »,
     * « openai/gpt-6:online »: letters, digits and . _ - / : only, 2 to 100 characters.
     */
    public static boolean valid(@Nullable String id) {
        return id != null && id.trim().matches("[A-Za-z0-9][A-Za-z0-9._:/\\-]{1,99}");
    }

    /**
     * The model for {@code provider} and {@code use} in a spec « openai.smart=gpt-x;anthropic.smart=claude-y » (the
     * local.properties values joined by the build), or null. Pure (unit-tested).
     */
    @Nullable
    static String pick(@Nullable String spec, String provider, String use) {
        if (spec == null || spec.isEmpty()) {
            return null;
        }
        String want = provider + "." + use + "=";
        for (String part : spec.split(";")) {
            String t = part.trim();
            if (t.startsWith(want)) {
                String v = t.substring(want.length()).trim();
                return valid(v) ? v : null;
            }
        }
        return null;
    }
}
