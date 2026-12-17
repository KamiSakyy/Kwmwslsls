package com.tsuyu.line;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlaybackEngineTest {
    @Test
    public void episodeBuffersScaleByNetwork() {
        int[] wifi = PlaybackEngine.bufferParams(PlaybackEngine.Profile.EPISODE, false, false);
        int[] mobile = PlaybackEngine.bufferParams(PlaybackEngine.Profile.EPISODE, true, false);
        int[] saver = PlaybackEngine.bufferParams(PlaybackEngine.Profile.EPISODE, true, true);
        assertEquals(5, wifi.length);
        assertTrue(wifi[0] <= wifi[1]);
        assertTrue(wifi[1] > mobile[1]);
        assertTrue(mobile[1] > saver[1]);
        assertTrue(wifi[2] <= wifi[3]);
    }

    @Test
    public void feedStartsFasterThanEpisode() {
        int[] feed = PlaybackEngine.bufferParams(PlaybackEngine.Profile.FEED, false, false);
        int[] ep = PlaybackEngine.bufferParams(PlaybackEngine.Profile.EPISODE, false, false);
        assertTrue(feed[2] < ep[2]);
        assertTrue(feed[1] < ep[1]);
        assertTrue(feed[4] < ep[4]);
    }

    @Test
    public void roomProfileValidBounds() {
        for (boolean mobile : new boolean[]{false, true}) {
            for (boolean saver : new boolean[]{false, true}) {
                int[] p = PlaybackEngine.bufferParams(PlaybackEngine.Profile.ROOM, mobile, saver);
                assertTrue(p[0] > 0);
                assertTrue(p[1] >= p[0]);
                assertTrue(p[2] > 0 && p[2] <= p[0]);
                assertTrue(p[3] >= p[2] && p[3] <= p[0]);
            }
        }
    }

    @Test
    public void offlineProfileStartsFastestAndIgnoresNetworkFlags() {
        int[] a = PlaybackEngine.bufferParams(PlaybackEngine.Profile.OFFLINE, false, false);
        int[] b = PlaybackEngine.bufferParams(PlaybackEngine.Profile.OFFLINE, true, true);
        assertArrayEquals(a, b);
        assertTrue(a[2] <= 250);
        assertTrue(a[0] <= a[1]);
    }

    @Test
    public void autoQualityAndSaverDoNotForceHighestBitrate() {
        assertFalse(PlaybackEngine.shouldForceHighestBitrate(0, false));
        assertFalse(PlaybackEngine.shouldForceHighestBitrate(-1, false));
        assertFalse(PlaybackEngine.shouldForceHighestBitrate(1080, true));
        assertTrue(PlaybackEngine.shouldForceHighestBitrate(1080, false));
        assertTrue(PlaybackEngine.shouldForceHighestBitrate(720, false));
    }

    @Test
    public void aspectWidthCalculation() {
        assertEquals(Integer.MAX_VALUE, PlaybackEngine.maxWidthForHeight(0));
        assertEquals(Integer.MAX_VALUE, PlaybackEngine.maxWidthForHeight(Integer.MAX_VALUE));
        assertEquals(1280, PlaybackEngine.maxWidthForHeight(720));
        assertEquals(1920, PlaybackEngine.maxWidthForHeight(1080));
        assertEquals(3840, PlaybackEngine.maxWidthForHeight(2160));
    }
}
