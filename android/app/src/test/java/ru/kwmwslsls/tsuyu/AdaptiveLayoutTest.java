package ru.kwmwslsls.tsuyu;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class AdaptiveLayoutTest {
    @Test public void columnsAdaptToAvailableWidth() {
        assertEquals(2, AdaptiveLayout.columns(320, 156, 2, 6));
        assertEquals(3, AdaptiveLayout.columns(520, 160, 2, 6));
        assertEquals(5, AdaptiveLayout.columns(900, 172, 2, 6));
        assertEquals(6, AdaptiveLayout.columns(1600, 172, 2, 6));
        assertEquals(1, AdaptiveLayout.columns(280, 320, 1, 3));
    }

    @Test public void centersContentOnlyOnLargeScreens() {
        assertEquals(16, AdaptiveLayout.contentPadding(360, 1200, 16));
        assertEquals(16, AdaptiveLayout.contentPadding(1200, 1200, 16));
        assertEquals(200, AdaptiveLayout.contentPadding(1600, 1200, 16));
    }

    @Test public void splitsOnlyWideLandscapePlayer() {
        assertFalse(AdaptiveLayout.splitPlayer(360, 760));
        assertFalse(AdaptiveLayout.splitPlayer(590, 360));
        assertFalse(AdaptiveLayout.splitPlayer(840, 1100));
        assertTrue(AdaptiveLayout.splitPlayer(740, 360));
        assertTrue(AdaptiveLayout.splitPlayer(1200, 800));
    }

    @Test public void limitsPortraitVideoButNotLandscape() {
        assertEquals(563, AdaptiveLayout.videoHeight(1000, 1000, 16f / 9f, true));
        assertEquals(680, AdaptiveLayout.videoHeight(1600, 1000, 16f / 9f, true));
        assertEquals(900, AdaptiveLayout.videoHeight(1600, 1000, 16f / 9f, false));
        assertEquals(0, AdaptiveLayout.videoHeight(0, 1000, 16f / 9f, false));
    }
}
