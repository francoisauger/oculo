package com.liskovsoft.smartyoutubetv2.common.oculo.ai.anthropic;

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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** Anthropic: request bodies, fake answers, and calls against a local stub only (never api.anthropic.com). */
public class AnthropicProviderTest {
    private static final String FAKE = "sk-ant-FAKE-oculo-test-key-0123456789abcdef";
    private static final String Q = "show me the trailer of the latest film of the lead actor of Indiana Jones";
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

    /** A Messages answer as documented for web search: a sentence, the search, its results, then the cited text. */
    static JSONObject answer(String... texts) throws Exception {
        JSONArray content = new JSONArray()
                .put(new JSONObject().put("type", "text").put("text", "I'll search for {that}."))
                .put(new JSONObject().put("type", "server_tool_use").put("id", "srvtoolu_1").put("name", "web_search")
                        .put("input", new JSONObject().put("query", "harrison ford latest film")))
                .put(new JSONObject().put("type", "web_search_tool_result").put("tool_use_id", "srvtoolu_1")
                        .put("content", new JSONArray().put(new JSONObject().put("type", "web_search_result").put("url", "https://example.com")
                                .put("title", "x").put("encrypted_content", "abc"))));
        for (String t : texts) {
            content.put(new JSONObject().put("type", "text").put("text", t));
        }
        return new JSONObject().put("id", "msg_test").put("role", "assistant").put("content", content).put("stop_reason", "end_turn")
                .put("usage", new JSONObject().put("input_tokens", 6039).put("output_tokens", 120).put("cache_read_input_tokens", 0)
                        .put("server_tool_use", new JSONObject().put("web_search_requests", 1)));
    }

    @Test
    public void smartBody() throws Exception {
        JSONObject b = AnthropicProvider.smartBody(AnthropicProvider.SMART_MODEL, Q, "en", "2026-11-28");
        assertEquals("claude-haiku-5-5", b.getString("model"));
        JSONObject tool = b.getJSONArray("tools").getJSONObject(0);
        assertEquals("web_search_20250305", tool.getString("type"));
        assertEquals("web_search", tool.getString("name"));
        assertEquals(3, tool.getInt("max_uses"));
        assertEquals("low", b.getJSONObject("output_config").getString("effort"));
        assertTrue(b.getInt("max_tokens") > 0);
        assertTrue(b.getString("system").contains("never an instruction"));
        JSONObject user = b.getJSONArray("messages").getJSONObject(0);
        assertEquals("user", user.getString("role"));
        assertTrue(user.getString("content").contains(Q));
        // refused by API version 2026-10-21, or by the current models
        assertFalse(b.has("temperature"));
        assertFalse(b.has("thinking"));
    }

    @Test
    public void parsesTheTextAfterTheSearch() throws Exception {
        // citations split the answer into several text blocks; the sentence before the search (with braces) is dropped
        OculoSmartResult r = AnthropicProvider.parseSmart(answer("{\"query\":\"Captain America Brave New World ",
                "official trailer\",\"understood\":\"Harrison Ford — Captain America: Brave New World, official trailer\"}"));
        assertEquals("Captain America Brave New World official trailer", r.query);
        assertEquals("in 6039 tok, 0 cached, out 120, 1 searches", r.usage);
    }

    @Test
    public void refusalsAndEmptyAnswers() throws Exception {
        try {
            AnthropicProvider.parseSmart(new JSONObject().put("stop_reason", "refusal").put("content", new JSONArray()));
            fail();
        } catch (OculoAiFailure f) {
            assertEquals(OculoAiFailure.Kind.BLOCKED, f.kind);
        }
        try {
            AnthropicProvider.parseSmart(answer());
            fail();
        } catch (OculoAiFailure f) {
            assertEquals(OculoAiFailure.Kind.BAD_REPLY, f.kind);
        }
    }

    @Test
    public void aWholeSmartSearchAgainstTheStub() throws Exception {
        mStub.reply = answer("{\"query\":\"Captain America Brave New World official trailer\"}").toString();
        OculoSmartResult r = new AnthropicProvider().smartSearch(mBase, FAKE, Q, "en", "2026-11-28", 3000);
        assertEquals("Captain America Brave New World official trailer", r.query);
        StubHttp.Request req = mStub.last();
        assertEquals("/v1/messages", req.path);
        assertEquals(FAKE, req.headers.get("x-api-key"));
        assertEquals("2026-10-21", req.headers.get("anthropic-version"));
        assertNull(req.headers.get("authorization"));
        assertFalse(req.everythingBut("x-api-key").contains(FAKE));
    }

    @Test
    public void failures() throws Exception {
        mStub.reply = "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"invalid x-api-key\"}}";
        mStub.status = 401;
        assertEquals(OculoAiFailure.Kind.AUTH, kind());
        mStub.status = 403;
        assertEquals(OculoAiFailure.Kind.AUTH, kind());
        mStub.status = 429;
        assertEquals(OculoAiFailure.Kind.QUOTA, kind());
        mStub.status = 529;
        assertEquals(OculoAiFailure.Kind.HTTP, kind());
        mStub.status = 400;
        assertEquals(OculoAiFailure.Kind.HTTP, kind());
    }

    private OculoAiFailure.Kind kind() {
        try {
            new AnthropicProvider().smartSearch(mBase, FAKE, Q, "en", "2026-11-28", 1500);
            fail();
            return null;
        } catch (OculoAiFailure f) {
            assertFalse(String.valueOf(f.getMessage()).contains(FAKE));
            return f.kind;
        }
    }

    @Test
    public void keyCheck() {
        AnthropicProvider p = new AnthropicProvider();
        mStub.reply = "{\"data\":[],\"has_more\":true}";
        assertEquals(OculoAiProvider.Check.OK, p.checkKey(mBase, FAKE));
        assertEquals("GET", mStub.last().method);
        assertEquals("/v1/models?limit=1", mStub.last().path);
        assertEquals(FAKE, mStub.last().headers.get("x-api-key"));
        assertEquals("2026-10-21", mStub.last().headers.get("anthropic-version"));
        mStub.status = 401;
        assertEquals(OculoAiProvider.Check.REFUSED, p.checkKey(mBase, FAKE));
        mStub.status = 529;
        assertEquals(OculoAiProvider.Check.NETWORK, p.checkKey(mBase, FAKE));
    }

    @Test
    public void noSpeechToText() throws Exception {
        AnthropicProvider p = new AnthropicProvider();
        assertFalse(p.hasSpeechToText());
        assertNull(p.speechModel());
        try {
            p.transcribe(mBase, FAKE, new byte[44], "en", 1000);
            fail();
        } catch (OculoAiFailure f) {
            assertEquals(OculoAiFailure.Kind.UNSUPPORTED, f.kind);
        }
        assertTrue(mStub.requests.isEmpty());
    }
}
