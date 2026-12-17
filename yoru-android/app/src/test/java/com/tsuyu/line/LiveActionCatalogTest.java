package com.tsuyu.line;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class LiveActionCatalogTest {
    @Test public void distinguishesFilmsFromSerials() {
        assertEquals(LiveActionCatalog.FILMS, LiveActionCatalog.categoryOfType("foreign-movie", false));
        assertEquals(LiveActionCatalog.FILMS, LiveActionCatalog.categoryOfType("russian-movie", false));
        assertEquals(LiveActionCatalog.FILMS, LiveActionCatalog.categoryOfType("multi-part-film", false));
        assertEquals(LiveActionCatalog.SERIES, LiveActionCatalog.categoryOfType("foreign-serial", false));
        assertEquals(LiveActionCatalog.SERIES, LiveActionCatalog.categoryOfType("russian-serial", false));
        assertEquals(LiveActionCatalog.SERIES, LiveActionCatalog.categoryOfType("cartoon-serial", false));
    }

    @Test public void usesTsuyuKodikCategoryTypesAndDramaCountries() {
        assertEquals("foreign-movie,russian-movie,multi-part-film", LiveActionCatalog.apiTypes(LiveActionCatalog.FILMS));
        assertEquals("foreign-serial,russian-serial,cartoon-serial", LiveActionCatalog.apiTypes(LiveActionCatalog.SERIES));
        assertEquals("foreign-serial", LiveActionCatalog.apiTypes(LiveActionCatalog.DORAMAS));
        ApiRepository.Filter filter = new ApiRepository.Filter();
        assertEquals("foreign-serial", LiveActionCatalog.catalogParams("", 1, filter, LiveActionCatalog.DORAMAS).get("types"));
        assertEquals("Корея Южная,Китай,Япония,Таиланд,Тайвань", LiveActionCatalog.catalogParams("", 1, filter, LiveActionCatalog.DORAMAS).get("countries"));
        assertEquals("kinopoisk_rating", LiveActionCatalog.catalogParams("", 1, filter, LiveActionCatalog.DORAMAS).get("sort"));
    }

    @Test public void searchesTitlesLikeTsuyuThenFiltersLocally() {
        ApiRepository.Filter filter = new ApiRepository.Filter();
        java.util.Map<String, String> params = LiveActionCatalog.catalogParams("Kingdom", 1, filter, LiveActionCatalog.DORAMAS);
        assertEquals("Kingdom", params.get("title"));
        assertEquals("50", params.get("limit"));
        org.junit.Assert.assertTrue(!params.containsKey("types"));
    }

    @Test public void classifiesAsianForeignSerialsAsDramas() {
        assertTrue(LiveActionCatalog.isAsianCountry("South Korea"));
        assertTrue(LiveActionCatalog.isAsianCountry("Таиланд"));
        assertEquals(LiveActionCatalog.DORAMAS,
                LiveActionCatalog.categoryOfType("foreign-serial", LiveActionCatalog.isAsianCountry("South Korea")));
    }

    @Test public void recognizesAsianScriptsWithoutCountryMetadata() {
        assertTrue(LiveActionCatalog.hasAsianScript("별에서 온 그대"));
        assertEquals(LiveActionCatalog.DORAMAS,
                LiveActionCatalog.categoryOfType("foreign-serial", LiveActionCatalog.hasAsianScript("별에서 온 그대")));
    }

    @Test public void siteSeedFindsBlackMirrorAndKeepsItsCollapsEpisodes() throws Exception {
        String fixture = "[{\"collaps_id\":349,\"kinopoisk_id\":\"655800\",\"imdb_id\":\"2085059\","
                + "\"title\":\"Черное зеркало\",\"original_title\":\"Black Mirror\",\"year\":2011,"
                + "\"category\":\"series\",\"type\":\"series\",\"poster\":\"https://images.example/poster.jpg\","
                + "\"iframe_url\":\"https://api.datavex.ws/embed/movie/349\",\"countries\":[\"Великобритания\"],"
                + "\"genres\":[\"Фантастика\"],\"seasons\":[{\"season\":1,\"episodes\":[{\"episode\":1,"
                + "\"name\":\"The National Anthem\",\"iframe_url\":\"https://api.datavex.ws/embed/movie/349?season=1&episode=1\"}]}]}]";
        org.json.JSONObject probe = new org.json.JSONArray(fixture).getJSONObject(0);
        Anime parsed = LiveActionProviders.fromCollaps(probe);
        assertTrue("fromCollaps rejected fixture: collaps_id=" + probe.optInt("collaps_id", -1)
                + ", kp=" + probe.optString("kinopoisk_id", "missing") + ", title=" + probe.optString("title", "missing"), parsed != null);
        java.util.ArrayList<Anime> rows = LiveActionCatalog.parseSiteSeed(fixture);
        Anime blackMirror = null;
        for (Anime row : rows) if (row.kpId == 655800) blackMirror = row;
        if (blackMirror == null) {
            StringBuilder diagnostic = new StringBuilder("rows=").append(rows.size());
            for (Anime row : rows) diagnostic.append("; ").append(row.title).append("/").append(row.kpId).append("/").append(row.id).append("/").append(row.source);
            assertTrue(diagnostic.toString(), false);
        }
        assertTrue(blackMirror != null);
        assertEquals(LiveActionCatalog.SERIES, LiveActionCatalog.categoryOfAnime(blackMirror));
        assertTrue(LiveActionCatalog.matchesQuery(blackMirror, "Чёрное зеркало"));
        assertTrue(LiveActionCatalog.matchesQuery(blackMirror, "Black Mirror"));
        assertEquals("tt2085059", blackMirror.imdbId);
        assertTrue(!blackMirror.episodeList.isEmpty());
        assertTrue(!blackMirror.episodeList.get(0).variants.isEmpty());
    }

    @Test public void suppliedSiteSeriesSeedMakesGameOfThronesDiscoverable() throws Exception {
        java.util.ArrayList<Anime> rows = LiveActionCatalog.parseSiteSeed("[]");
        Anime thrones = null;
        for (Anime row : rows) if (row.kpId == 464963) thrones = row;
        assertTrue(thrones != null);
        assertEquals("Игра престолов", thrones.title);
        assertEquals(LiveActionCatalog.SERIES, LiveActionCatalog.categoryOfAnime(thrones));
        assertTrue(LiveActionCatalog.matchesQuery(thrones, "Game of Thrones"));
    }

    @Test public void normalizesImdbIdentifiersFromCollapsSiteData() {
        assertEquals("tt2085059", LiveActionCatalog.normalizeImdbId("2085059"));
        assertEquals("tt0944947", LiveActionCatalog.normalizeImdbId("tt0944947"));
        assertEquals("", LiveActionCatalog.normalizeImdbId("not-an-imdb-id"));
    }
}
