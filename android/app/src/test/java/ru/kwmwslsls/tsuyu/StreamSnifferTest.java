package ru.kwmwslsls.tsuyu;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertNotNull;

public final class StreamSnifferTest {
    @Test
    public void detectsHlsManifestWithSignedQuery() {
        StreamSniffer.Stream stream = StreamSniffer.inspect("https://media.example/master.M3U8?token=abc123");
        assertNotNull(stream);
        assertEquals(StreamSniffer.Type.HLS, stream.type);
        assertEquals("https://media.example/master.M3U8?token=abc123", stream.url);
    }

    @Test
    public void detectsDashAndProgressiveResources() {
        assertEquals(StreamSniffer.Type.DASH,
                StreamSniffer.inspect("https://media.example/manifest.mpd?expires=99").type);
        assertEquals(StreamSniffer.Type.PROGRESSIVE,
                StreamSniffer.inspect("https://media.example/movie.mp4").type);
    }

    @Test
    public void rejectsInsecureUrlsAndIndividualSegments() {
        assertNull(StreamSniffer.inspect("http://media.example/master.m3u8"));
        assertNull(StreamSniffer.inspect("javascript:alert(1)"));
        assertNull(StreamSniffer.inspect("https://media.example/segment.ts"));
        assertNull(StreamSniffer.inspect("https://media.example/segment.m4s"));
        assertNull(StreamSniffer.inspect("https://user:password@media.example/movie.mp4"));
    }
}
