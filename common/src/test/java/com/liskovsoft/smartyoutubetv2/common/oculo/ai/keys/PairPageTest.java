package com.liskovsoft.smartyoutubetv2.common.oculo.ai.keys;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.security.SecureRandom;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The page template is filled completely and its config cannot break out of its script. */
public class PairPageTest {
    private static String read(String path) throws Exception {
        File f = new File(path);
        if (!f.exists()) {
            f = new File("common/" + path); // run from the repository root
        }
        return new String(Files.readAllBytes(f.toPath()), "UTF-8");
    }

    @Test
    public void fillsTheShippedTemplate() throws Exception {
        String template = read("src/main/assets/oculo/keys/pair.html");
        String seal = read("src/main/assets/oculo/keys/seal.js");
        KeyPairing p = KeyPairing.create("gemini", new SecureRandom(), 0);
        String page = PairPage.fill(template, seal, PairPage.config(p, "en", "Gemini", "https://aistudio.google.com/apikey", "aistudio.google.com/apikey"));
        assertFalse(page.contains("/*CONFIG*/"));
        assertFalse(page.contains("/*SEAL*/"));
        assertTrue(page.contains(p.publicKey()));
        assertTrue(page.contains(p.session()));
        assertTrue(page.contains("\"lang\":\"en\""));
        assertTrue(page.contains("\"provider\":\"Gemini\""));
        assertTrue(page.contains("window.OculoSeal"));
        assertTrue(seal.contains("oculo key v1"));
        // nothing is loaded from elsewhere: no external script, style or font
        assertFalse(page.contains("<script src"));
        assertFalse(page.contains("<link"));
        // the code is never in the page: it comes in the QR code's #fragment
        assertFalse(page.contains(p.code()));
        assertFalse(page.contains(p.displayCode()));
    }

    @Test
    public void configCannotCloseTheScript() throws Exception {
        String page = PairPage.fill("<script>var C = /*CONFIG*/null;</script>/*SEAL*/", "x</script>y",
                new JSONObject().put("lang", "</script><script>alert(1)</script>"));
        assertFalse(page.contains("</script><script>alert"));
        assertTrue(page.contains("x<\\/script>y"));
    }
}
