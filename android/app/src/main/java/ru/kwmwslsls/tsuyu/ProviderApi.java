package ru.kwmwslsls.tsuyu;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Public APIs from all three supplied references, with independent fallback. */
public final class ProviderApi {
    private static final String COLLAPS = "https://api.bhcesh.me";
    private static final String ALLOHA = "https://api.alloha.tv";
    private static final String[] KINOBOX = {"https://playcdnfb.top", "https://fbphdplay.top"};
    private static final String COLLAPS_TOKEN = "3463323530663761633061386338613635386337383931383662396135386135";
    private static final String ALLOHA_TOKEN = "303439343161396133636133616331366532623433323733343762626331";
    private static final ExecutorService IO = Executors.newFixedThreadPool(12);
    private ProviderApi() { }

    public static List<Title> catalog(Context context, String category, String query, String sort, String genre) {
        String q = text(query);
        List<Callable<List<Title>>> tasks = new ArrayList<>();
        if (!UserStore.apiBase(context).isEmpty()) tasks.add(() -> SiteApiClient.catalog(context, category, q, sort, genre));
        if (q.isEmpty()) {
            tasks.add(() -> KodikApi.category(category));
            tasks.add(() -> collapsCatalog(category, sort, genre));
        } else {
            tasks.add(() -> KodikApi.search(q));
            tasks.add(() -> collapsSearch(q));
            tasks.add(() -> kinoboxSearch(q));
        }
        List<Title> result = new ArrayList<>();
        for (List<Title> part : parallel(tasks)) result = merge(result, part);
        return result;
    }

    public static List<Title.Variant> immediateVariants(Title title, int season, int episode) {
        List<Title.Variant> out = new ArrayList<>();
        if (title == null) return out;
        String kp = numeric(title.kpId) ? title.kpId : numeric(title.id) ? title.id : "";
        if (!title.iframeUrl.trim().isEmpty()) add(out, "Основной плеер", title.quality, episodeUrl(title.iframeUrl, title.isSeries(), season, episode), "primary");
        if (!kp.isEmpty()) {
            add(out, "Collaps · резерв", "FHD 1080p", episodeUrl("https://api.kinogram.best/embed/kp/" + kp, title.isSeries(), season, episode), "collaps-mirror");
            add(out, "Collaps · основной", "FHD 1080p", episodeUrl("https://api.datavex.ws/embed/kp/" + kp, title.isSeries(), season, episode), "collaps");
        }
        for (Title.Variant variant : title.variants) add(out, variant);
        return out;
    }

    public static List<Title.Variant> variants(Context context, Title title, int season, int episode) {
        if (title == null) return new ArrayList<>();
        List<Title.Variant> out = immediateVariants(title, season, episode);
        String kp = numeric(title.kpId) ? title.kpId : numeric(title.id) ? title.id : "";
        List<Callable<List<Title.Variant>>> tasks = new ArrayList<>();
        if (!UserStore.apiBase(context).isEmpty() && title.backend.startsWith("site")) {
            tasks.add(() -> SiteApiClient.playerVariants(context, title, season, episode));
        }
        tasks.add(() -> kodikVariants(title, season, episode));
        if (!kp.isEmpty()) {
            tasks.add(() -> kinoboxPlayers(kp, title.isSeries(), season, episode));
            tasks.add(() -> allohaPlayers(kp, title.isSeries(), season, episode));
            tasks.add(() -> kodikPlayer(kp, title.imdbId, title.isSeries(), season, episode));
        }
        for (List<Title.Variant> part : parallel(tasks)) for (Title.Variant variant : part) add(out, variant);
        return out;
    }

    public static Title detail(Title title) {
        if (title == null) return title;
        String kp = numeric(title.kpId) ? title.kpId : numeric(title.id) ? title.id : "";
        if ("collaps".equals(title.backend) || ("demo".equals(title.backend) && numeric(title.id))) {
            try {
                JSONObject raw = get(COLLAPS + "/franchise/details?token=" + token(COLLAPS_TOKEN) + "&id=" + enc(title.id));
                if (raw.optJSONObject("data") != null) raw = raw.optJSONObject("data");
                Title detail = collapsTitle(raw);
                if (detail != null) {
                    copyMissing(title, detail);
                    if ("demo".equals(title.backend)) detail.backend = "demo";
                    return detail;
                }
            } catch (Exception ignored) { }
        }
        if (!kp.isEmpty()) for (String host : KINOBOX) {
            try {
                JSONObject response = get(host + "/api/movies/" + enc(kp));
                JSONObject data = response.optJSONObject("data");
                JSONObject raw = data == null ? null : data.optJSONObject("movie");
                Title detail = kinoboxTitle(raw);
                if (detail != null) {
                    copyMissing(title, detail);
                    if (!"kinobox".equals(title.backend)) detail.backend = title.backend;
                    return detail;
                }
            } catch (Exception ignored) { }
        }
        return title;
    }

    private static List<Title> collapsCatalog(String category, String sort, String genre) throws Exception {
        StringBuilder url = new StringBuilder(COLLAPS).append("/list?token=").append(token(COLLAPS_TOKEN)).append("&limit=60");
        if ("film".equals(category)) url.append("&type=film");
        if ("series".equals(category) || "dorama".equals(category)) url.append("&type=series");
        if (!text(genre).isEmpty()) url.append("&genre=").append(enc(genre));
        if ("year".equals(sort)) url.append("&sort=year");
        if ("rating".equals(sort)) url.append("&sort=kinopoisk");
        return collapsResults(get(url.toString()), category);
    }

    private static List<Title> collapsSearch(String query) throws Exception {
        return collapsResults(get(COLLAPS + "/list?token=" + token(COLLAPS_TOKEN) + "&name=" + enc(query) + "&limit=30"), "all");
    }

    private static List<Title> collapsResults(JSONObject response, String category) {
        List<Title> result = new ArrayList<>();
        JSONArray rows = response.optJSONArray("results");
        if (rows == null) rows = response.optJSONArray("items");
        if (rows == null && response.optJSONObject("data") != null) rows = response.optJSONObject("data").optJSONArray("items");
        if (rows == null) return result;
        for (int i = 0; i < rows.length(); i++) {
            Title title = collapsTitle(rows.optJSONObject(i));
            if (title != null && (category == null || "all".equals(category) || category.equals(title.category))) result.add(title);
        }
        return result;
    }

    private static Title collapsTitle(JSONObject raw) {
        if (raw == null) return null;
        String id = first(raw.optString("id"), raw.optString("collapsId"));
        String name = first(raw.optString("name"), raw.optString("title"));
        if (!numeric(id) || name.isEmpty()) return null;
        Title t = new Title();
        t.id = id; t.kpId = first(raw.optString("kinopoisk_id"), raw.optString("kinopoiskId"));
        t.title = name; t.originalTitle = first(raw.optString("name_eng"), raw.optString("origin_name"), raw.optString("originalTitle"));
        t.backend = "collaps"; t.year = raw.optInt("year", 0); t.description = text(raw.optString("description"));
        t.imdbId = first(raw.optString("imdb_id"), raw.optString("imdbId"));
        t.poster = absolute(first(raw.optString("poster"), raw.optString("posterUrl"))); t.backdrop = t.poster;
        t.iframeUrl = absolute(first(raw.optString("iframe_url"), raw.optString("iframeUrl"), "https://api.datavex.ws/embed/movie/" + id));
        t.quality = first(raw.optString("quality"), "FHD (1080p)"); t.age = text(raw.optString("age"));
        t.rating = number(raw.opt("kinopoisk")); t.imdbRating = number(raw.opt("imdb"));
        strings(raw.opt("country"), t.countries); strings(raw.opt("genre"), t.genres);
        strings(raw.opt("voiceActing"), t.voices); strings(raw.opt("subtitle"), t.subtitles);
        String type = text(raw.optString("type")).toLowerCase(Locale.ROOT);
        boolean series = type.contains("ser");
        t.mediaType = series ? "series" : "film";
        t.category = series ? (asian(t.countries) || contains(t.genres, "дорам") ? "dorama" : "series") : "film";
        if (contains(t.genres, "аниме") || type.contains("anime")) t.category = "anime";
        JSONArray seasons = raw.optJSONArray("seasons");
        if (seasons != null) for (int i = 0; i < seasons.length(); i++) {
            JSONObject s = seasons.optJSONObject(i); if (s == null) continue;
            Title.Season season = new Title.Season(); season.number = Math.max(1, s.optInt("season", i + 1));
            JSONArray episodes = s.optJSONArray("episodes");
            if (episodes != null) for (int j = 0; j < episodes.length(); j++) {
                JSONObject e = episodes.optJSONObject(j); if (e == null) continue;
                Title.Episode ep = new Title.Episode(); ep.number = Math.max(1, e.optInt("episode", j + 1)); ep.season = season.number;
                ep.title = first(e.optString("name"), "Серия " + ep.number);
                ep.url = absolute(first(e.optString("iframe_url"), e.optString("iframeUrl"), episodeUrl(t.iframeUrl, true, season.number, ep.number)));
                season.episodes.add(ep);
            }
            if (!season.episodes.isEmpty()) t.seasons.add(season);
        }
        t.seasonsCount = t.seasons.size();
        for (Title.Season season : t.seasons) t.episodesTotal += season.episodes.size();
        return t;
    }

    private static List<Title> kinoboxSearch(String query) throws Exception {
        List<Title> out = new ArrayList<>();
        for (String host : KINOBOX) {
            try {
                JSONObject response = get(host + "/api/movies/search?query=" + enc(query));
                JSONObject data = response.optJSONObject("data");
                JSONArray rows = data == null ? null : data.optJSONArray("items");
                if (rows == null) continue;
                for (int i = 0; i < rows.length(); i++) {
                    Title t = kinoboxTitle(rows.optJSONObject(i)); if (t != null) out.add(t);
                }
                if (!out.isEmpty()) break;
            } catch (Exception ignored) { }
        }
        return out;
    }

    private static Title kinoboxTitle(JSONObject raw) {
        if (raw == null) return null;
        String kp = raw.optString("id"); if (!numeric(kp)) return null;
        JSONObject names = raw.optJSONObject("title"); if (names == null) names = new JSONObject();
        String name = first(names.optString("russian"), names.optString("original")); if (name.isEmpty()) return null;
        Title t = new Title(); t.id = kp; t.kpId = kp; t.title = name; t.originalTitle = text(names.optString("original"));
        t.backend = "kinobox"; t.year = raw.optInt("year", 0); t.description = first(raw.optString("description"), raw.optString("synopsis"));
        t.imdbId = first(raw.optString("imdbId"), raw.optString("imdb_id"));
        JSONObject gallery = raw.optJSONObject("gallery"); if (gallery == null) gallery = new JSONObject();
        t.poster = absolute(gallery.optString("posterUrl")); t.backdrop = absolute(first(gallery.optString("coverUrl"), t.poster));
        t.iframeUrl = "https://api.datavex.ws/embed/kp/" + kp;
        strings(raw.opt("countries"), t.countries); strings(raw.opt("genres"), t.genres);
        JSONObject rating = raw.optJSONObject("rating"); if (rating != null) {
            JSONObject kpRating = rating.optJSONObject("kinopoisk"); if (kpRating != null) t.rating = number(kpRating.opt("value"));
            JSONObject imdb = rating.optJSONObject("imdb"); if (imdb != null) t.imdbRating = number(imdb.opt("value"));
        }
        String type = text(raw.optString("type")).toLowerCase(Locale.ROOT);
        if (contains(t.genres, "аниме") || type.contains("anime")) t.category = "anime";
        else if (type.contains("series") || type.contains("tv") || type.contains("serial")) t.category = asian(t.countries) ? "dorama" : "series";
        else t.category = "film";
        t.mediaType = type.contains("series") || type.contains("tv") || type.contains("serial") ? "series" : "film";
        return t;
    }

    private static List<Title.Variant> kodikVariants(Title title, int season, int episode) throws Exception {
        List<Title.Variant> out = new ArrayList<>();
        for (KodikApi.Cut cut : KodikApi.fetchCuts(title)) {
            String url = cut.url;
            if (cut.serial) {
                url = episodeUrl(url, true, season, episode);
                for (Title.Season s : cut.seasons) if (s.number == season) for (Title.Episode e : s.episodes) if (e.number == episode && !e.url.trim().isEmpty()) url = e.url;
            }
            add(out, "Kodik · " + cut.title, cut.quality, url, "kodik");
        }
        return out;
    }

    private static List<Title.Variant> kodikPlayer(String kp, String imdb, boolean series, int season, int episode) {
        List<Title.Variant> out = new ArrayList<>();
        try {
            String script = text(getText("https://kodik-add.com/add-players.min.js"));
            java.util.regex.Matcher match = java.util.regex.Pattern.compile("\"([a-z0-9]{32})\"").matcher(script);
            if (!match.find()) return out;
            String path = "https://v1.kod-api.com/get-player?token=" + enc(match.group(1)) + "&kinopoiskID=" + enc(kp);
            if (imdb != null && !imdb.trim().isEmpty()) path += "&imdbID=" + enc(imdb);
            JSONObject row = get(path);
            if (row.optBoolean("found", false)) add(out, "Kodik · " + first(row.optString("translation"), "Русская озвучка / Субтитры"),
                    first(row.optString("quality"), "HD 720p"), episodeUrl(row.optString("link"), series, season, episode), "kodik");
        } catch (Exception ignored) { }
        return out;
    }

    private static List<Title.Variant> kinoboxPlayers(String kp, boolean series, int season, int episode) {
        List<Title.Variant> out = new ArrayList<>();
        for (String host : KINOBOX) {
            try {
                JSONObject response = get(host + "/api/players?kinopoisk=" + enc(kp));
                JSONArray rows = response.optJSONArray("data"); if (rows == null) continue;
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.optJSONObject(i); if (row == null) continue;
                    String type = first(row.optString("type"), row.optString("name"), "Источник");
                    String base = absolute(first(row.optString("iframeUrl"), row.optString("iframe_url")));
                    if (!base.isEmpty()) add(out, type, row.optString("quality"), episodeUrl(base, series, season, episode), type);
                    JSONArray translations = row.optJSONArray("translations"); if (translations == null) continue;
                    for (int j = 0; j < translations.length(); j++) {
                        JSONObject tr = translations.optJSONObject(j); if (tr == null) continue;
                        String url = absolute(first(tr.optString("iframeUrl"), tr.optString("iframe_url"), base));
                        add(out, type + " · " + first(tr.optString("name"), "Озвучка " + (j + 1)), tr.optString("quality"), episodeUrl(url, series, season, episode), type);
                    }
                }
                if (!out.isEmpty()) break;
            } catch (Exception ignored) { }
        }
        return out;
    }

    private static List<Title.Variant> allohaPlayers(String kp, boolean series, int season, int episode) throws Exception {
        List<Title.Variant> out = new ArrayList<>();
        JSONObject response = get(ALLOHA + "/?token=" + token(ALLOHA_TOKEN) + "&kp=" + enc(kp));
        JSONObject data = response.optJSONObject("data"); if (data == null) return out;
        String base = absolute(first(data.optString("iframe"), data.optString("iframeUrl")));
        if (series) {
            JSONObject seasons = data.optJSONObject("seasons"); JSONObject s = seasons == null ? null : seasons.optJSONObject(String.valueOf(season));
            if (s != null) {
                base = first(s.optString("iframe"), base);
                JSONObject episodes = s.optJSONObject("episodes"); JSONObject e = episodes == null ? null : episodes.optJSONObject(String.valueOf(episode));
                JSONObject tr = e == null ? null : e.optJSONObject("translation");
                if (tr != null) for (java.util.Iterator<String> keys = tr.keys(); keys.hasNext();) {
                    JSONObject v = tr.optJSONObject(keys.next()); if (v == null) continue;
                    add(out, "Alloha · " + first(v.optString("translation"), v.optString("name"), "Озвучка"), v.optString("quality"), v.optString("iframe"), "alloha");
                }
            }
        } else {
            JSONObject translations = data.optJSONObject("translation_iframe");
            if (translations != null) for (java.util.Iterator<String> keys = translations.keys(); keys.hasNext();) {
                JSONObject v = translations.optJSONObject(keys.next()); if (v == null) continue;
                add(out, "Alloha · " + first(v.optString("name"), "Озвучка"), v.optString("quality"), v.optString("iframe"), "alloha");
            }
        }
        if (!base.isEmpty()) add(out, "Alloha", "HD", base, "alloha");
        return out;
    }

    private static <T> List<T> parallel(List<Callable<T>> tasks) {
        List<T> out = new ArrayList<>(); if (tasks.isEmpty()) return out;
        try {
            List<Future<T>> futures = IO.invokeAll(tasks, 8500, TimeUnit.MILLISECONDS);
            for (Future<T> future : futures) if (future.isDone() && !future.isCancelled()) {
                try { T value = future.get(); if (value != null) out.add(value); } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static List<Title> merge(List<Title> first, List<Title> second) {
        LinkedHashMap<String, Title> map = new LinkedHashMap<>();
        for (Title t : first) if (t != null) map.put(key(t), t);
        for (Title t : second) if (t != null) {
            String k = key(t); if (map.containsKey(k)) copyMissing(t, map.get(k)); else map.put(k, t);
        }
        return new ArrayList<>(map.values());
    }

    private static String key(Title t) { return !t.kpId.trim().isEmpty() ? "kp:" + t.kpId : t.title.trim().toLowerCase(Locale.ROOT) + "|" + t.year; }
    private static void copyMissing(Title from, Title to) {
        if (to.kpId.trim().isEmpty()) to.kpId = from.kpId;
        if (to.imdbId.trim().isEmpty()) to.imdbId = from.imdbId;
        if (to.mediaType.trim().isEmpty()) to.mediaType = from.mediaType;
        if (to.poster.trim().isEmpty()) to.poster = from.poster;
        if (to.backdrop.trim().isEmpty()) to.backdrop = from.backdrop;
        if (to.iframeUrl.trim().isEmpty()) to.iframeUrl = from.iframeUrl;
        if (to.description.trim().isEmpty()) to.description = from.description;
        if (to.seasons.isEmpty()) to.seasons.addAll(from.seasons);
        if (to.variants.isEmpty()) to.variants.addAll(from.variants);
        if (to.voices.isEmpty()) to.voices.addAll(from.voices);
        if (to.rating <= 0) to.rating = from.rating;
        if (to.year <= 0) to.year = from.year;
        if (to.seasonsCount <= 0) to.seasonsCount = from.seasonsCount;
        if (to.episodesTotal <= 0) to.episodesTotal = from.episodesTotal;
    }

    private static void add(List<Title.Variant> out, Title.Variant variant) { if (variant != null) add(out, variant.title, variant.quality, variant.url, variant.type); }
    private static void add(List<Title.Variant> out, String title, String quality, String raw, String type) {
        String url = absolute(raw); if (url.isEmpty()) return;
        for (Title.Variant v : out) if (v.url.equals(url)) return;
        Title.Variant v = new Title.Variant(); v.id = out.size() + 1; v.title = first(title, "Источник"); v.quality = text(quality); v.url = url; v.type = text(type); out.add(v);
    }

    private static String episodeUrl(String raw, boolean series, int season, int episode) {
        String base = absolute(raw); if (!series || base.isEmpty()) return base;
        int hash = base.indexOf('#'); String fragment = hash < 0 ? "" : base.substring(hash); if (hash >= 0) base = base.substring(0, hash);
        int question = base.indexOf('?'); String path = question < 0 ? base : base.substring(0, question);
        String old = question < 0 ? "" : base.substring(question + 1); List<String> parts = new ArrayList<>();
        for (String part : old.split("&")) {
            String name = part.split("=", 2)[0];
            if (!part.isEmpty() && !"season".equalsIgnoreCase(name) && !"episode".equalsIgnoreCase(name)) parts.add(part);
        }
        parts.add("season=" + Math.max(1, season)); parts.add("episode=" + Math.max(1, episode));
        return path + "?" + android.text.TextUtils.join("&", parts) + fragment;
    }

    private static JSONObject get(String raw) throws Exception { return new JSONObject(getText(raw)); }

    private static String getText(String raw) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(raw).openConnection();
        c.setConnectTimeout(4500); c.setReadTimeout(6500); c.setRequestMethod("GET"); c.setInstanceFollowRedirects(true);
        c.setRequestProperty("Accept", raw.endsWith(".js") ? "application/javascript,text/javascript,*/*" : "application/json"); c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36");
        try {
            int status = c.getResponseCode(); if (status < 200 || status >= 300) throw new IllegalStateException("HTTP " + status);
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192]; int n;
                while ((n = in.read(buffer)) != -1) { if (out.size() + n > 4 * 1024 * 1024) throw new IllegalStateException("API response too large"); out.write(buffer, 0, n); }
                return out.toString(StandardCharsets.UTF_8.name());
            }
        } finally { c.disconnect(); }
    }

    private static String token(String hex) { StringBuilder out = new StringBuilder(); for (int i = 0; i + 1 < hex.length(); i += 2) out.append((char) Integer.parseInt(hex.substring(i, i + 2), 16)); return out.toString(); }
    private static String enc(String s) { try { return URLEncoder.encode(text(s), "UTF-8"); } catch (Exception ignored) { return ""; } }
    private static String absolute(String raw) { String s = text(raw); if (s.startsWith("//")) s = "https:" + s; return s.startsWith("https://") ? s : ""; }
    private static String text(String s) { return s == null || "null".equalsIgnoreCase(s.trim()) ? "" : s.trim(); }
    private static String first(String... values) { for (String v : values) if (!text(v).isEmpty()) return text(v); return ""; }
    private static boolean numeric(String v) { return v != null && v.matches("[0-9]+"); }
    private static double number(Object v) { if (v instanceof Number) return ((Number) v).doubleValue(); try { return Double.parseDouble(String.valueOf(v)); } catch (Exception ignored) { return 0; } }
    private static boolean asian(List<String> values) { for (String v : values) if (v.toLowerCase(Locale.ROOT).matches(".*(коре|япон|кита|тайван|тайланд|гонконг).*")) return true; return false; }
    private static boolean contains(List<String> values, String query) { for (String v : values) if (v.toLowerCase(Locale.ROOT).contains(query)) return true; return false; }
    private static void strings(Object raw, List<String> out) {
        if (raw instanceof JSONArray) { JSONArray a = (JSONArray) raw; for (int i = 0; i < a.length(); i++) strings(a.opt(i), out); }
        else if (raw instanceof JSONObject) { JSONObject o = (JSONObject) raw; String n = first(o.optString("name"), o.optString("title")); if (!n.isEmpty()) strings(n, out); else for (java.util.Iterator<String> keys = o.keys(); keys.hasNext();) strings(o.opt(keys.next()), out); }
        else if (raw instanceof String) { String s = text((String) raw); if (!s.isEmpty() && !out.contains(s)) out.add(s); }
    }
}
