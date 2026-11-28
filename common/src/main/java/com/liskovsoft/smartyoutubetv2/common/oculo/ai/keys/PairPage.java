package com.liskovsoft.smartyoutubetv2.common.oculo.ai.keys;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Oculo (0.15.0): the one page the pairing server serves, {@code assets/oculo/keys/pair.html} with everything inlined
 * (the sealing script {@code assets/oculo/keys/seal.js} and this session's settings), so that nothing else is ever
 * requested from the TV. The page uses the phone's own fonts; the Oculo mark is an inline SVG.
 */
public final class PairPage {
    private PairPage() {
    }

    /** Pure: fills the template (unit-tested). */
    public static String fill(String template, String seal, JSONObject config) {
        // a script's text must not close its own tag
        String cfg = config.toString().replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026");
        return template
                .replace("/*SEAL*/", seal.replace("</script", "<\\/script"))
                .replace("/*CONFIG*/null", cfg);
    }

    /** The page's settings: language, the session's public key and id, the key name, the provider's name and key page. */
    public static JSONObject config(KeyPairing p, String lang, String providerName, String keyUrl, String keyUrlLabel) {
        JSONObject o = new JSONObject();
        try {
            o.put("lang", "fr".equals(lang) ? "fr" : "en");
            o.put("pub", p.publicKey());
            o.put("session", p.session());
            o.put("name", p.name());
            o.put("provider", providerName);
            o.put("keyUrl", keyUrl);
            o.put("keyUrlLabel", keyUrlLabel);
        } catch (org.json.JSONException ignored) {
        }
        return o;
    }

    /** The page for this session, in the app's language ("fr" or anything else = English). */
    public static byte[] build(Context c, KeyPairing p, String lang, String providerName, String keyUrl, String keyUrlLabel) throws IOException {
        String template = new String(asset(c, "oculo/keys/pair.html"), KeyBox.UTF_8);
        String seal = new String(asset(c, "oculo/keys/seal.js"), KeyBox.UTF_8);
        return fill(template, seal, config(p, lang, providerName, keyUrl, keyUrlLabel)).getBytes(KeyBox.UTF_8);
    }

    private static byte[] asset(Context c, String path) throws IOException {
        try (InputStream in = c.getAssets().open(path)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream(65536);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                b.write(buf, 0, n);
            }
            return b.toByteArray();
        }
    }
}
