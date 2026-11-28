package com.liskovsoft.smartyoutubetv2.common.oculo.ai.gemini;

import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoSmartResult;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * The transport against a local stub server (never Google): the key travels only in the header, statuses map to
 * failure kinds, the deadline cuts a slow answer, the key check, and a whole smart search with a fake answer.
 */
public class GeminiApiTest {
    private static final String FAKE = "FAKE-oculo-test-key-0123456789abcdef";
    private ServerSocket mServer;
    private String mBase;
    private volatile int mStatus = 200;
    private volatile String mReply = "{}";
    private volatile long mDelayMs;
    private final List<String> mPaths = Collections.synchronizedList(new ArrayList<>());
    private final List<String> mKeys = Collections.synchronizedList(new ArrayList<>());
    private final List<String> mBodies = Collections.synchronizedList(new ArrayList<>());

    @Before
    public void setUp() throws Exception {
        mServer = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            while (!mServer.isClosed()) {
                try (Socket c = mServer.accept()) {
                    serve(c);
                } catch (Exception ignored) {
                    // closed, or the client hung up (deadline)
                }
            }
        }, "stub-gemini");
        t.setDaemon(true);
        t.start();
        mBase = "http://127.0.0.1:" + mServer.getLocalPort() + "/v1beta";
    }

    /** A minimal HTTP/1.1 server: one request per connection, Content-Length bodies. */
    private void serve(Socket c) throws Exception {
        InputStream in = new java.io.BufferedInputStream(c.getInputStream());
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int last = 0;
        while (true) {
            int ch = in.read();
            if (ch < 0) {
                return;
            }
            head.write(ch);
            last = (last << 8) | ch;
            if (last == 0x0D0A0D0A) {
                break;
            }
        }
        String[] lines = new String(head.toByteArray(), StandardCharsets.UTF_8).split("\r\n");
        mPaths.add(lines[0].split(" ")[1]);
        int length = 0;
        String key = null;
        for (String l : lines) {
            int colon = l.indexOf(':');
            if (colon > 0) {
                String k = l.substring(0, colon).trim().toLowerCase(java.util.Locale.ROOT);
                String v = l.substring(colon + 1).trim();
                if (k.equals("content-length")) {
                    length = Integer.parseInt(v);
                } else if (k.equals("x-goog-api-key")) {
                    key = v;
                }
            }
        }
        mKeys.add(key);
        byte[] body = new byte[length];
        int off = 0;
        while (off < length) {
            int n = in.read(body, off, length - off);
            if (n < 0) {
                break;
            }
            off += n;
        }
        mBodies.add(new String(body, StandardCharsets.UTF_8));
        if (mDelayMs > 0) {
            Thread.sleep(mDelayMs);
        }
        byte[] out = mReply.getBytes(StandardCharsets.UTF_8);
        OutputStream os = c.getOutputStream();
        os.write(("HTTP/1.1 " + mStatus + " X\r\nContent-Type: application/json\r\nContent-Length: " + out.length
                + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        os.write(out);
        os.flush();
    }

    @After
    public void tearDown() throws Exception {
        mServer.close();
    }

    @Test
    public void theKeyGoesInTheHeaderOnly() throws Exception {
        mReply = "{\"candidates\":[]}";
        GeminiApi.generate(mBase, FAKE, "gemini-3.8-flash", new JSONObject().put("a", 1), 3000);
        assertEquals("/v1beta/models/gemini-3.8-flash:generateContent", mPaths.get(0));
        assertEquals(FAKE, mKeys.get(0));
        assertFalse(mPaths.get(0).contains(FAKE));
        assertFalse(mBodies.get(0).contains(FAKE));
    }

    private OculoAiFailure.Kind failure(int status, String reply) throws Exception {
        mStatus = status;
        mReply = reply;
        try {
            GeminiApi.generate(mBase, FAKE, "m", new JSONObject(), 3000);
            fail("expected a failure for " + status);
            return null;
        } catch (OculoAiFailure f) {
            assertFalse(String.valueOf(f.getMessage()).contains(FAKE));
            return f.kind;
        }
    }

    @Test
    public void statusesMapToKinds() throws Exception {
        assertEquals(OculoAiFailure.Kind.AUTH, failure(401, "{\"error\":{\"message\":\"nope\"}}"));
        assertEquals(OculoAiFailure.Kind.AUTH, failure(403, "{}"));
        assertEquals(OculoAiFailure.Kind.AUTH, failure(400, "{\"error\":{\"message\":\"API key not valid\",\"details\":[{\"reason\":\"API_KEY_INVALID\"}]}}"));
        assertEquals(OculoAiFailure.Kind.QUOTA, failure(429, "{}"));
        assertEquals(OculoAiFailure.Kind.HTTP, failure(500, "{}"));
        assertEquals(OculoAiFailure.Kind.HTTP, failure(400, "{\"error\":{\"message\":\"bad field\"}}"));
        assertEquals(OculoAiFailure.Kind.BAD_REPLY, failure(200, "not json"));
    }

    @Test
    public void noKeyNoRequest() {
        try {
            GeminiApi.generate(mBase, "", "m", new JSONObject(), 3000);
            fail();
        } catch (OculoAiFailure f) {
            assertEquals(OculoAiFailure.Kind.NO_KEY, f.kind);
        }
        assertTrue(mPaths.isEmpty());
    }

    @Test
    public void theDeadlineCutsASlowAnswer() throws Exception {
        mDelayMs = 3000;
        long t0 = System.currentTimeMillis();
        try {
            GeminiApi.generate(mBase, FAKE, "m", new JSONObject(), 600);
            fail();
        } catch (OculoAiFailure f) {
            assertEquals(OculoAiFailure.Kind.TIMEOUT, f.kind);
        }
        assertTrue(System.currentTimeMillis() - t0 < 2000);
    }

    @Test
    public void nobodyListening() throws Exception {
        String base = mBase;
        mServer.close();
        try {
            GeminiApi.generate(base, FAKE, "m", new JSONObject(), 1500);
            fail();
        } catch (OculoAiFailure f) {
            assertTrue(f.kind == OculoAiFailure.Kind.OFFLINE || f.kind == OculoAiFailure.Kind.TIMEOUT);
        }
        assertEquals(OculoAiProvider.Check.NETWORK, GeminiApi.checkKey(base, FAKE));
    }

    @Test
    public void keyCheck() {
        mStatus = 200;
        assertEquals(OculoAiProvider.Check.OK, GeminiApi.checkKey(mBase, FAKE));
        assertEquals("/v1beta/models?pageSize=1", mPaths.get(0));
        assertEquals(FAKE, mKeys.get(0));
        mStatus = 429;
        assertEquals(OculoAiProvider.Check.OK, GeminiApi.checkKey(mBase, FAKE));
        mStatus = 400;
        assertEquals(OculoAiProvider.Check.REFUSED, GeminiApi.checkKey(mBase, FAKE));
        mStatus = 403;
        assertEquals(OculoAiProvider.Check.REFUSED, GeminiApi.checkKey(mBase, FAKE));
        mStatus = 503;
        assertEquals(OculoAiProvider.Check.NETWORK, GeminiApi.checkKey(mBase, FAKE));
    }

    @Test
    public void aWholeSmartSearchAgainstTheStub() throws Exception {
        mReply = GeminiProviderTest.answer("{\"query\":\"Harrison Ford Captain America Brave New World bande-annonce\","
                + "\"understood\":\"Harrison Ford — Captain America: Brave New World, bande-annonce\"}").toString();
        OculoSmartResult r = new GeminiProvider().smartSearch(mBase, FAKE,
                "trouve-moi la bande-annonce du dernier film de l'acteur principal d'Indiana Jones", "fr", "2026-11-28", 3000);
        assertEquals("Harrison Ford Captain America Brave New World bande-annonce", r.query);
        assertEquals("/v1beta/models/" + GeminiProvider.SMART_MODEL + ":generateContent", mPaths.get(0));
        assertTrue(mBodies.get(0).contains("googleSearch"));
    }
}
