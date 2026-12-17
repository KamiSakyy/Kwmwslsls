package com.tsuyu.line;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

final class QualityPlus {
    static final int BEST = 9999;
    static final int[] VALUES = {360, 480, 720, 1080};
    static final String[] LABELS = {"360p", "480p", "720p", "1080p"};
    static final String[] LABELS_WITH_BEST = {"360p", "480p", "720p", "1080p", "Лучшее доступное"};
    private static final int[] KNOWN_HEIGHTS = {144, 240, 360, 480, 540, 720, 900, 1080, 1440, 2160, 4320};

    private QualityPlus() {}

    static final class QualityOption {
        final int key;
        final int height;
        final String label;
        final String url;

        QualityOption(int key, int height, String label, String url) {
            this.key = key;
            this.height = height;
            this.label = label;
            this.url = url;
        }
    }

    static int[] values() {
        return VALUES.clone();
    }

    static int[] valuesWithBest() {
        int[] out = new int[VALUES.length + 1];
        System.arraycopy(VALUES, 0, out, 0, VALUES.length);
        out[VALUES.length] = BEST;
        return out;
    }

    static int clamp(int value) {
        if (value >= BEST) return 1080;
        if (value <= 360) return 360;
        if (value <= 480) return 480;
        if (value <= 720) return 720;
        return 1080;
    }

    static int index(int value) {
        if (value >= BEST) return VALUES.length - 1;
        int q = clamp(value);
        for (int i = 0; i < VALUES.length; i++) {
            if (VALUES[i] == q) return i;
        }
        return VALUES.length - 1;
    }

    static String name(int value) {
        if (value >= BEST) return "1080p";
        int q = clamp(value);
        if (q <= 360) return "360p";
        if (q <= 480) return "480p";
        if (q <= 720) return "720p";
        return "1080p";
    }

    static int normalizeActual(int value) {
        if (value <= 0) return 0;
        for (int std : KNOWN_HEIGHTS) {
            int tol = std >= 1080 ? 16 : (std >= 720 ? 12 : 8);
            if (Math.abs(value - std) <= tol) return std;
        }
        return value;
    }

    static String streamLabel(int value) {
        int h = normalizeActual(value);
        if (h <= 0) return "Авто";
        if (h >= 2160) return h + "p (4K)";
        return h + "p";
    }

    static boolean isAdaptiveUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.contains(".m3u8") || lower.contains(".mpd") || lower.contains("hls");
    }

    static ArrayList<QualityOption> uniqueOptions(Map<Integer, String> streams) {
        ArrayList<QualityOption> out = new ArrayList<>();
        if (streams == null || streams.isEmpty()) return out;
        ArrayList<Map.Entry<Integer, String>> entries = new ArrayList<>();
        for (Map.Entry<Integer, String> e : streams.entrySet()) {
            if (e == null || e.getKey() == null) continue;
            String u = e.getValue() == null ? "" : e.getValue().trim();
            if (u.isEmpty()) continue;
            entries.add(e);
        }
        entries.sort((a, b) -> Integer.compare(a.getKey(), b.getKey()));
        LinkedHashMap<String, QualityOption> byDirectUrl = new LinkedHashMap<>();
        LinkedHashMap<String, QualityOption> byLabel = new LinkedHashMap<>();
        for (Map.Entry<Integer, String> e : entries) {
            int raw = e.getKey();
            String url = e.getValue().trim();
            int norm = normalizeActual(raw);
            String label = streamLabel(raw);
            if (!isAdaptiveUrl(url)) {
                QualityOption dupUrl = byDirectUrl.get(url);
                if (dupUrl != null) continue;
                QualityOption opt = new QualityOption(raw, norm, label, url);
                byDirectUrl.put(url, opt);
                byLabel.putIfAbsent(label, opt);
            } else {
                QualityOption existing = byLabel.get(label);
                if (existing == null || Math.abs(raw - norm) < Math.abs(existing.key - existing.height)) {
                    byLabel.put(label, new QualityOption(raw, norm, label, url));
                }
            }
        }
        out.addAll(byLabel.values());
        out.sort((a, b) -> {
            if (a.height <= 0 && b.height > 0) return -1;
            if (b.height <= 0 && a.height > 0) return 1;
            int cmp = Integer.compare(b.height, a.height);
            return cmp != 0 ? cmp : Integer.compare(b.key, a.key);
        });
        return out;
    }

    static ArrayList<Integer> uniqueHeights(Collection<Integer> rawHeights) {
        ArrayList<Integer> out = new ArrayList<>();
        if (rawHeights == null || rawHeights.isEmpty()) return out;
        LinkedHashMap<Integer, Boolean> seen = new LinkedHashMap<>();
        for (Integer h : rawHeights) {
            if (h == null || h <= 0) continue;
            int norm = normalizeActual(h);
            if (norm > 0 && !seen.containsKey(norm)) {
                seen.put(norm, Boolean.TRUE);
                out.add(norm);
            }
        }
        Collections.sort(out, Collections.reverseOrder());
        return out;
    }

    static int bestAtOrBelow(Collection<Integer> available, int preferred) {
        if (available == null || available.isEmpty()) return preferred > 0 ? preferred : 720;
        ArrayList<Integer> list = new ArrayList<>();
        for (Integer q : available) {
            if (q != null) list.add(q);
        }
        if (list.isEmpty()) return preferred > 0 ? preferred : 720;
        Collections.sort(list);
        int target = (preferred <= 0 || preferred >= BEST) ? Integer.MAX_VALUE : preferred;
        int best = Integer.MIN_VALUE;
        for (int q : list) {
            int norm = normalizeActual(q);
            if (norm > 0 && norm <= target) best = q;
        }
        if (best != Integer.MIN_VALUE) return best;
        for (int q : list) {
            if (q > 0) return q;
        }
        return list.get(list.size() - 1);
    }
}
