package com.tsuyu.line;

import org.junit.Assert;
import org.junit.Test;

public class SearchEngineTest {
    @Test
    public void testLayoutSwitch() {
        Assert.assertEquals("наруто", SearchEngine.layoutSwitch("yfhenj"));
        Assert.assertEquals("клинок", SearchEngine.layoutSwitch("rkbyjr"));
        Assert.assertEquals("привет", SearchEngine.layoutSwitch("ghbdtn"));
        Assert.assertEquals("атака титанов", SearchEngine.layoutSwitch("fnfrf nbnfyjd"));
        Assert.assertEquals("one piece", SearchEngine.layoutSwitch("щту зшусу"));
    }

    @Test
    public void testTransliteration() {
        Assert.assertEquals("klinok", SearchEngine.cyrillicToLatin("клинок"));
        Assert.assertEquals("naruto", SearchEngine.cyrillicToLatin("наруто"));
        Assert.assertEquals("berserk", SearchEngine.cyrillicToLatin("берсерк"));
        Assert.assertEquals("клинок", SearchEngine.latinToCyrillic("klinok"));
        Assert.assertEquals("наруто", SearchEngine.latinToCyrillic("naruto"));
    }

    @Test
    public void testLevenshtein() {
        Assert.assertEquals(0, SearchEngine.levenshtein("клинок", "клинок"));
        Assert.assertEquals(1, SearchEngine.levenshtein("клинак", "клинок"));
        Assert.assertEquals(1, SearchEngine.levenshtein("титаноф", "титанов"));
        Assert.assertEquals(1, SearchEngine.levenshtein("нарута", "наруто"));
    }

    @Test
    public void testMatches() {
        Anime a = new Anime();
        a.title = "Клинок, рассекающий демонов";
        a.original = "Kimetsu no Yaiba";

        // Exact & substring
        Assert.assertTrue(SearchEngine.matches(a, "клинок"));
        Assert.assertTrue(SearchEngine.matches(a, "демонов"));
        Assert.assertTrue(SearchEngine.matches(a, "Kimetsu"));

        // Out of order word tokens
        Assert.assertTrue(SearchEngine.matches(a, "демонов клинок"));
        Assert.assertTrue(SearchEngine.matches(a, "клинок демонов"));

        // Typo tolerance
        Assert.assertTrue(SearchEngine.matches(a, "клинак"));

        // Keyboard layout switch
        Assert.assertTrue(SearchEngine.matches(a, "rkbyjr"));

        // Transliteration
        Assert.assertTrue(SearchEngine.matches(a, "klinok"));
    }

    @Test
    public void testSeasonAndYearParsing() {
        SearchEngine.ParsedQuery pq1 = SearchEngine.parseQuery("Клинок рассекающий демонов 3 сезон");
        Assert.assertEquals("Клинок рассекающий демонов", pq1.cleanQuery);
        Assert.assertEquals(3, pq1.season);

        SearchEngine.ParsedQuery pq2 = SearchEngine.parseQuery("Магическая битва s2 2023");
        Assert.assertEquals("Магическая битва", pq2.cleanQuery);
        Assert.assertEquals(2, pq2.season);
        Assert.assertEquals(2023, pq2.year);

        SearchEngine.ParsedQuery pq3 = SearchEngine.parseQuery("Атака титанов 4");
        Assert.assertEquals("Атака титанов", pq3.cleanQuery);
        Assert.assertEquals(4, pq3.season);

        SearchEngine.ParsedQuery pq4 = SearchEngine.parseQuery("Re:Zero 2024");
        Assert.assertEquals("Re:Zero", pq4.cleanQuery);
        Assert.assertEquals(2024, pq4.year);
    }

    @Test
    public void testMatchScoreSeasonMatching() {
        Anime s1 = new Anime();
        s1.title = "Клинок, рассекающий демонов";
        s1.year = 2019;

        Anime s3 = new Anime();
        s3.title = "Клинок, рассекающий демонов: Деревня кузнецов (3 сезон)";
        s3.year = 2023;

        double score1 = SearchEngine.matchScore(s1, "Клинок 3 сезон");
        double score3 = SearchEngine.matchScore(s3, "Клинок 3 сезон");

        Assert.assertTrue("Season 3 should score significantly higher than Season 1", score3 > score1);
    }
}
