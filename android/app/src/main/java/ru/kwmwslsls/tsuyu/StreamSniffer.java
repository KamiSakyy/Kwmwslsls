package ru.kwmwslsls.tsuyu;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Keeps only real downloadable URLs; blob and isolated segments are diagnostic only. */
public final class StreamSniffer {
    public static final class Candidate {
        public final String url;
        public final StreamUrl.Kind kind;
        public final String referer;
        public final String origin;
        public final String userAgent;
        public final String mime;

        Candidate(String url, StreamUrl.Kind kind, String referer, String origin, String userAgent, String mime) {
            this.url = url;
            this.kind = kind;
            this.referer = referer;
            this.origin = origin;
            this.userAgent = userAgent;
            this.mime = mime == null || mime.trim().isEmpty() ? StreamUrl.mime(kind) : mime;
        }

        public Map<String, String> headers() {
            Map<String, String> headers = new LinkedHashMap<>();
            if (!referer.isEmpty()) headers.put("Referer", referer);
            if (!origin.isEmpty()) headers.put("Origin", origin);
            if (!userAgent.isEmpty()) headers.put("User-Agent", userAgent);
            return headers;
        }
    }

    private Candidate best;
    private String lastSegment = "";
    private boolean blob;
    private boolean drm;

    public synchronized boolean observe(String raw, String mime, Map<String, String> headers, String fallbackReferer) {
        String normalized = StreamUrl.normalize(raw);
        if (normalized.isEmpty()) return false;
        StreamUrl.Kind kind = StreamUrl.kind(normalized, mime);
        if (kind == StreamUrl.Kind.SEGMENT) {
            lastSegment = normalized;
            return false;
        }
        if (!StreamUrl.downloadable(kind)) return false;
        String url = StreamUrl.mediaUrl(normalized, mime);
        int fragment = url.indexOf('#');
        if (fragment >= 0) url = url.substring(0, fragment);
        String referer = StreamUrl.referer(first(header(headers, "Referer"), fallbackReferer));
        String origin = StreamUrl.origin(first(header(headers, "Origin"), referer));
        String userAgent = header(headers, "User-Agent");
        Candidate candidate = new Candidate(url, kind, referer, origin, userAgent, mime);
        if (best != null && best.url.equals(url)) {
            if (best.referer.isEmpty() && !referer.isEmpty()) best = candidate;
            return false;
        }
        if (best != null && StreamUrl.priority(best.url, best.kind) >= StreamUrl.priority(url, kind)) return false;
        best = candidate;
        return true;
    }

    public synchronized void unsupported(String type) {
        if (type == null) return;
        String value = type.toLowerCase(Locale.ROOT);
        if (value.contains("drm") || value.contains("encrypted") || value.contains("key")) drm = true;
        if (value.contains("blob") || value.contains("mse")) blob = true;
    }

    public synchronized Candidate best() { return best; }
    public synchronized String lastSegment() { return lastSegment; }
    public synchronized boolean hasBlob() { return blob; }
    public synchronized boolean hasDrm() { return drm; }

    public synchronized void reset() {
        best = null;
        lastSegment = "";
        blob = false;
        drm = false;
    }

    public static String header(Map<String, String> headers, String name) {
        if (headers == null || name == null) return "";
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name) && entry.getValue() != null) return entry.getValue();
        }
        return "";
    }

    private static String first(String... values) {
        for (String value : values) if (value != null && !value.trim().isEmpty()) return value.trim();
        return "";
    }
}
