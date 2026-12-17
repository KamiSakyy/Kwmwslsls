package ru.kwmwslsls.tsuyu;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class PlayerConfigParserTest {
    @Test public void parsesSafeDirectStreamsAndOrdersByDeclaredQuality() {
        String unicodeAmpersand = "\\" + "u0026";
        String config = "{\"hlsSource\":["
                + "{\"quality\":\"720p\",\"src\":\"https://cdn.example/720/index.m3u8\"},"
                + "{\"quality\":\"1080p\",\"src\":\"https:\\/\\/cdn.example\\/master.m3u8?token=abc"
                + unicodeAmpersand + "lang=ru\"}],"
                + "\"fileList\":{\"480\":\"//cdn.example/480/movie.mp4\"},"
                + "\"segment\":\"https://cdn.example/seg-1.ts\","
                + "\"insecure\":\"http://cdn.example/master.m3u8\"}";

        List<PlayerConfigParser.Source> sources = PlayerConfigParser.parse(config, "alloha", 7);
        assertEquals(3, sources.size());
        assertEquals("1080p", sources.get(0).quality);
        assertEquals("https://cdn.example/master.m3u8?token=abc&lang=ru", sources.get(0).url);
        assertEquals("720p", sources.get(1).quality);
        assertEquals("480p", sources.get(2).quality);
        assertEquals(7, sources.get(0).id);
        assertTrue(sources.stream().allMatch(source -> StreamUrl.isDirect(source.url)));
    }

    @Test public void decodesEscapedSchemeAndSlashesWithSingleOrDoubleEscapes() {
        String slash = "\\";
        String doubleSlash = "\\\\";
        String singleEscaped = "https" + slash + "u003a" + slash + "u002f" + slash
                + "u002fcdn.example/single.mp4";
        String doubleEscaped = "https" + doubleSlash + "u003a" + doubleSlash + "u002f"
                + doubleSlash + "u002fcdn.example/double.mp4";

        List<PlayerConfigParser.Source> sources = PlayerConfigParser.parse(
                singleEscaped + " " + doubleEscaped, "alloha", 1);
        assertEquals(2, sources.size());
        assertEquals("https://cdn.example/single.mp4", sources.get(0).url);
        assertEquals("https://cdn.example/double.mp4", sources.get(1).url);
    }

    @Test public void keepsQualityWithinEachSiblingEntryAndAllowsTrailingQuality() {
        String config = "{\"sources\":["
                + "{\"quality\":\"1080p\",\"src\":\"https://cdn.example/first.m3u8\"},"
                + "{\"src\":\"https://cdn.example/second.mp4\"},"
                + "{\"src\":\"https://cdn.example/third.mpd\",\"quality\":\"720p\"}]}";
        List<PlayerConfigParser.Source> sources = PlayerConfigParser.parse(config, "alloha", 1);

        assertEquals(3, sources.size());
        assertEquals("1080p", sources.get(0).quality);
        assertEquals("https://cdn.example/first.m3u8", sources.get(0).url);
        assertEquals("720p", sources.get(1).quality);
        assertEquals("https://cdn.example/third.mpd", sources.get(1).url);
        assertEquals("", sources.get(2).quality);
        assertEquals("https://cdn.example/second.mp4", sources.get(2).url);
    }

    @Test public void ignoresNullOrNonPlayerText() {
        assertTrue(PlayerConfigParser.parse(null, "alloha", 1).isEmpty());
        assertTrue(PlayerConfigParser.parse("nothing to play here", "alloha", 1).isEmpty());
        assertTrue(PlayerConfigParser.parse("blob:https://cdn.example/id", "alloha", 1).isEmpty());
    }
}
