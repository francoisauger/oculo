package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Oculo (0.15.0): does a search look like a request in natural language (worth a smart search) or plain keywords (sent
 * to YouTube as typed)? A cheap rule, no network, French, English and Spanish; unit-tested ({@code OculoSmartQueryTest}).
 * <p>
 * Natural when, with at least 3 words: it starts like a request or a question (« trouve-moi », « mets », « quel »,
 * « find », « show me », « what », « who »…, but not « how to » / « comment faire », which YouTube handles well), or it
 * holds a phrase that needs knowledge or a date (« dernier », « latest », « acteur principal », « who plays », « du
 * film »…), or it ends with a question mark; or it has 9 words or more. Everything else (« lofi », « harrison ford
 * trailer », « Indiana Jones ») is keywords. A false « natural » only costs one call and a few seconds (the result
 * is usually the same words); a false « keywords » is the plain search Oculo always did.
 */
public final class OculoSmartQuery {
    static final int MIN_WORDS = 3;
    static final int LONG_SENTENCE = 9;

    private static final String[] STARTS = {
            // fr
            "trouve", "cherche-moi", "cherche moi", "recherche-moi", "montre", "mets", "met-moi", "fais jouer", "fais-moi",
            "joue", "je veux", "je voudrais", "j'aimerais", "j'veux", "peux-tu", "peux tu", "pourrais-tu", "est-ce que",
            "c'est quoi", "quel ", "quelle ", "quels ", "quelles ", "qui ", "comment ", "pourquoi", "où ", "donne-moi",
            "donne moi", "propose", "lance", "affiche",
            // en
            "find", "show me", "play ", "put on", "i want", "i'd like", "i would like", "can you", "could you", "what",
            "which", "who", "how ", "why", "where", "give me", "search for", "look for", "get me", "let me see",
            // es
            "busca", "encuentra", "pon ", "quiero", "muéstrame", "muestrame", "qué ", "cuál", "quién", "cómo", "dónde"};

    /** Plain how-to searches: YouTube's own search is the right tool. */
    private static final String[] PLAIN_STARTS = {"how to ", "comment faire", "como hacer", "cómo hacer", "tuto"};

    private static final String[] MARKERS = {
            // fr
            "dernier", "dernière", "plus récent", "plus récente", "nouveau film", "nouvel album", "acteur principal",
            "actrice principale", "l'acteur qui", "l'actrice qui", "qui joue", "qui a joué", "qui chante", "celui avec",
            "celui où", "celle où", "du film", "de la série", "le gars qui", "la fille qui", "la chanson qui",
            "le chanteur de", "la chanteuse de", "cette année", "hier soir", "la semaine passée",
            // en
            "latest", "newest", "most recent", "last movie", "last film", "last album", "main actor", "lead actor",
            "the actor who", "the actress who", "who plays", "who played", "who sings", "starring", "the one with",
            "the one where", "from the movie", "from the show", "the guy who", "the girl who", "the song that",
            "the singer of", "this year", "last night", "last week",
            // es
            "último", "última", "más reciente", "actor principal", "quien canta"};

    private OculoSmartQuery() {
    }

    public static boolean looksNatural(@Nullable String query) {
        String q = normalize(query);
        if (q.isEmpty() || q.contains("://") || q.startsWith("#") || q.startsWith("@")) {
            return false;
        }
        int words = q.split(" ").length;
        if (words < MIN_WORDS) {
            return false;
        }
        for (String p : PLAIN_STARTS) {
            if (q.startsWith(p)) {
                return false;
            }
        }
        if (words >= LONG_SENTENCE || q.endsWith("?")) {
            return true;
        }
        String spaced = q + " ";
        for (String s : STARTS) {
            if (spaced.startsWith(s) && boundary(spaced, s.length())) {
                return true;
            }
        }
        for (String m : MARKERS) {
            int at = q.indexOf(m);
            if (at >= 0 && (at == 0 || !Character.isLetter(q.charAt(at - 1)))) {
                return true;
            }
        }
        return false;
    }

    /** « trouve » matches « trouve-moi » and « trouves », not « trouvez-vous »… enough: the next char is not a letter or is 's'. */
    private static boolean boundary(String s, int end) {
        if (end >= s.length()) {
            return true;
        }
        char c = s.charAt(end - 1);
        if (c == ' ') {
            return true;
        }
        char next = s.charAt(end);
        return !Character.isLetter(next) || (next == 's' && end + 1 < s.length() && !Character.isLetter(s.charAt(end + 1)));
    }

    /** Lower case, one space between words, typographic apostrophes made straight. */
    static String normalize(@Nullable String query) {
        if (query == null) {
            return "";
        }
        return query.toLowerCase(Locale.ROOT).replace('’', '\'').replace('‘', '\'').replaceAll("\\s+", " ").trim();
    }
}
