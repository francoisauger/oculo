package com.liskovsoft.smartyoutubetv2.common.oculo.ai.gemini;

import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiHttp;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure.Kind;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.Locale;

/**
 * Oculo (0.15.0): Google's Gemini API from the TV (ported from Frank's Bar's {@code Gemini.java}): one
 * {@code generateContent} request under a firm deadline ({@link OculoAiHttp} since 0.16.0), failures mapped to
 * {@link Kind}. Pure Java (no Context), so the whole thing is unit-tested against a local HTTP server. The key goes in the {@code x-goog-api-key} header only: never
 * in a URL, a log or an error message. Blocking: call from a worker thread.
 */
public final class GeminiApi {
    public static final String BASE = "https://generativelanguage.googleapis.com/v1beta";

    private GeminiApi() {
    }

    /** A 400 whose message names API_KEY_INVALID is Google's way of refusing a key. */
    static final OculoAiHttp.AuthRule AUTH = (status, reply) -> status == 400 && reply.contains("API_KEY_INVALID");

    /**
     * POST {base}/models/{model}:generateContent. The whole call (connect, upload, answer) must finish within
     * {@code deadlineMs}, or it is cut and fails with TIMEOUT ({@link OculoAiHttp}).
     */
    public static JSONObject generate(String base, String key, String model, JSONObject body, int deadlineMs) throws OculoAiFailure {
        if (key == null || key.trim().isEmpty()) {
            throw new OculoAiFailure(Kind.NO_KEY, 0, "no key");
        }
        return OculoAiHttp.postJson(base + "/models/" + model + ":generateContent",
                Collections.singletonMap("x-goog-api-key", key.trim()), body, deadlineMs, AUTH);
    }

    /**
     * « Does this key work? »: the model list, one model per page ({@code GET {base}/models?pageSize=1}), which costs
     * nothing. 200 (and 429: valid key, quota reached for now) = OK; 400, 401, 403 = refused; anything else = network.
     */
    public static OculoAiProvider.Check checkKey(String base, String key) {
        int code = OculoAiHttp.getStatus(base + "/models?pageSize=1", Collections.singletonMap("x-goog-api-key", key));
        return OculoAiHttp.verdict(code, true);
    }

    /** The text of the first candidate (its non-thought text parts joined), or a BLOCKED / BAD_REPLY failure. */
    public static String text(JSONObject response) throws OculoAiFailure {
        JSONArray cands = response.optJSONArray("candidates");
        if (cands == null || cands.length() == 0) {
            JSONObject fb = response.optJSONObject("promptFeedback");
            String reason = fb != null ? fb.optString("blockReason", "") : "";
            throw new OculoAiFailure(reason.isEmpty() ? Kind.BAD_REPLY : Kind.BLOCKED, 0, reason.isEmpty() ? "no candidate" : "blocked: " + reason);
        }
        JSONObject cand = cands.optJSONObject(0);
        JSONObject content = cand != null ? cand.optJSONObject("content") : null;
        JSONArray parts = content != null ? content.optJSONArray("parts") : null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; parts != null && i < parts.length(); i++) {
            JSONObject p = parts.optJSONObject(i);
            if (p != null && !p.optBoolean("thought") && p.has("text")) {
                sb.append(p.optString("text"));
            }
        }
        String finish = cand != null ? cand.optString("finishReason", "") : "";
        if (sb.length() == 0 && ("SAFETY".equals(finish) || "PROHIBITED_CONTENT".equals(finish) || "RECITATION".equals(finish))) {
            throw new OculoAiFailure(Kind.BLOCKED, 0, "finish " + finish);
        }
        return sb.toString();
    }

    /** The number of Google searches a grounded answer made ({@code groundingMetadata.webSearchQueries}). */
    public static int searchCount(JSONObject response) {
        JSONArray cands = response.optJSONArray("candidates");
        JSONObject cand = cands != null ? cands.optJSONObject(0) : null;
        JSONObject g = cand != null ? cand.optJSONObject("groundingMetadata") : null;
        JSONArray q = g != null ? g.optJSONArray("webSearchQueries") : null;
        return q != null ? q.length() : 0;
    }

    /** « in 1820 tok, 0 cached, out 96 » (thinking counted with the output, as it is billed), or "tokens unknown". */
    public static String usage(JSONObject response) {
        JSONObject u = response != null ? response.optJSONObject("usageMetadata") : null;
        if (u == null) {
            return "tokens unknown";
        }
        int in = u.optInt("promptTokenCount", -1);
        int cached = u.optInt("cachedContentTokenCount", 0);
        int out = Math.max(0, u.optInt("candidatesTokenCount", 0)) + Math.max(0, u.optInt("thoughtsTokenCount", 0));
        return String.format(Locale.ROOT, "in %d tok, %d cached, out %d", in, Math.max(0, cached), out);
    }
}
