package com.liskovsoft.smartyoutubetv2.common.oculo.ai.gemini;

import android.util.Base64;

import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiPrompts;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoSmartResult;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Oculo (0.15.0): Gemini, the first {@link OculoAiProvider}. Smart search: {@link #SMART_MODEL} with Google Search
 * grounding (so « the latest film » is today's), thinking « low », JSON in the text (a response schema is not combined
 * with the search tool, as in Frank's Bar), one call under the caller's deadline. Speech-to-text: {@link #STT_MODEL}, the
 * recording as inline WAV and a « words only » instruction, thinking « minimal », JSON {@code {"text"}} (Frank's Bar's
 * engine, its prompt rewritten for a video app). The request bodies and the answers' parsing are pure and unit-tested.
 */
public final class GeminiProvider extends OculoAiProvider {
    public static final String ID = "gemini";
    /** Frank's Bar's Flash model for its grounded calls. */
    public static final String SMART_MODEL = "gemini-3.8-flash";
    /** Frank's Bar's speech-to-text model. */
    public static final String STT_MODEL = "gemini-3.6-flash";
    static final int SMART_MAX_OUT = 1024;

    static final String SMART_SYSTEM = OculoAiPrompts.smartSystem("Google Search");
    static final String STT_SYSTEM_FR = OculoAiPrompts.STT_FR;
    static final String STT_SYSTEM_EN = OculoAiPrompts.STT_EN;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "Gemini";
    }

    @Override
    public String accountName() {
        return "Google";
    }

    @Override
    public String keyPageUrl() {
        return "https://aistudio.google.com/apikey";
    }

    @Override
    public String keyPageLabel() {
        return "aistudio.google.com/apikey";
    }

    @Override
    public boolean hasFreeTier() {
        return true;
    }

    @Override
    public String keyPrefix() {
        return "AIza";
    }

    @Override
    public String defaultBaseUrl() {
        return GeminiApi.BASE;
    }

    @Override
    public Check checkKey(String baseUrl, String key) {
        return GeminiApi.checkKey(baseUrl, key);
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

    // ------------------------------------------------------------------ smart search

    /** The user turn: the request between guillemets, the app language and today's date (for « latest »). */
    static String smartUserText(String query, String appLang, String today) {
        return OculoAiPrompts.smartUser(query, appLang, today);
    }

    /** The request body (pure, tested). */
    public static JSONObject smartBody(String query, String appLang, String today) {
        try {
            JSONObject b = new JSONObject();
            b.put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", SMART_SYSTEM))));
            b.put("contents", new JSONArray().put(new JSONObject().put("role", "user")
                    .put("parts", new JSONArray().put(new JSONObject().put("text", smartUserText(query, appLang, today))))));
            b.put("tools", new JSONArray().put(new JSONObject().put("googleSearch", new JSONObject())));
            JSONObject cfg = new JSONObject();
            cfg.put("thinkingConfig", new JSONObject().put("thinkingLevel", "low"));
            cfg.put("maxOutputTokens", SMART_MAX_OUT);
            b.put("generationConfig", cfg);
            return b;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** The answer to a result; a BAD_REPLY failure when it has no usable query (the caller then searches the words). */
    public static OculoSmartResult parseSmart(JSONObject response) throws OculoAiFailure {
        OculoSmartResult r = OculoSmartResult.parse(GeminiApi.text(response));
        if (r == null) {
            throw new OculoAiFailure(OculoAiFailure.Kind.BAD_REPLY, 0, "no query in the answer");
        }
        r.usage = GeminiApi.usage(response) + ", " + GeminiApi.searchCount(response) + " searches";
        return r;
    }

    @Override
    public OculoSmartResult smartSearch(String baseUrl, String key, String model, String query, String appLang, String today, int deadlineMs)
            throws OculoAiFailure {
        return parseSmart(GeminiApi.generate(baseUrl, key, model, smartBody(query, appLang, today), deadlineMs));
    }

    // ------------------------------------------------------------------ speech-to-text

    /** The request body (pure, tested). */
    public static JSONObject sttBody(String wavBase64, boolean fr) {
        try {
            JSONObject b = new JSONObject();
            b.put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", fr ? STT_SYSTEM_FR : STT_SYSTEM_EN))));
            JSONArray parts = new JSONArray();
            parts.put(new JSONObject().put("inlineData", new JSONObject().put("mimeType", "audio/wav").put("data", wavBase64)));
            parts.put(new JSONObject().put("text", fr ? "Transcris." : "Transcribe."));
            b.put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)));
            JSONObject cfg = new JSONObject();
            cfg.put("temperature", 0);
            cfg.put("maxOutputTokens", 200);
            cfg.put("responseMimeType", "application/json");
            cfg.put("responseSchema", new JSONObject().put("type", "OBJECT")
                    .put("properties", new JSONObject().put("text", new JSONObject().put("type", "STRING")))
                    .put("required", new JSONArray().put("text")));
            cfg.put("thinkingConfig", new JSONObject().put("thinkingLevel", "minimal"));
            b.put("generationConfig", cfg);
            return b;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** The transcript from the model's JSON answer {"text": "..."} (lenient), trimmed; empty when nothing was heard. */
    public static String parseTranscript(String answer) {
        if (answer == null) {
            return "";
        }
        String t = answer.trim();
        try {
            int a = t.indexOf('{'), z = t.lastIndexOf('}');
            if (a >= 0 && z > a) {
                t = new JSONObject(t.substring(a, z + 1)).optString("text", "");
            }
        } catch (Exception ignored) {
            // not JSON: the text as it came
        }
        return OculoAiPrompts.cleanTranscript(t);
    }

    @Override
    public Transcript transcribe(String baseUrl, String key, String model, byte[] wav, String appLang, int deadlineMs) throws OculoAiFailure {
        JSONObject body = sttBody(Base64.encodeToString(wav, Base64.NO_WRAP), "fr".equals(appLang));
        JSONObject r;
        long t0 = System.currentTimeMillis();
        try {
            r = GeminiApi.generate(baseUrl, key, model, body, deadlineMs);
        } catch (OculoAiFailure f) {
            // a model that refuses this thinking setting (HTTP 400 « Thinking level … not supported »): once more without it
            if (f.status != 400 || f.getMessage() == null || !f.getMessage().toLowerCase(java.util.Locale.ROOT).contains("thinking")) {
                throw f;
            }
            body.optJSONObject("generationConfig").remove("thinkingConfig");
            long left = deadlineMs - (System.currentTimeMillis() - t0);
            if (left < 1_000) {
                throw new OculoAiFailure(OculoAiFailure.Kind.TIMEOUT, 0, "no time left after a thinking-config retry");
            }
            r = GeminiApi.generate(baseUrl, key, model, body, (int) left);
        }
        return new Transcript(parseTranscript(GeminiApi.text(r)), GeminiApi.usage(r));
    }
}
