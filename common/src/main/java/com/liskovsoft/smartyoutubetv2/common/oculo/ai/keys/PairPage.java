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
        return config(p, lang, providerName, keyUrl, keyUrlLabel, "", "", false, false);
    }

    /**
     * The same (0.16.0) with the provider's id (« openai »: the page then warns when a pasted key looks like another
     * service's), whether its free tier usually covers a TV, and whether this key is the one for voice only.
     */
    public static JSONObject config(KeyPairing p, String lang, String providerName, String keyUrl, String keyUrlLabel, String providerId,
                                    String keyPrefix, boolean freeTier, boolean voiceSlot) {
        JSONObject o = new JSONObject();
        try {
            o.put("lang", "fr".equals(lang) ? "fr" : "en");
            o.put("pub", p.publicKey());
            o.put("session", p.session());
            o.put("name", p.name());
            o.put("provider", providerName);
            o.put("keyUrl", keyUrl);
            o.put("keyUrlLabel", keyUrlLabel);
            o.put("providerId", providerId);
            o.put("keyPrefix", keyPrefix);
            o.put("free", freeTier);
            o.put("use", voiceSlot ? "voice" : "all");
        } catch (org.json.JSONException ignored) {
        }
        return o;
    }

    /** The page for this session, in the app's language ("fr" or anything else = English). */
    public static byte[] build(Context c, KeyPairing p, String lang, JSONObject config) throws IOException {
        String template = new String(asset(c, "oculo/keys/pair.html"), KeyBox.UTF_8);
        String seal = new String(asset(c, "oculo/keys/seal.js"), KeyBox.UTF_8);
        return fill(template, seal, config).getBytes(KeyBox.UTF_8);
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
