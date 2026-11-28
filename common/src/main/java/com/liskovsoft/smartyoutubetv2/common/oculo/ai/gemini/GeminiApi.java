package com.liskovsoft.smartyoutubetv2.common.oculo.ai.gemini;

import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure.Kind;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Timer;
import java.util.TimerTask;

/**
 * Oculo (0.15.0): Google's Gemini API from the TV (ported from Frank's Bar's {@code Gemini.java}): one
 * {@code generateContent} request under a firm deadline, failures mapped to {@link Kind}. Pure Java (no Context), so the
 * whole thing is unit-tested against a local HTTP server. The key goes in the {@code x-goog-api-key} header only: never
 * in a URL, a log or an error message. Blocking: call from a worker thread.
 */
public final class GeminiApi {
    public static final String BASE = "https://generativelanguage.googleapis.com/v1beta";
    private static final Timer DEADLINES = new Timer("oculo-gemini-deadline", true);

    private GeminiApi() {
    }

    /**
     * POST {base}/models/{model}:generateContent. The whole call (connect, upload, answer) must finish within
     * {@code deadlineMs}, or it is cut and fails with TIMEOUT.
     */
    public static JSONObject generate(String base, String key, String model, JSONObject body, int deadlineMs) throws OculoAiFailure {
        if (key == null || key.trim().isEmpty()) {
            throw new OculoAiFailure(Kind.NO_KEY, 0, "no key");
        }
        final HttpURLConnection c;
        try {
            c = (HttpURLConnection) new URL(base + "/models/" + model + ":generateContent").openConnection();
        } catch (Exception e) {
            throw new OculoAiFailure(Kind.OFFLINE, 0, e.getClass().getSimpleName());
        }
        final boolean[] cut = {false};
        TimerTask kill = new TimerTask() {
            @Override
            public void run() {
                cut[0] = true;
                c.disconnect();
            }
        };
        DEADLINES.schedule(kill, deadlineMs);
        try {
            c.setConnectTimeout(Math.min(deadlineMs, 3_000));
            c.setReadTimeout(deadlineMs);
            c.setUseCaches(false);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("content-type", "application/json");
            c.setRequestProperty("x-goog-api-key", key.trim());
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = c.getOutputStream()) {
                os.write(bytes);
            }
            int code = c.getResponseCode();
            String reply = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            if (code >= 400) {
                boolean auth = code == 401 || code == 403 || (code == 400 && reply.contains("API_KEY_INVALID"));
                throw new OculoAiFailure(code == 429 ? Kind.QUOTA : auth ? Kind.AUTH : Kind.HTTP, code, errorMessage(reply));
            }
            try {
                return new JSONObject(reply);
            } catch (Exception e) {
                throw new OculoAiFailure(Kind.BAD_REPLY, code, "reply is not JSON");
            }
        } catch (OculoAiFailure f) {
            c.disconnect();
            throw f;
        } catch (SocketTimeoutException e) {
            c.disconnect();
            throw new OculoAiFailure(Kind.TIMEOUT, 0, "timeout");
        } catch (UnknownHostException e) {
            c.disconnect();
            throw new OculoAiFailure(Kind.OFFLINE, 0, "no network (unknown host)");
        } catch (Exception e) {
            c.disconnect();
            if (cut[0]) {
                throw new OculoAiFailure(Kind.TIMEOUT, 0, "deadline " + deadlineMs + " ms");
            }
            throw new OculoAiFailure(Kind.OFFLINE, 0, e.getClass().getSimpleName());
        } finally {
            kill.cancel();
        }
    }

    /**
     * « Does this key work? »: the model list, one model per page ({@code GET {base}/models?pageSize=1}), which costs
     * nothing. 200 (and 429: valid key, quota reached for now) = OK; 400, 401, 403 = refused; anything else = network.
     */
    public static OculoAiProvider.Check checkKey(String base, String key) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(base + "/models?pageSize=1").openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(10000);
            c.setUseCaches(false);
            c.setRequestProperty("x-goog-api-key", key);
            c.setRequestProperty("Accept", "application/json");
            int code = c.getResponseCode();
            read(code < 400 ? c.getInputStream() : c.getErrorStream());
            return code == 200 || code == 429 ? OculoAiProvider.Check.OK
                    : code == 400 || code == 401 || code == 403 ? OculoAiProvider.Check.REFUSED
                    : OculoAiProvider.Check.NETWORK;
        } catch (IOException e) {
            return OculoAiProvider.Check.NETWORK;
        } finally {
            if (c != null) {
                c.disconnect();
            }
        }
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

    private static String errorMessage(String reply) {
        try {
            JSONObject e = new JSONObject(reply).optJSONObject("error");
            if (e != null) {
                String m = e.optString("message", "");
                return m.length() > 200 ? m.substring(0, 200) : m;
            }
        } catch (Exception ignored) {
        }
        return reply.length() > 200 ? reply.substring(0, 200) : reply;
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        int total = 0;
        try {
            while ((n = in.read(buf)) > 0 && (total += n) <= 1 << 20) {
                out.write(buf, 0, n);
            }
        } finally {
            in.close();
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
