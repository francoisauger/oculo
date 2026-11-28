package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import androidx.annotation.Nullable;

import org.json.JSONObject;

/**
 * Oculo (0.15.0): what a smart search understood. {@link #query} is the YouTube search to run, {@link #understood} the
 * short line shown on screen (« Harrison Ford — Captain America: Brave New World, bande-annonce »), {@link #title} and
 * {@link #channel} what to prefer among the results ("" when nothing in particular). {@link #usage} is for the log.
 */
public final class OculoSmartResult {
    public static final int MAX_QUERY = 150;
    public static final int MAX_LINE = 140;

    public final String query;
    public final String understood;
    public final String title;
    public final String channel;
    public String usage = "";

    public OculoSmartResult(String query, String understood, String title, String channel) {
        this.query = query;
        this.understood = understood;
        this.title = title;
        this.channel = channel;
    }

    /**
     * The model's answer (lenient: the first {...} in the text, which may come with prose or a code fence around it).
     * Null when there is no usable query; then the caller searches the original words.
     */
    @Nullable
    public static OculoSmartResult parse(@Nullable String answer) {
        if (answer == null) {
            return null;
        }
        int a = answer.indexOf('{');
        int z = answer.lastIndexOf('}');
        if (a < 0 || z <= a) {
            return null;
        }
        JSONObject o;
        try {
            o = new JSONObject(answer.substring(a, z + 1));
        } catch (Exception e) {
            return null;
        }
        String query = clean(o.optString("query", ""), MAX_QUERY);
        if (query.isEmpty()) {
            return null;
        }
        String understood = clean(o.optString("understood", ""), MAX_LINE);
        return new OculoSmartResult(query, understood.isEmpty() ? query : understood,
                clean(o.optString("title", ""), MAX_LINE), clean(o.optString("channel", ""), MAX_LINE));
    }

    /** One line: no line breaks, no surrounding quotes or spaces, at most {@code max} characters. */
    static String clean(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.replaceAll("[\\r\\n\\t]+", " ").replaceAll("\\s{2,}", " ").trim();
        t = t.replaceAll("^[\"'«»“”\\s]+|[\"'«»“”\\s]+$", "");
        if ("null".equalsIgnoreCase(t)) {
            return "";
        }
        if (t.length() > max) {
            t = t.substring(0, max - 1).trim() + "…";
        }
        return t;
    }

    /** True when the query is, give or take case and spaces, the words that were typed or said. */
    public boolean sameAs(String original) {
        return norm(query).equals(norm(original));
    }

    private static String norm(String s) {
        return s == null ? "" : s.toLowerCase(java.util.Locale.ROOT).replaceAll("[\\p{Punct}\\s]+", " ").trim();
    }
}
