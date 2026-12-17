package ru.kwmwslsls.tsuyu;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class DirectApiTest {
    @Test public void buildEmbedUrlUsesShortParamsForVeoveoAndStandardForOthers() {
        assertEquals(
                "https://kurolesya.link/embed/123?s=2&e=5",
                DirectApis.buildEmbedUrl("https://kurolesya.link/embed/123", "veoveo", true, 2, 5));
        assertEquals(
                "https://kurolesya.link/embed/123?foo=1&s=3&e=7",
                DirectApis.buildEmbedUrl("https://kurolesya.link/embed/123?foo=1&season=1&episode=1", "veoveo", true, 3, 7));
        assertEquals(
                "https://api.datavex.ws/embed/movie/394?season=1&episode=4",
                DirectApis.buildEmbedUrl("https://api.datavex.ws/embed/movie/394", "collaps", true, 1, 4));
        assertEquals(
                "https://kodikplayer.com/serial/1/abc/720p?season=2&episode=8",
                DirectApis.buildEmbedUrl("//kodikplayer.com/serial/1/abc/720p?season=1&episode=1", "kodik", true, 2, 8));
        assertEquals(
                "https://api.atomics.ws/embed/movie/99",
                DirectApis.buildEmbedUrl("https://api.atomics.ws/embed/movie/99", "collaps-atomics", false, 1, 1));
        assertEquals(
                "https://cdn.example/master.m3u8?token=a&expires=42",
                DirectApis.buildEmbedUrl("https://cdn.example/master.m3u8?token=a&expires=42", "alloha", true, 2, 5));
    }

    @Test public void allowsKnownIframeHostsAndRejectsUnsafeUrls() {
        assertTrue(DirectApis.isAllowedIframeUrl("https://api.datavex.ws/embed/movie/1"));
        assertTrue(DirectApis.isAllowedIframeUrl("https://api.kinogram.best/embed/kp/453191"));
        assertTrue(DirectApis.isAllowedIframeUrl("https://api.atomics.ws/embed/movie/1"));
        assertTrue(DirectApis.isAllowedIframeUrl("https://kurolesya.link/embed/1"));
        assertTrue(DirectApis.isAllowedIframeUrl("https://sansa.newplayjj.com/embed/1"));
        assertTrue(DirectApis.isAllowedIframeUrl("//kodikplayer.com/serial/1/a/720p"));
        assertFalse(DirectApis.isAllowedIframeUrl("http://api.datavex.ws/embed/movie/1"));
        assertFalse(DirectApis.isAllowedIframeUrl("https://evil.example/embed/1"));
        assertFalse(DirectApis.isAllowedIframeUrl("javascript:alert(1)"));
        assertFalse(DirectApis.isAllowedIframeUrl(""));
    }

    @Test public void optimizesYandexImagesAndStripsHtml() {
        assertEquals(
                "https://avatars.mds.yandex.net/get-ott/1/2/orig",
                DirectApis.optimizeYandexImage("https://avatars.mds.yandex.net/get-ott/1/2/orig", false));
        assertEquals(
                "https://svc.cdn.yandex.net/get-ott/abc/def/600x900",
                DirectApis.optimizeYandexImage("https://svc.cdn.yandex.net/get-ott/abc/def/orig", false));
        assertEquals(
                "https://svc.cdn.yandex.net/get-ott/abc/def/1920x1080",
                DirectApis.optimizeYandexImage("https://svc.cdn.yandex.net/get-ott/abc/def/orig", true));
        assertEquals(
                "https://svc.cdn.yandex.net/get-ott/abc/def/orig",
                DirectApis.yandexOriginalFallback("https://svc.cdn.yandex.net/get-ott/abc/def/600x900"));
        assertEquals("Hello world", DirectApis.stripHtml("<p>Hello <b>world</b></p>"));
    }

    @Test public void ordersBalancersByRegionGenreAndUserPreference() {
        List<String> cisSeries = DirectApis.balancerOrder("auto", "series", true);
        assertEquals("collaps", cisSeries.get(0));
        assertEquals("veoveo", cisSeries.get(1));

        List<String> globalSeries = DirectApis.balancerOrder("auto", "series", false);
        assertEquals("veoveo", globalSeries.get(0));
        assertEquals("kodik", globalSeries.get(1));

        List<String> dorama = DirectApis.balancerOrder("auto", "dorama", true);
        assertEquals("kodik", dorama.get(0));

        List<String> forced = DirectApis.balancerOrder("alloha", "dorama", true);
        assertEquals("alloha", forced.get(0));
        assertEquals("kodik", forced.get(1));
    }

    @Test public void detectsCisTimezonesAndSourceIds() {
        assertTrue(DirectApis.isCisTimezone("Europe/Moscow", "en-US"));
        assertTrue(DirectApis.isCisTimezone("Asia/Almaty", "kk-KZ"));
        assertFalse(DirectApis.isCisTimezone("Europe/Amsterdam", "en-US"));
        assertFalse(DirectApis.isCisTimezone("Europe/Amsterdam", "ru-RU"));
        assertEquals("veoveo", DirectApis.sourceIdFromUrl("https://kurolesya.link/v/1", ""));
        assertEquals("collaps-mirror", DirectApis.sourceIdFromUrl("https://api.kinogram.best/embed/kp/1", ""));
        assertEquals("collaps-atomics", DirectApis.sourceIdFromUrl("https://api.atomics.ws/embed/movie/1", ""));
        assertEquals("kodik", DirectApis.sourceIdFromUrl("https://kodikplayer.com/video/1", ""));
    }
}
