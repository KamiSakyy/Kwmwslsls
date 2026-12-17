package ru.kwmwslsls.tsuyu;

import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class StreamSnifferTest {
    @Test public void ignoresHtmlBlobAndIsolatedSegments() {
        StreamSniffer sniffer = new StreamSniffer();
        assertFalse(sniffer.observe("https://player.example/embed", "text/html", null, "https://player.example"));
        assertFalse(sniffer.observe("blob:https://player.example/id", "", null, "https://player.example"));
        assertFalse(sniffer.observe("https://cdn.example/seg-1.ts", "", null, "https://player.example"));
        assertEquals("https://cdn.example/seg-1.ts", sniffer.lastSegment());
        assertNull(sniffer.best());
    }

    @Test public void upgradesMp4ToMasterManifestAndKeepsHeaders() {
        StreamSniffer sniffer = new StreamSniffer();
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("referer", "https://player.example/frame");
        headers.put("Origin", "https://player.example");
        headers.put("User-Agent", "Test WebView");
        assertTrue(sniffer.observe("https://cdn.example/movie.mp4", "", headers, ""));
        assertTrue(sniffer.observe("https://cdn.example/index.m3u8", "", headers, ""));
        assertTrue(sniffer.observe("https://cdn.example/master.m3u8", "", headers, ""));
        assertFalse(sniffer.observe("https://cdn.example/other.m3u8", "", headers, ""));
        assertEquals("https://cdn.example/master.m3u8", sniffer.best().url);
        assertEquals("https://player.example/frame", sniffer.best().referer);
        assertEquals("https://player.example", sniffer.best().origin);
        assertEquals("Test WebView", sniffer.best().userAgent);
        assertEquals("application/vnd.apple.mpegurl", sniffer.best().mime);
    }

    @Test public void prefersHighestQualityVariantButKeepsMasterPlaylistFirst() {
        StreamSniffer sniffer = new StreamSniffer();
        assertTrue(sniffer.observe("https://cdn.example/720/index.m3u8", "", null, "", "720p"));
        assertTrue(sniffer.observe("https://cdn.example/1080/index.m3u8", "", null, "", "1080p"));
        assertEquals("https://cdn.example/1080/index.m3u8", sniffer.best().url);
        assertEquals("1080p", sniffer.best().quality);
        assertTrue(sniffer.observe("https://cdn.example/master.m3u8", "", null, ""));
        assertEquals("https://cdn.example/master.m3u8", sniffer.best().url);
    }

    @Test public void duplicateCandidateCanUpgradeMissingRequestHeaders() {
        StreamSniffer sniffer = new StreamSniffer();
        String url = "https://cdn.example/master.m3u8";
        assertTrue(sniffer.observe(url, "", null, ""));
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Referer", "https://player.example/embed");
        headers.put("Origin", "https://player.example");
        headers.put("User-Agent", "Test WebView");

        assertTrue(sniffer.observe(url, "", headers, ""));
        assertEquals("https://player.example/embed", sniffer.best().referer);
        assertEquals("https://player.example", sniffer.best().origin);
        assertEquals("Test WebView", sniffer.best().userAgent);
    }

    @Test public void resetsDiagnosticsAndCandidateBetweenSources() {
        StreamSniffer sniffer = new StreamSniffer();
        sniffer.unsupported("blob");
        sniffer.unsupported("DRM");
        assertTrue(sniffer.hasBlob());
        assertTrue(sniffer.hasDrm());
        sniffer.observe("https://cdn.example/movie.mp4", "", null, "https://player.example/frame#part");
        assertEquals("https://player.example/frame", sniffer.best().referer);
        assertEquals("https://player.example", sniffer.best().origin);
        sniffer.reset();
        assertNull(sniffer.best());
        assertFalse(sniffer.hasDrm());
        assertFalse(sniffer.hasBlob());
        assertEquals("", sniffer.lastSegment());
    }
}
