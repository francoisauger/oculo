package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import com.liskovsoft.smartyoutubetv2.common.oculo.ai.anthropic.AnthropicProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.gemini.GeminiProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.openai.OpenAiProvider;
import com.liskovsoft.smartyoutubetv2.common.oculo.ai.openrouter.OpenRouterProvider;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The shared pieces of 0.16.0: the provider list, model overrides, the stub address, the transport helpers. */
public class OculoAiCoreTest {
    @Test
    public void fourProvidersInOrder() {
        String[] ids = {"gemini", "openai", "anthropic", "openrouter"};
        assertEquals(ids.length, OculoAi.providers().size());
        Set<String> prefixes = new HashSet<>();
        for (int i = 0; i < ids.length; i++) {
            OculoAiProvider p = OculoAi.providers().get(i);
            assertEquals(ids[i], p.id());
            assertTrue(p.defaultBaseUrl().startsWith("https://"));
            assertTrue(p.keyPageUrl().startsWith("https://"));
            assertTrue(p.keyPageUrl().endsWith(p.keyPageLabel()));
            assertTrue(OculoAiModels.valid(p.smartSearchModel()));
            assertTrue(p.speechModel() == null || OculoAiModels.valid(p.speechModel()));
            assertEquals(p.hasSpeechToText(), p.speechModel() != null);
            prefixes.add(p.keyPrefix());
        }
        assertEquals(4, prefixes.size());
        // the voice slot is offered only the providers that can hear
        assertEquals(3, OculoAi.speechProviders().size());
        for (OculoAiProvider p : OculoAi.speechProviders()) {
            assertFalse(p instanceof AnthropicProvider);
        }
        assertEquals("Gemini", OculoAi.provider("gemini").displayName());
        assertNull(OculoAi.provider("nope"));
        assertTrue(new GeminiProvider().hasFreeTier());
    }

    @Test
    public void slots() {
        assertEquals(OculoAiSlot.MAIN, OculoAiSlot.of("main"));
        assertEquals(OculoAiSlot.VOICE, OculoAiSlot.of("voice"));
        assertNull(OculoAiSlot.of("gemini"));
        // the slot names are valid key-file names (also the AES-GCM additional data)
        for (OculoAiSlot s : OculoAiSlot.values()) {
            assertTrue(com.liskovsoft.smartyoutubetv2.common.oculo.ai.keys.KeyBox.validName(s.id));
        }
    }

    @Test
    public void modelOverrides() {
        String spec = "anthropic.smart=claude-sonnet-5-5;openai.speech=gpt-4o-mini-transcribe;openrouter.smart=anthropic/claude-haiku-5.5";
        assertEquals("claude-sonnet-5-5", OculoAiModels.pick(spec, "anthropic", "smart"));
        assertEquals("gpt-4o-mini-transcribe", OculoAiModels.pick(spec, "openai", "speech"));
        assertEquals("anthropic/claude-haiku-5.5", OculoAiModels.pick(spec, "openrouter", "smart"));
        assertNull(OculoAiModels.pick(spec, "openai", "smart"));
        assertNull(OculoAiModels.pick("", "openai", "smart"));
        assertNull(OculoAiModels.pick(null, "openai", "smart"));
        assertNull(OculoAiModels.pick("openai.smart=bad model;", "openai", "smart"));
        assertTrue(OculoAiModels.valid("openai/gpt-6.1-terra:online"));
        assertFalse(OculoAiModels.valid("x"));
        assertFalse(OculoAiModels.valid("a b"));
        assertFalse(OculoAiModels.valid("../etc"));
        assertFalse(OculoAiModels.valid(null));
    }

    @Test
    public void stubAddress() {
        assertEquals("http://10.0.2.2:8799/gemini/v1beta", OculoAi.stubUrl("http://10.0.2.2:8799/", new GeminiProvider()));
        assertEquals("http://10.0.2.2:8799/openai/v1", OculoAi.stubUrl("http://10.0.2.2:8799", new OpenAiProvider()));
        assertEquals("http://10.0.2.2:8799/anthropic/v1", OculoAi.stubUrl("http://10.0.2.2:8799", new AnthropicProvider()));
        assertEquals("http://10.0.2.2:8799/openrouter/api/v1", OculoAi.stubUrl("http://10.0.2.2:8799", new OpenRouterProvider()));
    }

    @Test
    public void base64MatchesTheJdk() {
        for (int n = 0; n < 40; n++) {
            byte[] b = new byte[n];
            for (int i = 0; i < n; i++) {
                b[i] = (byte) (i * 37 + n);
            }
            assertEquals(Base64.getEncoder().encodeToString(b), OculoAiHttp.base64(b));
        }
    }

    @Test
    public void multipart() {
        byte[] body = OculoAiHttp.multipart("B", new String[] {"model", "m1", "skip", null, "prompt", "p"}, "file", "v.wav", "audio/wav",
                "DATA".getBytes(StandardCharsets.UTF_8));
        assertEquals("--B\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\nm1\r\n"
                + "--B\r\nContent-Disposition: form-data; name=\"prompt\"\r\n\r\np\r\n"
                + "--B\r\nContent-Disposition: form-data; name=\"file\"; filename=\"v.wav\"\r\nContent-Type: audio/wav\r\n\r\nDATA\r\n--B--\r\n",
                new String(body, StandardCharsets.UTF_8));
        assertEquals("multipart/form-data; boundary=B", OculoAiHttp.multipartType("B"));
    }

    @Test
    public void errorMessagesAndPrompts() {
        assertEquals("nope", OculoAiHttp.errorMessage("{\"error\":{\"message\":\"nope\"}}"));
        assertEquals("plain", OculoAiHttp.errorMessage("{\"error\":\"plain\"}"));
        assertEquals("not json", OculoAiHttp.errorMessage("not json"));
        assertTrue(OculoAiPrompts.smartSystem("web search").contains("Use web search whenever"));
        assertEquals(1, OculoAiPrompts.smartUser("a » b « c", "en", "d").split("»", -1).length - 1);
        assertEquals("", OculoAiPrompts.cleanTranscript("[BLANK_AUDIO]"));
        assertEquals("lofi", OculoAiPrompts.cleanTranscript(" « lofi » "));
    }
}
