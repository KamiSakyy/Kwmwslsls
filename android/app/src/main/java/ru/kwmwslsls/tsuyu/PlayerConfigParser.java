package ru.kwmwslsls.tsuyu;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses openly supplied player configuration text for direct, non-segment media URLs.
 * It does not decode obfuscated payloads, fetch player scripts, or bypass DRM/authentication.
 */
public final class PlayerConfigParser {
    private static final Pattern MEDIA_URL = Pattern.compile(
            "(?i)(?:https?:)?//[^\\s\\\"'<>\\\\]+?\\.(?:m3u8|mpd|mp4|m4v|webm|mkv)(?:[?#][^\\s\\\"'<>\\\\]*)?");
    private static final Pattern NAMED_QUALITY = Pattern.compile(
            "(?i)(?:quality|resolution|height|label|res)\\s*[\\\"']?\\s*[:=]\\s*[\\\"']?\\s*(2160|1440|1080|720|576|480|360|240)(?:p)?");
    private static final Pattern NUMERIC_QUALITY_KEY = Pattern.compile(
            "(?i)(?<![0-9])[\\\"']?(2160|1440|1080|720|576|480|360|240)(?:p)?[\\\"']?\\s*[:=]");

    private PlayerConfigParser() { }

    /**
     * Finds direct HTTPS HLS/DASH/MP4/WebM/MKV URLs in player config JSON or inline JS.
     * Results are deduplicated, sorted from highest to lowest declared quality, and bounded.
     */
    public static List<Source> parse(String raw, String provider, int firstId) {
        if (raw == null || raw.trim().isEmpty()) return new ArrayList<>();
        String text = decodePlayerEscapes(raw);
        Matcher matcher = MEDIA_URL.matcher(text);
        Map<String, Source> byUrl = new LinkedHashMap<>();
        while (matcher.find() && byUrl.size() < 32) {
            String candidate = trimUrl(matcher.group());
            String url = StreamUrl.normalize(candidate);
            if (url.isEmpty()) continue;
            url = StreamUrl.mediaUrl(url, "");
            StreamUrl.Kind kind = StreamUrl.kind(url);
            if (!StreamUrl.downloadable(kind)) continue;

            String quality = qualityNear(text, matcher.start(), matcher.end(), url);
            Source next = new Source(0, provider, url, quality, StreamUrl.mime(kind));
            Source previous = byUrl.get(url);
            if (previous == null || qualityRank(next.quality) > qualityRank(previous.quality)) {
                byUrl.put(url, next);
            }
        }

        List<Source> result = new ArrayList<>(byUrl.values());
        result.sort((a, b) -> {
            int quality = Integer.compare(qualityRank(b.quality), qualityRank(a.quality));
            if (quality != 0) return quality;
            return Integer.compare(StreamUrl.priority(b.url, StreamUrl.kind(b.url)),
                    StreamUrl.priority(a.url, StreamUrl.kind(a.url)));
        });
        List<Source> numbered = new ArrayList<>(result.size());
        int id = Math.max(1, firstId);
        for (Source source : result) {
            numbered.add(new Source(id++, source.provider, source.url, source.quality, source.mime));
        }
        return numbered;
    }

    public static String decodePlayerEscapes(String raw) {
        if (raw == null) return "";
        String value = raw.replace("\\\\/", "/")
                .replace("\\/", "/")
                .replace("&amp;", "&")
                .replace("&#38;", "&")
                .replace("&#x26;", "&")
                .replace("&quot;", "\"")
                .replace("\\\\\"", "\"")
                .replace("\\\"", "\"")
                .replace("&#34;", "\"");
        value = replaceEscape(value, "u003a", ":");
        value = replaceEscape(value, "u002f", "/");
        value = replaceEscape(value, "u0026", "&");
        value = replaceEscape(value, "u003d", "=");
        value = replaceEscape(value, "u003f", "?");
        value = replaceEscape(value, "x3a", ":");
        value = replaceEscape(value, "x2f", "/");
        value = replaceEscape(value, "x26", "&");
        return value;
    }

    public static int qualityRank(String value) {
        if (value == null) return 0;
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.contains("4k") || lower.contains("2160") || lower.contains("uhd")) return 2160;
        if (lower.contains("1440") || lower.contains("2k")) return 1440;
        if (lower.contains("1080") || lower.contains("full hd") || lower.contains("fhd")) return 1080;
        if (lower.contains("720") || lower.matches(".*\\bhd\\b.*")) return 720;
        if (lower.contains("576")) return 576;
        if (lower.contains("480") || lower.matches(".*\\bsd\\b.*")) return 480;
        if (lower.contains("360")) return 360;
        if (lower.contains("240")) return 240;
        return 0;
    }

    private static String qualityNear(String text, int start, int end, String url) {
        int nearestContainer = Math.max(text.lastIndexOf('{', start), text.lastIndexOf('[', start));
        int nearestStatement = text.lastIndexOf(';', start);
        int contextStart = Math.max(0, start - 180);
        contextStart = Math.max(contextStart, Math.max(nearestContainer, nearestStatement) + 1);
        String before = text.substring(contextStart, start);

        int afterLimit = Math.min(text.length(), end + 70);
        int containerEnd = nextBoundary(text, '}', end, afterLimit);
        containerEnd = nextBoundary(text, ']', end, containerEnd);
        containerEnd = nextBoundary(text, ';', end, containerEnd);
        String after = text.substring(end, containerEnd);
        Matcher namedBefore = NAMED_QUALITY.matcher(before);
        String found = "";
        while (namedBefore.find()) found = namedBefore.group(1) + "p";
        if (!found.isEmpty()) return found;

        Matcher numericKeyBefore = NUMERIC_QUALITY_KEY.matcher(before);
        while (numericKeyBefore.find()) found = numericKeyBefore.group(1) + "p";
        if (!found.isEmpty()) return found;

        Matcher namedAfter = NAMED_QUALITY.matcher(after);
        if (namedAfter.find()) return namedAfter.group(1) + "p";
        int rank = qualityRank(url);
        return rank == 0 ? "" : rank + "p";
    }

    private static int nextBoundary(String text, char boundary, int start, int currentLimit) {
        int index = text.indexOf(boundary, start);
        return index < 0 || index >= currentLimit ? currentLimit : index;
    }

    private static String trimUrl(String raw) {
        if (raw == null) return "";
        String value = raw.trim();
        while (!value.isEmpty() && ",;)}]".indexOf(value.charAt(value.length() - 1)) >= 0) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private static String replaceEscape(String value, String escape, String replacement) {
        // Build the backslash sequence at runtime so Java's Unicode preprocessor cannot consume it.
        String upper = escape.toUpperCase(Locale.ROOT);
        return value.replace("\\\\" + escape, replacement)
                .replace("\\\\" + upper, replacement)
                .replace("\\" + escape, replacement)
                .replace("\\" + upper, replacement);
    }

    public static final class Source {
        public final int id;
        public final String provider;
        public final String url;
        public final String quality;
        public final String mime;

        Source(int id, String provider, String url, String quality, String mime) {
            this.id = id;
            this.provider = provider == null ? "" : provider.trim();
            this.url = url == null ? "" : url;
            this.quality = quality == null ? "" : quality.trim();
            this.mime = mime == null ? "" : mime;
        }
    }
}
