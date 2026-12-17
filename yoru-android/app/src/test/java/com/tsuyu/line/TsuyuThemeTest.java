package com.tsuyu.line;

import org.junit.Test;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class TsuyuThemeTest {
    @Test
    public void onAccentSelectsReadableForeground() {
        assertEquals(0xffffffff, TsuyuTheme.onAccent(TsuyuTheme.ACCENT));
        assertEquals(0xffffffff, TsuyuTheme.onAccent(0xff101216));
        assertEquals(0xff090b0f, TsuyuTheme.onAccent(0xffffffff));
        assertEquals(0xff090b0f, TsuyuTheme.onAccent(0xffc8a7ff));
        assertEquals(0xff090b0f, TsuyuTheme.onAccent(0xff5ae4a8));
    }

    @Test
    public void blendAndSoftProduceOpaqueColors() {
        assertEquals(0xff000000, TsuyuTheme.blend(0xff000000, 0xffffffff, 0f));
        assertEquals(0xffffffff, TsuyuTheme.blend(0xff000000, 0xffffffff, 1f));
        int soft = TsuyuTheme.accentSoft(TsuyuTheme.ACCENT);
        assertEquals(0xff, (soft >>> 24) & 0xff);
        assertTrue((soft & 0xff) > ((soft >> 16) & 0xff));
        assertEquals(TsuyuTheme.ACCENT_LINK, TsuyuTheme.accentLink(TsuyuTheme.ACCENT));
    }

    @Test
    public void formatsDurationStatsAndPlurals() {
        Anime a = new Anime();
        a.title = "Frieren";
        a.studio = "Madhouse";
        a.score = 9.1;
        a.year = 2023;
        a.episodes = 28;
        a.durationMinutes = 24;
        assertEquals("24:00", TsuyuTheme.durationBadge(a));
        assertEquals("Madhouse", TsuyuTheme.channelName(a));
        assertTrue(TsuyuTheme.statsLine(a).contains("9.1"));
        assertTrue(TsuyuTheme.statsLine(a).contains("2023"));

        Anime movie = new Anime();
        movie.durationMinutes = 125;
        assertEquals("2:05:00", TsuyuTheme.durationBadge(movie));

        assertEquals("1 серия", TsuyuTheme.seriesCountLabel(1));
        assertEquals("2 серии", TsuyuTheme.seriesCountLabel(2));
        assertEquals("5 серий", TsuyuTheme.seriesCountLabel(5));
        assertEquals("11 серий", TsuyuTheme.seriesCountLabel(11));
        assertEquals("21 серия", TsuyuTheme.seriesCountLabel(21));
    }

    @Test
    public void bucketTitleAndDeduplication() {
        assertEquals("Смотрю", TsuyuTheme.bucketTitle("watching"));
        assertEquals("", TsuyuTheme.bucketTitle(""));
        Anime a1 = new Anime();
        a1.source = "yoru";
        a1.id = "100";
        a1.title = "One";
        Anime a2 = new Anime();
        a2.source = "yoru";
        a2.id = "100";
        a2.title = "One Dup";
        Anime a3 = new Anime();
        a3.source = "yoru";
        a3.id = "200";
        a3.title = "Two";
        List<Anime> out = TsuyuTheme.uniqueByKey(Arrays.asList(a1, a2, a3, null));
        assertEquals(2, out.size());
        assertEquals("100", out.get(0).id);
        assertEquals("200", out.get(1).id);
    }

    @Test
    public void accentGeometryAndAdaptiveSpans() {
        assertEquals(0xff0a84ff, TsuyuTheme.ACCENT);
        assertEquals(0xff0a84ff, ThemeManager.COLOR_BLUE);
        assertEquals(14f, TsuyuTheme.radiusForMode(false, 14f), 0.01f);
        assertEquals(5.88f, TsuyuTheme.radiusForMode(true, 14f), 0.01f);
        assertEquals(2f, TsuyuTheme.radiusForMode(true, 2f), 0.01f);
        assertEquals(6f, TsuyuTheme.radiusForMode(true, 24f), 0.01f);
        assertEquals(1, TsuyuMotion.feedSpanForWidth(360));
        assertEquals(2, TsuyuMotion.feedSpanForWidth(640));
        assertEquals(3, TsuyuMotion.feedSpanForWidth(960));
        assertEquals(2, TsuyuMotion.gridSpanForWidth(360));
        assertTrue(TsuyuMotion.gridSpanForWidth(720) >= 3);
        assertTrue(TsuyuMotion.posterSpanForWidth(840, 100) >= 4);
    }

    @Test
    public void alertIdsAndCalendarNav() {
        assertEquals("yoru:42#7", TsuyuTheme.alertId("yoru:42", 7));
        assertEquals("abc#0", TsuyuTheme.alertId(" abc ", -3));
        assertEquals("#1", TsuyuTheme.alertId(null, 1));
        assertEquals(0, TsuyuTheme.unreadAlertsCount());
        assertEquals(0, TsuyuChrome.NAV_HOME);
        assertEquals(1, TsuyuChrome.NAV_CLIPS);
        assertEquals(2, TsuyuChrome.NAV_ARTS);
        assertEquals(3, TsuyuChrome.NAV_CALENDAR);
        assertEquals(4, TsuyuChrome.NAV_SUBS);
        assertEquals(5, TsuyuChrome.NAV_ME);
        assertTrue(TsuyuTheme.episodeAlerts(null).isEmpty());
    }

    @Test
    public void uniqueAnimeAndFranchiseKey() {
        Anime a = new Anime();
        a.source = "shiki"; a.id = "1"; a.malId = 52991; a.title = "Фрирен: 1 сезон";
        Anime b = new Anime();
        b.source = "anilibria"; b.id = "99"; b.malId = 52991; b.title = "Frieren";
        Anime c = new Anime();
        c.source = "shiki"; c.id = "2"; c.malId = 20; c.title = "Наруто";
        List<Anime> out = TsuyuTheme.uniqueAnime(Arrays.asList(a, b, c));
        assertEquals(2, out.size());
        assertEquals("1", out.get(0).id);
        assertEquals("2", out.get(1).id);
    }
}
