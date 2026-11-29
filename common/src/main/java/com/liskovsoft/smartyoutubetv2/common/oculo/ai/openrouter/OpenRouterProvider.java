package com.liskovsoft.smartyoutubetv2.common.oculo.ai.openrouter;

import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure.Kind;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiHttp;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiPrompts;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoSmartResult;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;

/**
 * Oculo (0.16.0): OpenRouter, one key for models of many companies (OCULO.md « AI key, voice and smart search », API
 * facts checked in its docs on 28 Nov. 2026).
 * <ul>
 * <li>Smart search: {@code POST /api/v1/chat/completions} with the {@code web} plugin ({@code max_results} 3; native
 * search when the model's company has one, else Exa), reasoning effort « low » with {@code exclude} (not returned), the
 * JSON answer in {@code choices[0].message.content}. Default model {@link #SMART_MODEL}; any other model id can be
 * typed in Settings › AI (advanced mode), {@link com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiModels}. The
 * plugin is used rather than the {@code openrouter:web_search} server tool, which is in beta and lets the model search
 * several times (too slow for an 8 s budget).</li>
 * <li>Speech-to-text: {@code POST /api/v1/audio/transcriptions}, JSON with {@code input_audio {data: base64 WAV,
 * format: "wav"}}, {@code model}, {@code prompt}; answer {@code {"text", "usage": {cost, seconds…}}}.</li>
 * <li>Key check: {@code GET /api/v1/key} (the key's limits and usage).</li>
 * </ul>
 * The key goes in {@code Authorization: Bearer} only. 402 (no credits left) is a quota failure.
 */
public final class OpenRouterProvider extends OculoAiProvider {
    public static final String ID = "openrouter";
    public static final String BASE = "https://openrouter.ai/api/v1";
    /** Gemini 3.8 Flash through OpenRouter: the model Oculo's own Gemini provider uses, Google's native search. */
    public static final String SMART_MODEL = "google/gemini-3.8-flash";
    /** OpenAI's recommended transcription model, as served by OpenRouter (its transcription model list, Nov. 2026). */
    public static final String STT_MODEL = "openai/gpt-transcribe";
    static final int SMART_MAX_OUT = 1024;
    static final int SEARCH_RESULTS = 3;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "OpenRouter";
    }

    @Override
    public String accountName() {
        return "OpenRouter";
    }

    @Override
    public String keyPageUrl() {
        return "https://openrouter.ai/keys";
    }

    @Override
    public String keyPageLabel() {
        return "openrouter.ai/keys";
    }

    @Override
    public String keyPrefix() {
        return "sk-or-";
    }

    @Override
    public String defaultBaseUrl() {
        return BASE;
    }

    @Override
    public String smartSearchModel() {
        return SMART_MODEL;
    }

    @Override
    public boolean hasSpeechToText() {
        return true;
    }

    @Override
    public String speechModel() {
        return STT_MODEL;
    }

    static Map<String, String> auth(String key) {
        return Collections.singletonMap("authorization", "Bearer " + key.trim());
    }

    @Override
    public Check checkKey(String baseUrl, String key) {
        return OculoAiHttp.verdict(OculoAiHttp.getStatus(baseUrl + "/key", auth(key)), false);
    }

    // ------------------------------------------------------------------ smart search

    /** The request body (pure, tested). */
    public static JSONObject smartBody(String model, String query, String appLang, String today) {
        try {
            JSONObject b = new JSONObject();
            b.put("model", model);
            b.put("messages", new JSONArray()
                    .put(new JSONObject().put("role", "system").put("content", OculoAiPrompts.smartSystem("web search")))
                    .put(new JSONObject().put("role", "user").put("content", OculoAiPrompts.smartUser(query, appLang, today))));
            b.put("plugins", new JSONArray().put(new JSONObject().put("id", "web").put("max_results", SEARCH_RESULTS)));
            b.put("reasoning", new JSONObject().put("effort", "low").put("exclude", true));
            b.put("max_tokens", SMART_MAX_OUT);
            return b;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static String text(JSONObject r) throws OculoAiFailure {
        JSONArray choices = r.optJSONArray("choices");
        JSONObject c = choices != null ? choices.optJSONObject(0) : null;
        JSONObject m = c != null ? c.optJSONObject("message") : null;
        String text = m != null && !m.isNull("content") ? m.optString("content", "") : "";
        if (text.isEmpty()) {
            String finish = c != null ? c.optString("finish_reason", "") : "";
            if ("content_filter".equals(finish) || (m != null && !m.isNull("refusal") && !m.optString("refusal", "").isEmpty())) {
                throw new OculoAiFailure(Kind.BLOCKED, 0, "refused");
            }
            throw new OculoAiFailure(Kind.BAD_REPLY, 0, "no text (finish " + finish + ")");
        }
        return text;
    }

    /** « in 820 tok, 0 cached, out 144, 1 searches » ({@code url_citation} annotations count as searches seen). */
    static String usage(JSONObject r) {
        JSONObject u = r.optJSONObject("usage");
        String tok;
        if (u == null) {
            tok = "tokens unknown";
        } else {
            JSONObject d = u.optJSONObject("prompt_tokens_details");
            tok = OculoAiHttp.usage(u.optInt("prompt_tokens", -1), d != null ? d.optInt("cached_tokens", 0) : 0, u.optInt("completion_tokens", 0));
        }
        JSONArray choices = r.optJSONArray("choices");
        JSONObject m = choices != null && choices.optJSONObject(0) != null ? choices.optJSONObject(0).optJSONObject("message") : null;
        JSONArray ann = m != null ? m.optJSONArray("annotations") : null;
        return tok + ", " + (ann != null ? ann.length() : 0) + " sources";
    }

    public static OculoSmartResult parseSmart(JSONObject r) throws OculoAiFailure {
        OculoSmartResult res = OculoSmartResult.parse(text(r));
        if (res == null) {
            throw new OculoAiFailure(Kind.BAD_REPLY, 0, "no query in the answer");
        }
        res.usage = usage(r);
        return res;
    }

    @Override
    public OculoSmartResult smartSearch(String baseUrl, String key, String model, String query, String appLang, String today, int deadlineMs)
            throws OculoAiFailure {
        if (key == null || key.trim().isEmpty()) {
            throw new OculoAiFailure(Kind.NO_KEY, 0, "no key");
        }
        return parseSmart(OculoAiHttp.postJson(baseUrl + "/chat/completions", auth(key), smartBody(model, query, appLang, today), deadlineMs,
                OculoAiHttp.PLAIN));
    }

    // ------------------------------------------------------------------ speech-to-text

    /** The request body (pure, tested). */
    public static JSONObject sttBody(String model, String wavBase64, String appLang) {
        try {
            return new JSONObject()
                    .put("model", model)
                    .put("input_audio", new JSONObject().put("data", wavBase64).put("format", "wav"))
                    .put("prompt", OculoAiPrompts.sttHint(appLang))
                    .put("response_format", "json");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static String sttUsage(JSONObject r) {
        JSONObject u = r.optJSONObject("usage");
        if (u == null) {
            return "tokens unknown";
        }
        return OculoAiHttp.usage(u.optInt("input_tokens", -1), 0, u.optInt("output_tokens", 0))
                + (u.has("cost") ? String.format(Locale.ROOT, ", $%.5f", u.optDouble("cost", 0)) : "");
    }

    @Override
    public Transcript transcribe(String baseUrl, String key, String model, byte[] wav, String appLang, int deadlineMs) throws OculoAiFailure {
        if (key == null || key.trim().isEmpty()) {
            throw new OculoAiFailure(Kind.NO_KEY, 0, "no key");
        }
        JSONObject r = OculoAiHttp.postJson(baseUrl + "/audio/transcriptions", auth(key),
                sttBody(model, OculoAiHttp.base64(wav), appLang), deadlineMs, OculoAiHttp.PLAIN);
        return new Transcript(OculoAiPrompts.cleanTranscript(r.optString("text", "")), sttUsage(r));
    }
}
