package com.liskovsoft.smartyoutubetv2.common.oculo.ai.anthropic;

import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure.Kind;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiHttp;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiPrompts;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoSmartResult;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Oculo (0.16.0): Anthropic's Claude API (OCULO.md « AI key, voice and smart search », API facts checked in its docs and
 * the claude-api reference on 28 Nov. 2026). Smart search only: Anthropic has no speech-to-text, so with an Anthropic
 * key the voice stays on Android's recognizer (or on another slot's provider that can hear).
 * <ul>
 * <li>Smart search: {@code POST /v1/messages}, {@link #SMART_MODEL} (Claude Haiku 5.5, the fast low-cost model), the
 * basic server web search tool {@code web_search_20250305} with {@code max_uses} 3 (the dynamic-filtering versions run
 * code first, slower for one short answer), effort « low » ({@code output_config.effort}; thinking left adaptive, its
 * default; no sampling parameters, refused by API version 2026-10-21), the JSON answer in the text. The text is read from
 * the {@code text} blocks after the last search result (a sentence before a search is dropped; citations split the
 * answer into several text blocks, joined). {@code stop_reason: refusal} = BLOCKED.</li>
 * <li>Key check: {@code GET /v1/models?limit=1}.</li>
 * </ul>
 * Headers: {@code x-api-key} (the key, nowhere else) and {@code anthropic-version: 2026-10-21}. Raw HTTP on purpose:
 * the same transport as the other providers, no SDK in the APK. Bodies and parsing are pure and unit-tested.
 */
public final class AnthropicProvider extends OculoAiProvider {
    public static final String ID = "anthropic";
    public static final String BASE = "https://api.anthropic.com/v1";
    public static final String API_VERSION = "2026-10-21";
    /** Claude Haiku 5.5: fast and low-cost, web search supported. */
    public static final String SMART_MODEL = "claude-haiku-5-5";
    static final int SMART_MAX_OUT = 1024;
    static final int MAX_SEARCHES = 3;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "Anthropic";
    }

    @Override
    public String accountName() {
        return "Anthropic";
    }

    @Override
    public String keyPageUrl() {
        return "https://platform.claude.com/settings/keys";
    }

    @Override
    public String keyPageLabel() {
        return "platform.claude.com/settings/keys";
    }

    @Override
    public String keyPrefix() {
        return "sk-ant-";
    }

    @Override
    public String defaultBaseUrl() {
        return BASE;
    }

    @Override
    public String smartSearchModel() {
        return SMART_MODEL;
    }

    static Map<String, String> headers(String key) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("x-api-key", key.trim());
        h.put("anthropic-version", API_VERSION);
        return h;
    }

    @Override
    public Check checkKey(String baseUrl, String key) {
        return OculoAiHttp.verdict(OculoAiHttp.getStatus(baseUrl + "/models?limit=1", headers(key)), false);
    }

    /** The request body (pure, tested). */
    public static JSONObject smartBody(String model, String query, String appLang, String today) {
        try {
            JSONObject b = new JSONObject();
            b.put("model", model);
            b.put("max_tokens", SMART_MAX_OUT);
            b.put("system", OculoAiPrompts.smartSystem("web search"));
            b.put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", OculoAiPrompts.smartUser(query, appLang, today))));
            b.put("tools", new JSONArray().put(new JSONObject().put("type", "web_search_20250305").put("name", "web_search").put("max_uses", MAX_SEARCHES)));
            b.put("output_config", new JSONObject().put("effort", "low"));
            return b;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** The answer's text: the text blocks after the last search result. */
    static String text(JSONObject r) throws OculoAiFailure {
        if ("refusal".equals(r.optString("stop_reason"))) {
            throw new OculoAiFailure(Kind.BLOCKED, 0, "refusal");
        }
        JSONArray content = r.optJSONArray("content");
        int from = 0;
        for (int i = 0; content != null && i < content.length(); i++) {
            JSONObject b = content.optJSONObject(i);
            if (b != null && ("web_search_tool_result".equals(b.optString("type")) || "server_tool_use".equals(b.optString("type")))) {
                from = i + 1;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = from; content != null && i < content.length(); i++) {
            JSONObject b = content.optJSONObject(i);
            if (b != null && "text".equals(b.optString("type"))) {
                sb.append(b.optString("text", ""));
            }
        }
        if (sb.length() == 0) {
            throw new OculoAiFailure(Kind.BAD_REPLY, 0, "no text (stop " + r.optString("stop_reason") + ")");
        }
        return sb.toString();
    }

    static String usage(JSONObject r) {
        JSONObject u = r.optJSONObject("usage");
        if (u == null) {
            return "tokens unknown, 0 searches";
        }
        JSONObject s = u.optJSONObject("server_tool_use");
        return OculoAiHttp.usage(u.optInt("input_tokens", -1), u.optInt("cache_read_input_tokens", 0), u.optInt("output_tokens", 0))
                + ", " + (s != null ? s.optInt("web_search_requests", 0) : 0) + " searches";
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
        return parseSmart(OculoAiHttp.postJson(baseUrl + "/messages", headers(key), smartBody(model, query, appLang, today), deadlineMs,
                OculoAiHttp.PLAIN));
    }
}
