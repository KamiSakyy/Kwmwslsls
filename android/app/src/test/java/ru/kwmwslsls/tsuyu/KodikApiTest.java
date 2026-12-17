package ru.kwmwslsls.tsuyu;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class KodikApiTest {
    @Test public void mapsEachCatalogCategoryToItsMediaTypes() {
        assertEquals("anime-serial,anime-movie", KodikApi.typesForCategory("anime"));
        assertEquals("foreign-movie,russian-movie,multi-part-film", KodikApi.typesForCategory("film"));
        assertEquals("foreign-serial", KodikApi.typesForCategory("dorama"));
        assertEquals("foreign-serial,russian-serial,cartoon-serial", KodikApi.typesForCategory("series"));
    }

    @Test public void allCategoryIncludesMoviesSeriesAndAnimation() {
        String types = KodikApi.typesForCategory("all");
        assertTrue(types.contains("foreign-movie"));
        assertTrue(types.contains("russian-serial"));
        assertTrue(types.contains("anime-movie"));
        assertTrue(types.contains("cartoon-serial"));
    }
}
