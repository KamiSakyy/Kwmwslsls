package com.tsuyu.line;

import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import static org.junit.Assert.*;

public class QualityPlusTest {
    @Test
    public void streamLabelNeverLiesUpward() {
        assertEquals("Авто", QualityPlus.streamLabel(0));
        assertEquals("144p", QualityPlus.streamLabel(144));
        assertEquals("240p", QualityPlus.streamLabel(240));
        assertEquals("360p", QualityPlus.streamLabel(360));
        assertEquals("480p", QualityPlus.streamLabel(480));
        assertEquals("540p", QualityPlus.streamLabel(540));
        assertEquals("720p", QualityPlus.streamLabel(720));
        assertEquals("1080p", QualityPlus.streamLabel(1080));
        assertEquals("1440p", QualityPlus.streamLabel(1440));
        assertEquals("2160p (4K)", QualityPlus.streamLabel(2160));
    }

    @Test
    public void normalizeActualHandlesMinorPaddingOnly() {
        assertEquals(360, QualityPlus.normalizeActual(360));
        assertEquals(360, QualityPlus.normalizeActual(362));
        assertEquals(360, QualityPlus.normalizeActual(356));
        assertEquals(720, QualityPlus.normalizeActual(718));
        assertEquals(1080, QualityPlus.normalizeActual(1072));
        assertEquals(240, QualityPlus.normalizeActual(240));
        assertEquals(540, QualityPlus.normalizeActual(540));
    }

    @Test
    public void uniqueOptionsSeparates240And360WithoutDuplicates() {
        Map<Integer, String> streams = new LinkedHashMap<>();
        streams.put(240, "https://cdn.example/v240.mp4");
        streams.put(360, "https://cdn.example/v360.mp4");
        streams.put(720, "https://cdn.example/v720.mp4");
        ArrayList<QualityPlus.QualityOption> opts = QualityPlus.uniqueOptions(streams);
        assertEquals(3, opts.size());
        assertEquals("720p", opts.get(0).label);
        assertEquals("360p", opts.get(1).label);
        assertEquals("240p", opts.get(2).label);
    }

    @Test
    public void uniqueOptionsDeduplicatesNearIdenticalHeightsAndSameDirectUrl() {
        Map<Integer, String> streams = new LinkedHashMap<>();
        streams.put(360, "https://cdn.example/a.mp4");
        streams.put(362, "https://cdn.example/b.mp4");
        streams.put(720, "https://cdn.example/a.mp4");
        ArrayList<QualityPlus.QualityOption> opts = QualityPlus.uniqueOptions(streams);
        assertEquals(1, opts.size());
        assertEquals("360p", opts.get(0).label);
        assertEquals(360, opts.get(0).key);
    }

    @Test
    public void uniqueHeightsDeduplicatesAndSortsDescending() {
        ArrayList<Integer> h = QualityPlus.uniqueHeights(Arrays.asList(360, 362, 720, 240, 1080, 0, -1, 718));
        assertEquals(Arrays.asList(1080, 720, 360, 240), h);
    }

    @Test
    public void bestAtOrBelowAndClampPreserveSettingsContract() {
        assertEquals(360, QualityPlus.clamp(240));
        assertEquals(1080, QualityPlus.clamp(QualityPlus.BEST));
        assertEquals(5, QualityPlus.LABELS_WITH_BEST.length);
        assertEquals(5, QualityPlus.valuesWithBest().length);
        assertEquals(720, QualityPlus.bestAtOrBelow(Arrays.asList(360, 720, 1080), 720));
        assertEquals(1080, QualityPlus.bestAtOrBelow(Arrays.asList(360, 720, 1080), QualityPlus.BEST));
        assertEquals(360, QualityPlus.bestAtOrBelow(Arrays.asList(360, 720), 240));
    }
}
