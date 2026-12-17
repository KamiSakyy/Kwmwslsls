package com.tsuyu.line;

import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class LiveActionCatalogTest {
    @Test public void distinguishesFilmsFromSerials() throws Exception {
        assertEquals(LiveActionCatalog.FILMS, LiveActionCatalog.categoryOf(new JSONObject().put("type", "foreign-movie")));
        assertEquals(LiveActionCatalog.FILMS, LiveActionCatalog.categoryOf(new JSONObject().put("type", "multi-part-film")));
        assertEquals(LiveActionCatalog.SERIES, LiveActionCatalog.categoryOf(new JSONObject().put("type", "foreign-serial")));
    }

    @Test public void classifiesAsianForeignSerialsAsDramas() throws Exception {
        JSONObject material = new JSONObject().put("countries", new org.json.JSONArray().put("South Korea"));
        JSONObject koreanDrama = new JSONObject().put("type", "foreign-serial").put("material_data", material);
        assertEquals(LiveActionCatalog.DORAMAS, LiveActionCatalog.categoryOf(koreanDrama));
    }

    @Test public void recognizesAsianScriptsWithoutCountryMetadata() throws Exception {
        JSONObject material = new JSONObject().put("title_en", "별에서 온 그대");
        JSONObject koreanDrama = new JSONObject().put("type", "foreign-serial").put("material_data", material);
        assertEquals(LiveActionCatalog.DORAMAS, LiveActionCatalog.categoryOf(koreanDrama));
    }
}
