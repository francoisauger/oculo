package com.liskovsoft.smartyoutubetv2.common.oculo.ai.openrouter;

import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiFailure;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoAiProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.OculoSmartResult;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.StubHttp;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Base64;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** OpenRouter: request bodies, fake answers, and calls against a local stub only (never openrouter.ai). */
public class OpenRouterProviderTest {
    private static final String FAKE = "sk-or-v1-FAKE-oculo-test-key-0123456789abcdef";
    private static final String Q = "trouve-moi la bande-annonce du dernier film de l'acteur principal d'Indiana Jones";
    private StubHttp mStub;
    private String mBase;

    @Before
    public void setUp() throws Exception {
        mStub = new StubHttp();
        mBase = mStub.url("/api/v1");
    }

    @After
    public void tearDown() {
        mStub.close();
    }

    static JSONObject answer(String text) throws Exception {
        JSONObject msg = new JSONObject().put("role", "assistant").put("content", text)
                .put("annotations", new JSONArray().put(new JSONObject().put("type", "url_citation")
                        .put("url_citation", new JSONObject().put("url", "https://example.com").put("title", "x"))));
        return new JSONObject().put("id", "gen-test").put("model", "google/gemini-3.8-flash")
                .put("choices", new JSONArray().put(new JSONObject().put("index", 0).put("finish_reason", "stop").put("message", msg)))
                .put("usage", new JSONObject().put("prompt_tokens", 1300).put("completion_tokens", 80));
    }

    @Test
    public void smartBody() throws Exception {
        JSONObject b = OpenRouterProvider.smartBody(OpenRouterProvider.SMART_MODEL, Q, "fr", "2026-11-28");
        assertEquals("google/gemini-3.8-flash", b.getString("model"));
        JSONObject plugin = b.getJSONArray("plugins").getJSONObject(0);
        assertEquals("web", plugin.getString("id"));
        assertEquals(3, plugin.getInt("max_results"));
        assertEquals("low", b.getJSONObject("reasoning").getString("effort"));
        assertTrue(b.getJSONObject("reasoning").getBoolean("exclude"));
        JSONArray m = b.getJSONArray("messages");
        assertEquals("system", m.getJSONObject(0).getString("role"));
        assertTrue(m.getJSONObject(0).getString("content").contains("web search"));
        assertEquals("user", m.getJSONObject(1).getString("role"));
        assertTrue(m.getJSONObject(1).getString("content").contains(Q));
        // a model typed in Settings goes as is
        assertEquals("anthropic/claude-haiku-5.5", OpenRouterProvider.smartBody("anthropic/claude-haiku-5.5", Q, "fr", "x").getString("model"));
    }

    @Test
    public void parsesAnAnswer() throws Exception {
        OculoSmartResult r = OpenRouterProvider.parseSmart(answer("```json\n{\"query\":\"Captain America Brave New World bande-annonce\","
                + "\"understood\":\"Harrison Ford — Captain America: Brave New World\"}\n```"));
        assertEquals("Captain America Brave New World bande-annonce", r.query);
        assertEquals("in 1300 tok, 0 cached, out 80, 1 sources", r.usage);
        try {
            OpenRouterProvider.parseSmart(new JSONObject().put("choices", new JSONArray().put(new JSONObject().put("finish_reason", "content_filter")
                    .put("message", new JSONObject().put("role", "assistant").put("content", JSONObject.NULL)))));
            fail();
        } catch (OculoAiFailure f) {
            assertEquals(OculoAiFailure.Kind.BLOCKED, f.kind);
        }
        try {
            OpenRouterProvider.parseSmart(new JSONObject().put("choices", new JSONArray()));
            fail();
        } catch (OculoAiFailure f) {
            assertEquals(OculoAiFailure.Kind.BAD_REPLY, f.kind);
        }
    }

    @Test
    public void aWholeSmartSearchAgainstTheStub() throws Exception {
        mStub.reply = answer("{\"query\":\"Captain America Brave New World bande-annonce\"}").toString();
        OculoSmartResult r = new OpenRouterProvider().smartSearch(mBase, FAKE, Q, "fr", "2026-11-28", 3000);
        assertEquals("Captain America Brave New World bande-annonce", r.query);
        assertEquals("/api/v1/chat/completions", mStub.last().path);
        assertEquals("Bearer " + FAKE, mStub.last().headers.get("authorization"));
        assertFalse(mStub.last().everythingBut("authorization").contains(FAKE));
    }

    @Test
    public void noCreditsIsAQuotaProblem() throws Exception {
        mStub.status = 402;
        mStub.reply = "{\"error\":{\"code\":402,\"message\":\"Insufficient credits\"}}";
        try {
            new OpenRouterProvider().smartSearch(mBase, FAKE, Q, "fr", "2026-11-28", 2000);
            fail();
        } catch (OculoAiFailure f) {
            assertEquals(OculoAiFailure.Kind.QUOTA, f.kind);
            assertTrue(f.isKeyProblem());
            assertEquals("Insufficient credits", f.getMessage());
        }
    }

    @Test
    public void transcriptionIsJsonWithBase64Audio() throws Exception {
        byte[] wav = new byte[300];
        for (int i = 0; i < wav.length; i++) {
            wav[i] = (byte) (i * 7);
        }
        mStub.reply = "{\"text\":\" lofi girl \",\"usage\":{\"cost\":0.00012,\"input_tokens\":0,\"output_tokens\":0,\"seconds\":1.7}}";
        OculoAiProvider.Transcript t = new OpenRouterProvider().transcribe(mBase, FAKE, wav, "en", 3000);
        assertEquals("lofi girl", t.text);
        assertTrue(t.usage.contains("$0.00012"));
        StubHttp.Request req = mStub.last();
        assertEquals("/api/v1/audio/transcriptions", req.path);
        JSONObject body = new JSONObject(req.text());
        assertEquals("openai/gpt-transcribe", body.getString("model"));
        assertEquals("wav", body.getJSONObject("input_audio").getString("format"));
        assertEquals(Base64.getEncoder().encodeToString(wav), body.getJSONObject("input_audio").getString("data"));
        assertEquals("json", body.getString("response_format"));
        assertFalse(req.everythingBut("authorization").contains(FAKE));
    }

    @Test
    public void keyCheck() {
        OpenRouterProvider p = new OpenRouterProvider();
        mStub.reply = "{\"data\":{\"label\":\"x\",\"limit\":null}}";
        assertEquals(OculoAiProvider.Check.OK, p.checkKey(mBase, FAKE));
        assertEquals("/api/v1/key", mStub.last().path);
        assertEquals("GET", mStub.last().method);
        mStub.status = 401;
        assertEquals(OculoAiProvider.Check.REFUSED, p.checkKey(mBase, FAKE));
        mStub.status = 502;
        assertEquals(OculoAiProvider.Check.NETWORK, p.checkKey(mBase, FAKE));
    }

    @Test
    public void shape() {
        OpenRouterProvider p = new OpenRouterProvider();
        assertEquals("openrouter", p.id());
        assertTrue(p.hasSpeechToText());
        assertEquals("https://openrouter.ai/api/v1", p.defaultBaseUrl());
        assertEquals("sk-or-", p.keyPrefix());
    }
}
