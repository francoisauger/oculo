package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure.Kind;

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
import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;

/**
 * Oculo (0.16.0): the one HTTP transport of every AI provider (moved out of 0.15.0's {@code GeminiApi}): one request
 * under a firm deadline, failures mapped to {@link Kind}. Pure Java (no Context), unit-tested against a local socket
 * server. Keys travel in the headers the caller gives, never in a URL, a log or an error message. Blocking: call from a
 * worker thread.
 */
public final class OculoAiHttp {
    private static final Timer DEADLINES = new Timer("oculo-ai-deadline", true);
    private static final int MAX_REPLY = 1 << 20;

    private OculoAiHttp() {
    }

    /** Which statuses mean « the key is refused » for a service (besides 401 and 403, refused everywhere). */
    public interface AuthRule {
        boolean isAuth(int status, String reply);
    }

    /** 401 / 403 only. */
    public static final AuthRule PLAIN = (status, reply) -> false;

    /** POST a JSON body, answer as JSON. */
    public static JSONObject postJson(String url, Map<String, String> headers, JSONObject body, int deadlineMs, AuthRule rule) throws OculoAiFailure {
        return post(url, headers, "application/json", body.toString().getBytes(StandardCharsets.UTF_8), deadlineMs, rule);
    }

    /**
     * POST {@code bytes} ({@code contentType}). The whole call (connect, upload, answer) must finish within
     * {@code deadlineMs}, or it is cut and fails with TIMEOUT. 401 / 403 (or the rule) = AUTH, 429 and 402 (no credits
     * left) = QUOTA, other 4xx / 5xx = HTTP, a 2xx that is not JSON = BAD_REPLY.
     */
    public static JSONObject post(String url, Map<String, String> headers, String contentType, byte[] bytes, int deadlineMs, AuthRule rule)
            throws OculoAiFailure {
        final HttpURLConnection c;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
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
            c.setRequestProperty("content-type", contentType);
            c.setRequestProperty("accept", "application/json");
            for (Map.Entry<String, String> h : headers.entrySet()) {
                c.setRequestProperty(h.getKey(), h.getValue());
            }
            c.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = c.getOutputStream()) {
                os.write(bytes);
            }
            int code = c.getResponseCode();
            String reply = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            if (code >= 400) {
                boolean auth = code == 401 || code == 403 || rule.isAuth(code, reply);
                Kind kind = auth ? Kind.AUTH : code == 429 || code == 402 ? Kind.QUOTA : Kind.HTTP;
                throw new OculoAiFailure(kind, code, errorMessage(reply));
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

    /** GET for a key check: the status code, or -1 when the service was not reached. The answer is read and dropped. */
    public static int getStatus(String url, Map<String, String> headers) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(10000);
            c.setUseCaches(false);
            c.setRequestProperty("accept", "application/json");
            for (Map.Entry<String, String> h : headers.entrySet()) {
                c.setRequestProperty(h.getKey(), h.getValue());
            }
            int code = c.getResponseCode();
            read(code < 400 ? c.getInputStream() : c.getErrorStream());
            return code;
        } catch (IOException e) {
            return -1;
        } finally {
            if (c != null) {
                c.disconnect();
            }
        }
    }

    /** The usual key-check verdict: 200 (and 429: a valid key, out of quota for now) = OK, 400/401/403 = refused. */
    public static OculoAiProvider.Check verdict(int code, boolean badRequestIsRefused) {
        if (code == 200 || code == 429) {
            return OculoAiProvider.Check.OK;
        }
        if (code == 401 || code == 403 || (badRequestIsRefused && code == 400)) {
            return OculoAiProvider.Check.REFUSED;
        }
        return OculoAiProvider.Check.NETWORK;
    }

    /** {@code error.message} of an error answer (Google, OpenAI, Anthropic and OpenRouter all use it), 200 chars at most. */
    static String errorMessage(String reply) {
        try {
            Object e = new JSONObject(reply).opt("error");
            if (e instanceof JSONObject) {
                String m = ((JSONObject) e).optString("message", "");
                return m.length() > 200 ? m.substring(0, 200) : m;
            }
            if (e instanceof String) {
                String m = (String) e;
                return m.length() > 200 ? m.substring(0, 200) : m;
            }
        } catch (Exception ignored) {
        }
        return reply.length() > 200 ? reply.substring(0, 200) : reply;
    }

    static String read(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        int total = 0;
        try {
            while ((n = in.read(buf)) > 0 && (total += n) <= MAX_REPLY) {
                out.write(buf, 0, n);
            }
        } finally {
            in.close();
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /** The content type of {@link #multipart} bodies made with {@code boundary}. */
    public static String multipartType(String boundary) {
        return "multipart/form-data; boundary=" + boundary;
    }

    /**
     * A multipart/form-data body (RFC 7578): the text {@code fields} in order (name, value, name, value…), then one file
     * part. Pure (unit-tested).
     */
    public static byte[] multipart(String boundary, String[] fields, String fileField, String fileName, String fileType, byte[] file) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(file.length + 1024);
        try {
            for (int i = 0; i + 1 < fields.length; i += 2) {
                if (fields[i + 1] == null) {
                    continue;
                }
                out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + fields[i] + "\"\r\n\r\n")
                        .getBytes(StandardCharsets.UTF_8));
                out.write(fields[i + 1].getBytes(StandardCharsets.UTF_8));
                out.write("\r\n".getBytes(StandardCharsets.UTF_8));
            }
            out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + fileField + "\"; filename=\"" + fileName
                    + "\"\r\nContent-Type: " + fileType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(file);
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return out.toByteArray();
    }

    private static final char[] B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    /** Standard base64 with padding, no line breaks (pure Java: also in JVM tests, and below API 26). */
    public static String base64(byte[] b) {
        StringBuilder sb = new StringBuilder((b.length + 2) / 3 * 4);
        for (int i = 0; i < b.length; i += 3) {
            int n = (b[i] & 0xff) << 16 | (i + 1 < b.length ? (b[i + 1] & 0xff) << 8 : 0) | (i + 2 < b.length ? b[i + 2] & 0xff : 0);
            sb.append(B64[n >> 18 & 63]).append(B64[n >> 12 & 63]);
            sb.append(i + 1 < b.length ? B64[n >> 6 & 63] : '=');
            sb.append(i + 2 < b.length ? B64[n & 63] : '=');
        }
        return sb.toString();
    }

    /** « in 820 tok, 0 cached, out 144 ». */
    public static String usage(int in, int cached, int out) {
        return String.format(Locale.ROOT, "in %d tok, %d cached, out %d", in, Math.max(0, cached), Math.max(0, out));
    }

    /** The JSON object in a model's text answer (it may add a code fence or a sentence around it), or null. */
    public static JSONObject jsonIn(String text) {
        if (text == null) {
            return null;
        }
        int a = text.indexOf('{');
        int z = text.lastIndexOf('}');
        if (a < 0 || z <= a) {
            return null;
        }
        try {
            return new JSONObject(text.substring(a, z + 1));
        } catch (Exception e) {
            return null;
        }
    }
}
