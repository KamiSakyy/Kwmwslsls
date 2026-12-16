package ru.kwmwslsls.tsuyu;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class StreamUrlTest {
    @Test public void normalizesHttpsAndRejectsUnsafeSchemes() {
        assertEquals("https://cdn.example/v.mp4", StreamUrl.normalize(" //cdn.example/v.mp4 "));
        assertEquals("https://cdn.example/v.mp4", StreamUrl.normalize("https:\\/\\/cdn.example/v.mp4"));
        assertEquals("", StreamUrl.normalize("http://cdn.example/v.mp4"));
        assertEquals("", StreamUrl.normalize("blob:https://cdn.example/id"));
        assertEquals("", StreamUrl.normalize("data:video/mp4;base64,AAAA"));
        assertEquals("", StreamUrl.normalize("https://user:pass@cdn.example/v.mp4"));
        assertEquals("", StreamUrl.normalize("not a URL"));
    }

    @Test public void recognizesOnlyAppOwnedLocalFiles() {
        String local = "file:///sdcard/Android/data/ru.kwmwslsls.tsuyu.v2/files/test.mp4";
        assertTrue(StreamUrl.isLocalFile(local));
        assertEquals(StreamUrl.Kind.MP4, StreamUrl.kind(local));
        assertEquals(local, StreamUrl.mediaUrl(local, "video/mp4"));
        assertTrue(StreamUrl.isLocalFile("file:///data/user/0/ru.kwmwslsls.tsuyu.v2/files/test.mp4"));
        assertFalse(StreamUrl.isLocalFile("file:///sdcard/Download/test.mp4"));
        assertFalse(StreamUrl.isLocalFile("file:///sdcard/Android/data/ru.kwmwslsls.tsuyu.v2/files/../private.mp4"));
        assertFalse(StreamUrl.isLocalFile("file:///sdcard/Android/data/ru.kwmwslsls.tsuyu.v2/files/%2e%2e/private.mp4"));
        assertFalse(StreamUrl.isLocalFile("file://remote/sdcard/Android/data/ru.kwmwslsls.tsuyu.v2/files/test.mp4"));
        assertEquals("", StreamUrl.normalize(local));
    }

    @Test public void classifiesMediaManifestsAndSegments() {
        assertEquals(StreamUrl.Kind.HLS, StreamUrl.kind("https://cdn.example/master.m3u8?token=1"));
        assertEquals(StreamUrl.Kind.DASH, StreamUrl.kind("https://cdn.example/manifest.mpd"));
        assertEquals(StreamUrl.Kind.MP4, StreamUrl.kind("https://cdn.example/movie.mp4?token=1"));
        assertEquals(StreamUrl.Kind.WEBM, StreamUrl.kind("https://cdn.example/movie.webm"));
        assertEquals(StreamUrl.Kind.MKV, StreamUrl.kind("https://cdn.example/movie.mkv"));
        assertEquals(StreamUrl.Kind.SEGMENT, StreamUrl.kind("https://cdn.example/segment-1.ts"));
        assertEquals(StreamUrl.Kind.SEGMENT, StreamUrl.kind("https://cdn.example/init.mp4"));
        assertEquals(StreamUrl.Kind.SEGMENT, StreamUrl.kind("https://cdn.example/chunk-1.m4s"));
        assertEquals(StreamUrl.Kind.NONE, StreamUrl.kind("https://cdn.example/embed/123"));
        assertEquals(StreamUrl.Kind.NONE, StreamUrl.kind("https://cdn.example/embed", "text/html"));
        assertFalse(StreamUrl.isDirect("https://cdn.example/segment-1.ts"));
    }

    @Test public void recognizesMimeAndNestedQuerySources() {
        assertEquals(StreamUrl.Kind.HLS, StreamUrl.kind("https://cdn.example/play", "application/vnd.apple.mpegurl"));
        assertEquals(StreamUrl.Kind.DASH, StreamUrl.kind("https://cdn.example/play", "application/dash+xml"));
        assertEquals(StreamUrl.Kind.MP4, StreamUrl.kind("https://cdn.example/play?format=mp4"));
        String nested = "https://site.example/player?file=https%3A%2F%2Fcdn.example%2Fmaster.m3u8%3Ftoken%3D1";
        assertEquals(StreamUrl.Kind.HLS, StreamUrl.kind(nested));
        assertEquals("https://cdn.example/master.m3u8?token=1", StreamUrl.mediaUrl(nested, ""));
        assertEquals("https://cdn.example/video", StreamUrl.mediaUrl("https://site.example/player?file=https%3A%2F%2Fcdn.example%2Fvideo", "video/mp4"));
    }

    @Test public void prioritizesMasterManifests() {
        assertTrue(StreamUrl.priority("https://cdn.example/master.m3u8", StreamUrl.Kind.HLS)
                > StreamUrl.priority("https://cdn.example/index.m3u8", StreamUrl.Kind.HLS));
        assertTrue(StreamUrl.priority("https://cdn.example/index.m3u8", StreamUrl.Kind.HLS)
                > StreamUrl.priority("https://cdn.example/movie.mp4", StreamUrl.Kind.MP4));
    }

    @Test public void onlyGuessesManifestsOnTheSegmentOrigin() {
        List<String> candidates = StreamUrl.manifestCandidates("https://cdn.example/v/720/seg-1.ts?token=1");
        assertEquals(6, candidates.size());
        assertEquals("https://cdn.example/v/720/index.m3u8?token=1", candidates.get(0));
        assertEquals("https://cdn.example/v/master.m3u8?token=1", candidates.get(4));
        assertTrue(candidates.stream().allMatch(url -> StreamUrl.host(url).equals("cdn.example")));
        assertTrue(StreamUrl.manifestCandidates("http://cdn.example/seg.ts").isEmpty());
    }
}
