package com.tsuyu.line;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class LiveActionCatalogTest {
    @Test public void distinguishesFilmsFromSerials() {
        assertEquals(LiveActionCatalog.FILMS, LiveActionCatalog.categoryOfType("foreign-movie", false));
        assertEquals(LiveActionCatalog.FILMS, LiveActionCatalog.categoryOfType("multi-part-film", false));
        assertEquals(LiveActionCatalog.SERIES, LiveActionCatalog.categoryOfType("foreign-serial", false));
    }

    @Test public void classifiesAsianForeignSerialsAsDramas() {
        assertTrue(LiveActionCatalog.isAsianCountry("South Korea"));
        assertEquals(LiveActionCatalog.DORAMAS,
                LiveActionCatalog.categoryOfType("foreign-serial", LiveActionCatalog.isAsianCountry("South Korea")));
    }

    @Test public void recognizesAsianScriptsWithoutCountryMetadata() {
        assertTrue(LiveActionCatalog.hasAsianScript("별에서 온 그대"));
        assertEquals(LiveActionCatalog.DORAMAS,
                LiveActionCatalog.categoryOfType("foreign-serial", LiveActionCatalog.hasAsianScript("별에서 온 그대")));
    }
}
