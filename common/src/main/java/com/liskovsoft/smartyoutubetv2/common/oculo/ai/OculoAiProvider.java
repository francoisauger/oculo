package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import androidx.annotation.Nullable;

/**
 * Oculo (0.15.0, several providers since 0.16.0): one AI service the user can bring a key for: Gemini, OpenAI,
 * Anthropic, OpenRouter ({@link OculoAi#providers()}, OCULO.md « AI key, voice and smart search » › « Adding a
 * provider »).
 * <ul>
 * <li>{@link #id()}: stable, lower case: "gemini", "openai", "anthropic", "openrouter" (stored with a key slot, logged);</li>
 * <li>{@link #checkKey}: one call that costs nothing and tells whether a key works;</li>
 * <li>{@link #smartSearch}: a natural-language request to one YouTube search, with the service's web search;</li>
 * <li>{@link #hasSpeechToText()} / {@link #transcribe}: optional (Anthropic has none).</li>
 * </ul>
 * Model ids: {@link #smartSearchModel()} and {@link #speechModel()} are the defaults, in one place per provider;
 * {@link OculoAiModels} may replace them (local.properties, the debug file, OpenRouter's own model setting) and hands
 * the model to each call. Every method that calls the network is blocking: call it from a worker thread. The key is
 * handed in by {@link OculoAi} (the one place that reads it) and travels in a request header only, never in a URL or
 * a log.
 */
public abstract class OculoAiProvider {
    public enum Check {
        OK,
        /** The service said the key is not valid (or not allowed to use this API). */
        REFUSED,
        /** The service was not reached (no internet, timeout, 5xx): nothing known about the key. */
        NETWORK
    }

    /** Stable id: "gemini". */
    public abstract String id();

    /** Shown in Settings and on the pairing page: "Gemini". */
    public abstract String displayName();

    /** Whose account the calls are billed to, for « billed to your Google account »: "Google". */
    public abstract String accountName();

    /** Where a user creates a key (shown on the phone page and the TV): "https://aistudio.google.com/apikey". */
    public abstract String keyPageUrl();

    /** The same, short, for the screen: "aistudio.google.com/apikey". */
    public abstract String keyPageLabel();

    /** True when a free tier usually covers a TV's use (Gemini): the screens then say so. */
    public boolean hasFreeTier() {
        return false;
    }

    /**
     * What this service's keys start with, for a hint on the phone page only (never a refusal): "AIza" for Google,
     * "sk-ant-" for Anthropic, "sk-or-" for OpenRouter, "sk-" for OpenAI. Kept in step with {@code PREFIXES} in pair.html.
     */
    public abstract String keyPrefix();

    /** Does this key work? One call that costs nothing. */
    public abstract Check checkKey(String baseUrl, String key);

    /** The API's base URL ({@link OculoAi#baseUrl} may replace it in a debug build, for a local stub). */
    public abstract String defaultBaseUrl();

    /** The default model of a smart search. */
    public abstract String smartSearchModel();

    /**
     * A request in natural language (« trouve-moi la bande-annonce du dernier film de l'acteur principal d'Indiana
     * Jones ») to one YouTube search. {@code appLang} = the app's language ("fr", "en"…), {@code today} = "2026-11-28".
     */
    public abstract OculoSmartResult smartSearch(String baseUrl, String key, String model, String query, String appLang, String today,
                                                 int deadlineMs) throws OculoAiFailure;

    /** The same with the default model. */
    public final OculoSmartResult smartSearch(String baseUrl, String key, String query, String appLang, String today, int deadlineMs)
            throws OculoAiFailure {
        return smartSearch(baseUrl, key, smartSearchModel(), query, appLang, today, deadlineMs);
    }

    public boolean hasSpeechToText() {
        return false;
    }

    /** The default speech-to-text model, or null. */
    @Nullable
    public String speechModel() {
        return null;
    }

    /** One spoken request (16 kHz mono 16-bit WAV) to its words; empty when nothing intelligible was said. */
    public Transcript transcribe(String baseUrl, String key, String model, byte[] wav, String appLang, int deadlineMs) throws OculoAiFailure {
        throw new OculoAiFailure(OculoAiFailure.Kind.UNSUPPORTED, 0, displayName() + " has no speech-to-text");
    }

    /** The same with the default model. */
    public final Transcript transcribe(String baseUrl, String key, byte[] wav, String appLang, int deadlineMs) throws OculoAiFailure {
        return transcribe(baseUrl, key, speechModel(), wav, appLang, deadlineMs);
    }

    /** A transcription and what it cost (for the one log line). */
    public static final class Transcript {
        public final String text;
        public final String usage;

        public Transcript(String text, String usage) {
            this.text = text;
            this.usage = usage;
        }
    }
}
