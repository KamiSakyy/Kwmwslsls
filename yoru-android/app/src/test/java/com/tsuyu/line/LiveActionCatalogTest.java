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
}
