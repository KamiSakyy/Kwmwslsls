package ru.kwmwslsls.tsuyu;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** URL classification shared by the player, WebView bridge and offline downloads. */
public final class StreamUrl {
    public enum Kind { NONE, HLS, DASH, MP4, WEBM, MKV, SEGMENT }

    private StreamUrl() { }

    public static String normalize(String raw) {
        if (raw == null) return "";
        String value = raw.trim().replace("\\/", "/");
        if (value.startsWith("//")) value = "https:" + value;
        try {
            URI uri = new URI(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getHost().isEmpty()
                    || uri.getUserInfo() != null) return "";
            return value;
        } catch (Exception ignored) { return ""; }
    }

    /** Only app-owned local media may be opened by the offline player, never by WebView. */
    public static boolean isLocalFile(String raw) {
        if (raw == null) return false;
        try {
            URI uri = new URI(raw.trim());
            if (!"file".equalsIgnoreCase(uri.getScheme()) || uri.getHost() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) return false;
            String path = uri.getPath();
            if (path == null || !path.startsWith("/")) return false;
            for (String part : path.split("/")) if (part.equals("..") || part.equals(".")) return false;
            return path.startsWith("/sdcard/Android/data/ru.kwmwslsls.tsuyu.v2/files/")
                    || path.startsWith("/storage/emulated/0/Android/data/ru.kwmwslsls.tsuyu.v2/files/")
                    || path.startsWith("/data/user/0/ru.kwmwslsls.tsuyu.v2/files/")
                    || path.startsWith("/data/data/ru.kwmwslsls.tsuyu.v2/files/");
        } catch (Exception ignored) { return false; }
    }

    public static Kind kind(String raw) { return kind(raw, ""); }

    public static Kind kind(String raw, String mime) {
        String url = isLocalFile(raw) ? raw.trim() : normalize(raw);
        if (url.isEmpty()) return Kind.NONE;
        try {
            URI uri = new URI(url);
            String path = decode(uri.getPath()).toLowerCase(Locale.ROOT);
            Kind byPath = byPath(path);
            if (byPath != Kind.NONE) return byPath;
            Map<String, String> query = query(uri.getRawQuery());
            for (String name : new String[]{"file", "url", "src", "source", "manifest", "playlist", "stream", "video", "media"}) {
                String nested = query.get(name);
                if (nested == null) continue;
                String normalized = normalize(nested);
                if (!normalized.isEmpty() && !normalized.equals(url)) {
                    Kind nestedKind = kind(normalized, "");
                    if (nestedKind != Kind.NONE) return nestedKind;
                }
                Kind nestedPath = byPath(nested.toLowerCase(Locale.ROOT));
                if (nestedPath != Kind.NONE) return nestedPath;
            }
            String format = first(query.get("format"), query.get("type"), query.get("mime"));
            if (format != null) {
                String value = format.toLowerCase(Locale.ROOT);
                if (value.contains("m3u8") || value.equals("hls")) return Kind.HLS;
                if (value.contains("mpd") || value.equals("dash")) return Kind.DASH;
                if (value.equals("mp4") || value.contains("video/mp4")) return Kind.MP4;
                if (value.equals("webm") || value.contains("video/webm")) return Kind.WEBM;
                if (value.equals("mkv") || value.contains("matroska")) return Kind.MKV;
            }
            Kind byMime = byMime(mime);
            return byMime == Kind.NONE ? Kind.NONE : byMime;
        } catch (Exception ignored) { return Kind.NONE; }
    }

    public static String mediaUrl(String raw, String mime) {
        String url = isLocalFile(raw) ? raw.trim() : normalize(raw);
        if (url.isEmpty()) return "";
        try {
            URI uri = new URI(url);
            String path = decode(uri.getPath()).toLowerCase(Locale.ROOT);
            if (byPath(path) != Kind.NONE) return url;
            Map<String, String> query = query(uri.getRawQuery());
            for (String name : new String[]{"file", "url", "src", "source", "manifest", "playlist", "stream", "video", "media"}) {
                String nested = normalize(query.get(name));
                if (!nested.isEmpty() && !nested.equals(url) && kind(nested, mime) != Kind.NONE) return nested;
            }
            return url;
        } catch (Exception ignored) { return url; }
    }

    /** Guesses only same-origin manifests next to an observed segment; callers must validate content. */
    public static List<String> manifestCandidates(String raw) {
        List<String> out = new ArrayList<>();
        String url = normalize(raw);
        if (url.isEmpty()) return out;
        try {
            URI uri = new URI(url);
            String path = uri.getRawPath();
            if (path == null || path.isEmpty()) return out;
            int slash = path.lastIndexOf('/');
            if (slash < 0) return out;
            String directory = path.substring(0, slash + 1);
            String query = uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery();
            String origin = origin(url);
            String[] names = {"index.m3u8", "playlist.m3u8", "master.m3u8", "manifest.mpd"};
            for (String name : names) out.add(origin + directory + name + query);
            if (directory.length() > 1) {
                int parent = directory.lastIndexOf('/', directory.length() - 2);
                if (parent >= 0) {
                    String parentDirectory = directory.substring(0, parent + 1);
                    out.add(origin + parentDirectory + "master.m3u8" + query);
                    out.add(origin + parentDirectory + "manifest.mpd" + query);
                }
            }
        } catch (Exception ignored) { }
        return out;
    }

    public static boolean isDirect(String raw) { return downloadable(kind(raw)); }

    public static boolean downloadable(Kind kind) {
        return kind != null && kind != Kind.NONE && kind != Kind.SEGMENT;
    }

    public static String mime(Kind kind) {
        if (kind == Kind.HLS) return "application/vnd.apple.mpegurl";
        if (kind == Kind.DASH) return "application/dash+xml";
        if (kind == Kind.WEBM) return "video/webm";
        if (kind == Kind.MKV) return "video/x-matroska";
        if (kind == Kind.MP4) return "video/mp4";
        return "";
    }

    public static String host(String raw) {
        try { URI uri = new URI(normalize(raw)); return uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT); }
        catch (Exception ignored) { return ""; }
    }

    public static String origin(String raw) {
        try {
            URI uri = new URI(normalize(raw));
            if (uri.getHost() == null) return "";
            int port = uri.getPort();
            return "https://" + uri.getHost().toLowerCase(Locale.ROOT) + (port > 0 && port != 443 ? ":" + port : "");
        } catch (Exception ignored) { return ""; }
    }

    public static String referer(String raw) {
        String url = normalize(raw);
        int fragment = url.indexOf('#');
        return fragment >= 0 ? url.substring(0, fragment) : url;
    }

    public static int priority(String url, Kind kind) {
        if (kind == Kind.HLS || kind == Kind.DASH) {
            String path = "";
            try { path = decode(new URI(url).getPath()).toLowerCase(Locale.ROOT); } catch (Exception ignored) { }
            if (path.contains("master") || path.contains("manifest") || path.contains("playlist")) return 300;
            if (path.contains("index") || path.endsWith(".mpd")) return 260;
            return 220;
        }
        return kind == Kind.MP4 ? 120 : downloadable(kind) ? 100 : 0;
    }

    private static Kind byPath(String path) {
        if (path == null) return Kind.NONE;
        int semicolon = path.indexOf(';');
        if (semicolon >= 0) path = path.substring(0, semicolon);
        if (path.endsWith(".m3u8")) return Kind.HLS;
        if (path.endsWith(".mpd")) return Kind.DASH;
        int slash = path.lastIndexOf('/');
        String filename = slash >= 0 ? path.substring(slash + 1) : path;
        if (filename.matches("(?:^|.*[-_.])(?:init|initialization|segment|seg|frag|chunk)(?:[-_.0-9].*|$)")) return Kind.SEGMENT;
        if (path.endsWith(".mp4") || path.endsWith(".m4v")) return Kind.MP4;
        if (path.endsWith(".webm")) return Kind.WEBM;
        if (path.endsWith(".mkv")) return Kind.MKV;
        if (path.endsWith(".ts") || path.endsWith(".m4s") || path.endsWith(".mp4a") || path.endsWith(".m4a")) return Kind.SEGMENT;
        return Kind.NONE;
    }

    private static Kind byMime(String raw) {
        if (raw == null) return Kind.NONE;
        String mime = raw.toLowerCase(Locale.ROOT).split(";", 2)[0].trim();
        if (mime.contains("mpegurl") || mime.equals("application/x-mpegurl") || mime.equals("audio/mpegurl")) return Kind.HLS;
        if (mime.contains("dash+xml")) return Kind.DASH;
        if (mime.equals("video/mp4") || mime.equals("application/mp4")) return Kind.MP4;
        if (mime.equals("video/webm")) return Kind.WEBM;
        if (mime.equals("video/x-matroska") || mime.equals("video/mkv")) return Kind.MKV;
        if (mime.equals("video/mp2t") || mime.equals("video/iso.segment") || mime.equals("audio/mp4")) return Kind.SEGMENT;
        return Kind.NONE;
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> values = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) return values;
        for (String entry : raw.split("&")) {
            int separator = entry.indexOf('=');
            if (separator <= 0) continue;
            String key = decode(entry.substring(0, separator)).toLowerCase(Locale.ROOT);
            String value = decode(entry.substring(separator + 1));
            if (!values.containsKey(key)) values.put(key, value);
        }
        return values;
    }

    private static String decode(String value) {
        if (value == null) return "";
        try { return URLDecoder.decode(value, StandardCharsets.UTF_8.name()); }
        catch (Exception ignored) { return value; }
    }

    private static String first(String... values) {
        for (String value : values) if (value != null && !value.trim().isEmpty()) return value.trim();
        return "";
    }
}
