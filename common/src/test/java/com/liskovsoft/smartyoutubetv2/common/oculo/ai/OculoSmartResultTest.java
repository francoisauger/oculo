package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The smart search answer: lenient JSON, one-line fields, no query = plain search. */
public class OculoSmartResultTest {
    @Test
    public void readsTheFields() {
        OculoSmartResult r = OculoSmartResult.parse("{\"query\": \"Harrison Ford Captain America Brave New World bande-annonce\","
                + " \"understood\": \"Harrison Ford — Captain America: Brave New World (2025), bande-annonce\","
                + " \"title\": \"Captain America: Brave New World\", \"channel\": \"Marvel Entertainment\"}");
        assertEquals("Harrison Ford Captain America Brave New World bande-annonce", r.query);
        assertEquals("Harrison Ford — Captain America: Brave New World (2025), bande-annonce", r.understood);
        assertEquals("Captain America: Brave New World", r.title);
        assertEquals("Marvel Entertainment", r.channel);
    }

    @Test
    public void toleratesProseAndFences() {
        OculoSmartResult r = OculoSmartResult.parse("Here you go:\n```json\n{\"query\":\"  \\\"lofi girl\\\"\\n \"}\n```");
        assertEquals("lofi girl", r.query);
        assertEquals("lofi girl", r.understood); // no line: the query is shown
        assertEquals("", r.title);
        assertEquals("", r.channel);
    }

    @Test
    public void noQueryMeansPlainSearch() {
        assertNull(OculoSmartResult.parse(null));
        assertNull(OculoSmartResult.parse(""));
        assertNull(OculoSmartResult.parse("I can't help with that."));
        assertNull(OculoSmartResult.parse("{\"understood\": \"x\"}"));
        assertNull(OculoSmartResult.parse("{\"query\": \"\"}"));
        assertNull(OculoSmartResult.parse("{\"query\": null}"));
        assertNull(OculoSmartResult.parse("{not json"));
    }

    @Test
    public void longFieldsAreCut() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            sb.append("word ");
        }
        OculoSmartResult r = OculoSmartResult.parse("{\"query\": \"" + sb + "\", \"understood\": \"" + sb + sb + "\"}");
        assertTrue(r.query.length() <= OculoSmartResult.MAX_QUERY);
        assertTrue(r.understood.length() <= OculoSmartResult.MAX_LINE);
        assertTrue(r.understood.endsWith("…"));
    }

    @Test
    public void sameAsTheWords() {
        OculoSmartResult r = OculoSmartResult.parse("{\"query\": \"Lofi Hip Hop\"}");
        assertTrue(r.sameAs("lofi hip hop"));
        assertTrue(r.sameAs(" lofi  hip hop! "));
        assertFalse(r.sameAs("lofi"));
    }
}
