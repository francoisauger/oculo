package com.liskovsoft.smartyoutubetv2.common.oculo.ai;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Plain keywords go straight to YouTube; requests in plain words go to the smart search. */
public class OculoSmartQueryTest {
    private static void natural(String q) {
        assertTrue("should be natural: " + q, OculoSmartQuery.looksNatural(q));
    }

    private static void keywords(String q) {
        assertFalse("should be keywords: " + q, OculoSmartQuery.looksNatural(q));
    }

    @Test
    public void plainKeywords() {
        keywords(null);
        keywords("");
        keywords("   ");
        keywords("lofi");
        keywords("lofi hip hop radio");
        keywords("MrBeast");
        keywords("Indiana Jones");
        keywords("harrison ford trailer");
        keywords("bande annonce dune 2");
        keywords("the lord of the rings");
        keywords("whole lotta love");
        keywords("whatsapp web tutorial");
        keywords("how to tie a tie");
        keywords("comment faire du pain maison");
        keywords("https://www.youtube.com/watch?v=abc");
        keywords("#shorts funny cats");
        keywords("@veritasium new video");
    }

    @Test
    public void requestsInPlainWords() {
        natural("trouve-moi la bande-annonce du dernier film de l'acteur principal d'Indiana Jones");
        natural("Trouve-moi la bande-annonce du dernier film de l’acteur principal d’Indiana Jones");
        natural("mets la dernière vidéo de Cyprien");
        natural("quel est le dernier album de Taylor Swift");
        natural("show me the trailer of the latest Christopher Nolan movie");
        natural("the latest Christopher Nolan movie trailer");
        natural("who sings this song from the movie Top Gun");
        natural("find the song that goes never gonna give you up");
        natural("le gars qui fait des vidéos de cuisine japonaise");
        natural("c'est quoi le film avec le robot et la plante");
        natural("does anyone know a good documentary about whales?");
        natural("quiero ver el último video de Ibai");
        natural("the one where they build a pool in the backyard with a tiny house");
    }
}
