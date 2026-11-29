package com.liskovsoft.smartyoutubetv2.common.oculo.ai.openai;

import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure.Kind;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiHttp;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiPrompts;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoSmartResult;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.SecureRandom;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;

/**
 * Oculo (0.16.0): OpenAI (OCULO.md « AI key, voice and smart search », API facts checked in its docs on 28 Nov. 2026).
 * <ul>
 * <li>Smart search: the Responses API ({@code POST /v1/responses}) with the {@code web_search} tool
 * ({@code search_context_size: low}), reasoning effort « low », {@code store: false}, the JSON answer in the text
 * (parsed leniently, as for Gemini; no {@code text.format} schema next to the search tool). The text is read from
 * {@code output[]} (type {@code message}, parts {@code output_text}): {@code output_text} is an SDK helper, not a field
 * of the raw answer.</li>
 * <li>Speech-to-text: {@code POST /v1/audio/transcriptions}, multipart ({@code file} = the WAV, {@code model},
 * {@code prompt} = a vocabulary hint, {@code response_format=json}); answer {@code {"text", "usage"}}, usage in tokens
 * or in seconds.</li>
 * <li>Key check: {@code GET /v1/models} (the model list).</li>
 * </ul>
 * The key goes in {@code Authorization: Bearer} only. Bodies and parsing are pure and unit-tested.
 */
public final class OpenAiProvider extends OculoAiProvider {
    public static final String ID = "openai";
    public static final String BASE = "https://api.openai.com/v1";
    /** « Fast and efficient », web search in the Responses API (models page, Nov. 2026). */
    public static final String SMART_MODEL = "gpt-6.1-terra";
    /** The recommended transcription model (speech-to-text guide, Nov. 2026). */
    public static final String STT_MODEL = "gpt-transcribe";
    static final int SMART_MAX_OUT = 1024;
    private static final SecureRandom RANDOM = new SecureRandom();

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "OpenAI";
    }

    @Override
    public String accountName() {
        return "OpenAI";
    }

    @Override
    public String keyPageUrl() {
        return "https://platform.openai.com/api-keys";
    }

    @Override
    public String keyPageLabel() {
        return "platform.openai.com/api-keys";
    }

    @Override
    public String keyPrefix() {
        return "sk-";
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
        return OculoAiHttp.verdict(OculoAiHttp.getStatus(baseUrl + "/models", auth(key)), false);
    }

    // ------------------------------------------------------------------ smart search

    /** The request body (pure, tested). */
    public static JSONObject smartBody(String model, String query, String appLang, String today) {
        try {
            JSONObject b = new JSONObject();
            b.put("model", model);
            b.put("instructions", OculoAiPrompts.smartSystem("web search"));
            b.put("input", OculoAiPrompts.smartUser(query, appLang, today));
            b.put("tools", new JSONArray().put(new JSONObject().put("type", "web_search").put("search_context_size", "low")));
            b.put("reasoning", new JSONObject().put("effort", "low"));
            b.put("max_output_tokens", SMART_MAX_OUT);
            b.put("store", false);
            return b;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** The answer's text: every {@code output_text} part of the {@code message} items; a refusal is BLOCKED. */
    static String text(JSONObject r) throws OculoAiFailure {
        JSONArray out = r.optJSONArray("output");
        StringBuilder sb = new StringBuilder();
        boolean refused = false;
        for (int i = 0; out != null && i < out.length(); i++) {
            JSONObject item = out.optJSONObject(i);
            if (item == null || !"message".equals(item.optString("type"))) {
                continue;
            }
            JSONArray parts = item.optJSONArray("content");
            for (int j = 0; parts != null && j < parts.length(); j++) {
                JSONObject p = parts.optJSONObject(j);
                if (p == null) {
                    continue;
                }
                if ("output_text".equals(p.optString("type"))) {
                    sb.append(p.optString("text", ""));
                } else if ("refusal".equals(p.optString("type"))) {
                    refused = true;
                }
            }
        }
        if (sb.length() == 0) {
            if (refused) {
                throw new OculoAiFailure(Kind.BLOCKED, 0, "refusal");
            }
            JSONObject inc = r.optJSONObject("incomplete_details");
            throw new OculoAiFailure(Kind.BAD_REPLY, 0, inc != null ? "incomplete: " + inc.optString("reason") : "no text");
        }
        return sb.toString();
    }

    /** The web searches the answer made ({@code web_search_call} items). */
    static int searchCount(JSONObject r) {
        JSONArray out = r.optJSONArray("output");
        int n = 0;
        for (int i = 0; out != null && i < out.length(); i++) {
            JSONObject item = out.optJSONObject(i);
            if (item != null && "web_search_call".equals(item.optString("type"))) {
                n++;
            }
        }
        return n;
    }

    /** « in 820 tok, 0 cached, out 144 » (reasoning is in output_tokens, as billed). */
    static String usage(JSONObject r) {
        JSONObject u = r.optJSONObject("usage");
        if (u == null) {
            return "tokens unknown";
        }
        JSONObject d = u.optJSONObject("input_tokens_details");
        return OculoAiHttp.usage(u.optInt("input_tokens", -1), d != null ? d.optInt("cached_tokens", 0) : 0, u.optInt("output_tokens", 0));
    }

    public static OculoSmartResult parseSmart(JSONObject r) throws OculoAiFailure {
        OculoSmartResult res = OculoSmartResult.parse(text(r));
        if (res == null) {
            throw new OculoAiFailure(Kind.BAD_REPLY, 0, "no query in the answer");
        }
        res.usage = usage(r) + ", " + searchCount(r) + " searches";
        return res;
    }

    @Override
    public OculoSmartResult smartSearch(String baseUrl, String key, String model, String query, String appLang, String today, int deadlineMs)
            throws OculoAiFailure {
        if (key == null || key.trim().isEmpty()) {
            throw new OculoAiFailure(Kind.NO_KEY, 0, "no key");
        }
        return parseSmart(OculoAiHttp.postJson(baseUrl + "/responses", auth(key), smartBody(model, query, appLang, today), deadlineMs,
                OculoAiHttp.PLAIN));
    }

    // ------------------------------------------------------------------ speech-to-text

    /** The multipart text fields (pure, tested): model, the vocabulary hint, JSON answer. */
    static String[] sttFields(String model, String appLang) {
        return new String[] {"model", model, "prompt", OculoAiPrompts.sttHint(appLang), "response_format", "json"};
    }

    /** « in 210 tok, 0 cached, out 12 » or « audio 1.7 s billed », from either kind of usage. */
    static String sttUsage(JSONObject r) {
        JSONObject u = r.optJSONObject("usage");
        if (u == null) {
            return "tokens unknown";
        }
        if ("duration".equals(u.optString("type"))) {
            return String.format(Locale.ROOT, "%.1f s billed", u.optDouble("seconds", 0));
        }
        return OculoAiHttp.usage(u.optInt("input_tokens", -1), 0, u.optInt("output_tokens", 0));
    }

    @Override
    public Transcript transcribe(String baseUrl, String key, String model, byte[] wav, String appLang, int deadlineMs) throws OculoAiFailure {
        if (key == null || key.trim().isEmpty()) {
            throw new OculoAiFailure(Kind.NO_KEY, 0, "no key");
        }
        String boundary = "oculo" + Long.toHexString(RANDOM.nextLong()) + Long.toHexString(RANDOM.nextLong());
        byte[] body = OculoAiHttp.multipart(boundary, sttFields(model, appLang), "file", "voice.wav", "audio/wav", wav);
        JSONObject r = OculoAiHttp.post(baseUrl + "/audio/transcriptions", auth(key), OculoAiHttp.multipartType(boundary), body, deadlineMs,
                OculoAiHttp.PLAIN);
        return new Transcript(OculoAiPrompts.cleanTranscript(r.optString("text", "")), sttUsage(r));
    }
}
