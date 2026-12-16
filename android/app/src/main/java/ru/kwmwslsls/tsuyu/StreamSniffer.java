package ru.kwmwslsls.tsuyu;

import java.net.URI;
import java.util.Locale;

/** Identifies explicitly addressable, HTTPS media resources without inspecting or bypassing DRM. */
public final class StreamSniffer {
    public enum Type { HLS, DASH, PROGRESSIVE }

    public static final class Stream {
        public final String url;
        public final Type type;

        private Stream(String url, Type type) {
            this.url = url;
            this.type = type;
        }

        public String label() {
            if (type == Type.HLS) return "HLS-поток";
            if (type == Type.DASH) return "DASH-поток";
            return "видеофайл";
        }

        public int priority() {
            return type == Type.PROGRESSIVE ? 1 : 2;
        }
    }

    private StreamSniffer() { }

    /**
     * Returns only a manifest or a complete media file. Transport segments (.ts/.m4s) and
     * encryption/license resources are deliberately excluded; shouldInterceptRequest still
     * returns null so WebView keeps loading the page normally.
     */
    public static Stream inspect(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return null;
        try {
            URI uri = URI.create(rawUrl.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null) return null;
            String path = uri.getPath();
            if (path == null) return null;
            String lower = path.toLowerCase(Locale.ROOT);
            Type type;
            if (lower.endsWith(".m3u8")) type = Type.HLS;
            else if (lower.endsWith(".mpd")) type = Type.DASH;
            else if (lower.endsWith(".mp4") || lower.endsWith(".m4v")
                    || lower.endsWith(".webm") || lower.endsWith(".mkv")) type = Type.PROGRESSIVE;
            else return null;
            return new Stream(uri.toString(), type);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
