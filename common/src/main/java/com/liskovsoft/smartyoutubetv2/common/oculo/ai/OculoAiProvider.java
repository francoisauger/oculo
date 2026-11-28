package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import androidx.annotation.Nullable;

/**
 * Oculo (0.15.0): one AI service the user can bring a key for. Gemini is the only one implemented
 * ({@code gemini/GeminiProvider}); Anthropic and OpenAI are planned and fit the same shape:
 * <ul>
 * <li>{@link #id()}: stable, lower case, also the file name of the encrypted key ({@link OculoAiKeys}): "gemini",
 * later "anthropic", "openai";</li>
 * <li>{@link #checkKey}: one free call that tells whether a key works (Gemini: the model list);</li>
 * <li>{@link #smartSearch}: a natural-language request to one YouTube search (with web search when the service has it);</li>
 * <li>{@link #hasSpeechToText()} / {@link #transcribe}: optional. Gemini and OpenAI have it, Anthropic does not, so with
 * only an Anthropic key the voice stays on Android's recognizer.</li>
 * </ul>
 * Every method that calls the network is blocking: call it from a worker thread. The key is handed in by
 * {@link OculoAi} (the one place that reads it) and must only travel in a request header, never in a URL or a log.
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

    /** Does this key work? One call that costs nothing. */
    public abstract Check checkKey(String baseUrl, String key);

    /** The API's base URL ({@link OculoAi#baseUrl} may replace it in a debug build, for a local stub). */
    public abstract String defaultBaseUrl();

    /** The model a smart search uses (logged). */
    public abstract String smartSearchModel();

    /**
     * A request in natural language (« trouve-moi la bande-annonce du dernier film de l'acteur principal d'Indiana
     * Jones ») to one YouTube search. {@code appLang} = the app's language ("fr", "en"…), {@code today} = "2026-11-28".
     */
    public abstract OculoSmartResult smartSearch(String baseUrl, String key, String query, String appLang, String today, int deadlineMs)
            throws OculoAiFailure;

    public boolean hasSpeechToText() {
        return false;
    }

    /** The model speech-to-text uses (logged), or null. */
    @Nullable
    public String speechModel() {
        return null;
    }

    /** One spoken request (16 kHz mono 16-bit WAV) to its words; empty when nothing intelligible was said. */
    public Transcript transcribe(String baseUrl, String key, byte[] wav, String appLang, int deadlineMs) throws OculoAiFailure {
        throw new OculoAiFailure(OculoAiFailure.Kind.UNSUPPORTED, 0, displayName() + " has no speech-to-text");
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
