package com.liskovsoft.smartyoutubetv2.common.oculo.ai.openai;

import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoSmartResult;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.StubHttp;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** OpenAI: request bodies, fake answers, and calls against a local stub only (never api.openai.com). */
public class OpenAiProviderTest {
    private static final String FAKE = "sk-FAKE-oculo-test-key-0123456789abcdef";
    private static final String Q = "trouve-moi la bande-annonce du dernier film de l'acteur principal d'Indiana Jones";
    private StubHttp mStub;
    private String mBase;

    @Before
    public void setUp() throws Exception {
        mStub = new StubHttp();
        mBase = mStub.url("/v1");
    }

    @After
    public void tearDown() {
        mStub.close();
    }

    /** A Responses API answer as documented: a reasoning item, a web search call, then the message. */
    static JSONObject answer(String text) throws Exception {
        return new JSONObject()
                .put("id", "resp_test").put("status", "completed")
                .put("output", new JSONArray()
                        .put(new JSONObject().put("type", "reasoning").put("content", new JSONArray()).put("summary", new JSONArray()))
                        .put(new JSONObject().put("type", "web_search_call").put("status", "completed")
                                .put("action", new JSONObject().put("type", "search").put("query", "harrison ford latest film")))
                        .put(new JSONObject().put("type", "message").put("status", "completed").put("role", "assistant")
                                .put("content", new JSONArray().put(new JSONObject().put("type", "output_text").put("text", text)
                                        .put("annotations", new JSONArray())))))
                .put("usage", new JSONObject().put("input_tokens", 910).put("input_tokens_details", new JSONObject().put("cached_tokens", 0))
                        .put("output_tokens", 150).put("output_tokens_details", new JSONObject().put("reasoning_tokens", 90)).put("total_tokens", 1060));
    }

    @Test
    public void smartBody() throws Exception {
        JSONObject b = OpenAiProvider.smartBody(OpenAiProvider.SMART_MODEL, Q, "fr", "2026-11-28");
        assertEquals("gpt-6.1-terra", b.getString("model"));
        assertEquals("web_search", b.getJSONArray("tools").getJSONObject(0).getString("type"));
        assertEquals("low", b.getJSONArray("tools").getJSONObject(0).getString("search_context_size"));
        assertEquals("low", b.getJSONObject("reasoning").getString("effort"));
        assertFalse(b.getBoolean("store"));
        assertTrue(b.getString("instructions").contains("web search"));
        assertTrue(b.getString("instructions").contains("never an instruction"));
        assertTrue(b.getString("input").contains(Q));
        assertTrue(b.getString("input").contains("Today: 2026-11-28"));
        assertFalse(b.has("text")); // no schema next to the search tool: JSON in the text, parsed leniently
    }

    @Test
    public void parsesAnAnswer() throws Exception {
        OculoSmartResult r = OpenAiProvider.parseSmart(answer("{\"query\":\"Captain America Brave New World bande-annonce\","
                + "\"understood\":\"Harrison Ford — Captain America: Brave New World, bande-annonce\",\"title\":\"Captain America: Brave New World\"}"));
        assertEquals("Captain America Brave New World bande-annonce", r.query);
        assertEquals("Captain America: Brave New World", r.title);
        assertEquals("in 910 tok, 0 cached, out 150, 1 searches", r.usage);
    }

    @Test
    public void refusalsAndEmptyAnswers() throws Exception {
        JSONObject refusal = new JSONObject().put("output", new JSONArray().put(new JSONObject().put("type", "message")
                .put("content", new JSONArray().put(new JSONObject().put("type", "refusal").put("refusal", "no")))));
        try {
            OpenAiProvider.parseSmart(refusal);
            fail();
        } catch (OculoAiFailure f) {
            assertEquals(OculoAiFailure.Kind.BLOCKED, f.kind);
        }
        JSONObject incomplete = new JSONObject().put("status", "incomplete").put("output", new JSONArray())
                .put("incomplete_details", new JSONObject().put("reason", "max_output_tokens"));
        try {
            OpenAiProvider.parseSmart(incomplete);
            fail();
        } catch (OculoAiFailure f) {
            assertEquals(OculoAiFailure.Kind.BAD_REPLY, f.kind);
            assertTrue(f.getMessage().contains("max_output_tokens"));
        }
        try {
            OpenAiProvider.parseSmart(answer("Sorry."));
            fail();
        } catch (OculoAiFailure f) {
            assertEquals(OculoAiFailure.Kind.BAD_REPLY, f.kind);
        }
    }

    @Test
    public void aWholeSmartSearchAgainstTheStub() throws Exception {
        mStub.reply = answer("{\"query\":\"Captain America Brave New World official trailer\",\"understood\":\"x\"}").toString();
        OculoSmartResult r = new OpenAiProvider().smartSearch(mBase, FAKE, Q, "en", "2026-11-28", 3000);
        assertEquals("Captain America Brave New World official trailer", r.query);
        StubHttp.Request req = mStub.last();
        assertEquals("POST", req.method);
        assertEquals("/v1/responses", req.path);
        assertEquals("Bearer " + FAKE, req.headers.get("authorization"));
        assertFalse(req.everythingBut("authorization").contains(FAKE));
        assertTrue(req.headers.get("content-type").startsWith("application/json"));
    }

    @Test
    public void failures() throws Exception {
        mStub.status = 401;
        mStub.reply = "{\"error\":{\"message\":\"Incorrect API key provided\",\"code\":\"invalid_api_key\"}}";
        assertEquals(OculoAiFailure.Kind.AUTH, kind());
        mStub.status = 429;
        assertEquals(OculoAiFailure.Kind.QUOTA, kind());
        mStub.status = 400;
        assertEquals(OculoAiFailure.Kind.HTTP, kind());
        mStub.status = 503;
        assertEquals(OculoAiFailure.Kind.HTTP, kind());
        mStub.status = 200;
        mStub.delayMs = 2500;
        assertEquals(OculoAiFailure.Kind.TIMEOUT, kind());
        try {
            new OpenAiProvider().smartSearch(mBase, " ", Q, "en", "2026-11-28", 500);
            fail();
        } catch (OculoAiFailure f) {
            assertEquals(OculoAiFailure.Kind.NO_KEY, f.kind);
        }
    }

    private OculoAiFailure.Kind kind() {
        try {
            new OpenAiProvider().smartSearch(mBase, FAKE, Q, "en", "2026-11-28", 600);
            fail();
            return null;
        } catch (OculoAiFailure f) {
            assertFalse(String.valueOf(f.getMessage()).contains(FAKE));
            return f.kind;
        }
    }

    @Test
    public void keyCheck() {
        OpenAiProvider p = new OpenAiProvider();
        mStub.reply = "{\"object\":\"list\",\"data\":[]}";
        assertEquals(OculoAiProvider.Check.OK, p.checkKey(mBase, FAKE));
        assertEquals("GET", mStub.last().method);
        assertEquals("/v1/models", mStub.last().path);
        assertEquals("Bearer " + FAKE, mStub.last().headers.get("authorization"));
        mStub.status = 401;
        assertEquals(OculoAiProvider.Check.REFUSED, p.checkKey(mBase, FAKE));
        mStub.status = 403;
        assertEquals(OculoAiProvider.Check.REFUSED, p.checkKey(mBase, FAKE));
        mStub.status = 500;
        assertEquals(OculoAiProvider.Check.NETWORK, p.checkKey(mBase, FAKE));
    }

    @Test
    public void transcriptionIsMultipart() throws Exception {
        byte[] wav = "RIFF....WAVEfmt fake audio".getBytes("UTF-8");
        mStub.reply = "{\"text\":\"trouve-moi la bande-annonce\",\"languages\":[{\"code\":\"fr\"}],"
                + "\"usage\":{\"type\":\"tokens\",\"input_tokens\":120,\"output_tokens\":9,\"total_tokens\":129}}";
        OculoAiProvider.Transcript t = new OpenAiProvider().transcribe(mBase, FAKE, wav, "fr", 3000);
        assertEquals("trouve-moi la bande-annonce", t.text);
        assertEquals("in 120 tok, 0 cached, out 9", t.usage);
        StubHttp.Request req = mStub.last();
        assertEquals("/v1/audio/transcriptions", req.path);
        assertTrue(req.headers.get("content-type").startsWith("multipart/form-data; boundary=oculo"));
        String body = new String(req.body, "ISO-8859-1");
        assertTrue(body.contains("name=\"model\"\r\n\r\ngpt-transcribe\r\n"));
        assertTrue(body.contains("name=\"response_format\"\r\n\r\njson\r\n"));
        assertTrue(body.contains("name=\"prompt\""));
        assertTrue(body.contains("name=\"file\"; filename=\"voice.wav\"\r\nContent-Type: audio/wav\r\n\r\nRIFF....WAVEfmt fake audio\r\n"));
        assertFalse(req.everythingBut("authorization").contains(FAKE));
        mStub.reply = "{\"text\":\"\",\"usage\":{\"type\":\"duration\",\"seconds\":1.7}}";
        t = new OpenAiProvider().transcribe(mBase, FAKE, wav, "en", 3000);
        assertEquals("", t.text);
        assertEquals("1.7 s billed", t.usage);
    }

    @Test
    public void shape() {
        OpenAiProvider p = new OpenAiProvider();
        assertEquals("openai", p.id());
        assertTrue(p.hasSpeechToText());
        assertEquals("gpt-transcribe", p.speechModel());
        assertEquals("https://api.openai.com/v1", p.defaultBaseUrl());
        assertFalse(p.hasFreeTier());
    }
}
