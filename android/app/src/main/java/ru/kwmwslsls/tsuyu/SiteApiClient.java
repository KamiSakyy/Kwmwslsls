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
import java.util.List;

/** Adapter for the two Next.js APIs included in the repository ZIPs. */
public final class SiteApiClient {
    private SiteApiClient() { }

    public static List<Title> catalog(Context context, String category, String query) throws Exception {
        String base = normalize(UserStore.apiBase(context));
        if (base.trim().isEmpty()) return new ArrayList<>();
        JSONObject response;
        if (query != null && !query.trim().isEmpty()) {
            String encoded = URLEncoder.encode(query, "UTF-8");
            try {
                response = json(base + "/api/catalog/search?q=" + encoded + "&live=true");
            } catch (Exception notFirstSite) {
                response = json(base + "/api/search?q=" + encoded);
            }
        } else {
            String type = "all";
            if ("dorama".equals(category)) type = "dorama";
            else if ("film".equals(category)) type = "film";
            else if ("series".equals(category)) type = "series";
            response = json(base + "/api/catalog?type=" + type + "&sort=rating&limit=60&offset=0");
        }
        JSONArray items = response.optJSONArray("items");
        if (items == null) items = response.optJSONArray("results");
        List<Title> out = new ArrayList<>();
        if (items == null) return out;
        for (int i = 0; i < items.length(); i++) {
            JSONObject raw = items.optJSONObject(i);
            if (raw == null) continue;
            Title title = normalizeTitle(raw);
            if (!title.title.trim().isEmpty()) out.add(title);
        }
        return out;
    }

    public static List<Title.Variant> playerVariants(Context context, Title title, int season, int episode) throws Exception {
        String base = normalize(UserStore.apiBase(context));
        if (base.trim().isEmpty()) return new ArrayList<>();
        String id = title.id;
        String endpoint;
        if ("siteA".equals(title.backend) && !title.kpId.trim().isEmpty()) {
            endpoint = base + "/api/media/" + URLEncoder.encode(title.kpId, "UTF-8") + "/players";
            JSONObject result = json(endpoint);
            JSONArray balancers = result.optJSONArray("balancers");
            List<Title.Variant> variants = new ArrayList<>();
            if (balancers == null) return variants;
            int sourceId = 1;
            for (int i = 0; i < balancers.length(); i++) {
                JSONObject source = balancers.optJSONObject(i);
                if (source == null) continue;
                JSONArray translations = source.optJSONArray("translations");
                if (translations == null || translations.length() == 0) {
                    Title.Variant v = new Title.Variant();
                    v.id = sourceId++;
                    v.title = source.optString("name", "Плеер");
                    v.quality = source.optString("quality", "");
                    v.url = episodeUrl(source.optString("iframeUrl", ""), season, episode);
                    if (!v.url.trim().isEmpty()) variants.add(v);
                    continue;
                }
                for (int j = 0; j < translations.length(); j++) {
                    JSONObject raw = translations.optJSONObject(j);
                    if (raw == null) continue;
                    Title.Variant v = new Title.Variant();
                    v.id = sourceId++;
                    v.title = source.optString("name", "Источник") + " · " + raw.optString("name", "Оригинал");
                    v.quality = raw.optString("quality", source.optString("quality", ""));
                    v.url = episodeUrl(raw.optString("iframeUrl", source.optString("iframeUrl", "")), season, episode);
                    if (!v.url.trim().isEmpty()) variants.add(v);
                }
            }
            return variants;
        }

        if (id.trim().isEmpty()) id = title.kpId;
        if (id.trim().isEmpty()) return new ArrayList<>();
        endpoint = base + "/api/titles/" + URLEncoder.encode(id, "UTF-8")
                + "/player?source=collaps&season=" + Math.max(1, season)
                + "&episode=" + Math.max(1, episode);
        JSONObject result = json(endpoint);
        String url = result.optString("iframeUrl", "");
        if (url.trim().isEmpty()) return new ArrayList<>();
        Title.Variant v = new Title.Variant();
        v.id = 1;
        v.title = result.optString("providerLabel", "Основной источник");
        v.quality = title.quality;
        v.url = url;
        List<Title.Variant> variants = new ArrayList<>();
        variants.add(v);
        return variants;
    }

    public static Title detail(Context context, Title title) throws Exception {
        String base = normalize(UserStore.apiBase(context));
        if (base.trim().isEmpty() || title.id.trim().isEmpty()) return title;
        String path = "siteA".equals(title.backend)
                ? "/api/media/" + URLEncoder.encode(title.kpId, "UTF-8")
                : "/api/titles/" + URLEncoder.encode(title.id, "UTF-8");
        JSONObject result = json(base + path);
        JSONObject data = result.optJSONObject("item");
        if (data == null) data = result;
        Title expanded = normalizeTitle(data);
        if (!expanded.title.trim().isEmpty()) {
            if (expanded.iframeUrl.trim().isEmpty()) expanded.iframeUrl = title.iframeUrl;
            if (expanded.seasons.isEmpty()) expanded.seasons.addAll(title.seasons);
            if (expanded.voices.isEmpty()) expanded.voices.addAll(title.voices);
            if (expanded.poster.trim().isEmpty()) expanded.poster = title.poster;
            return expanded;
        }
        return title;
    }

    private static Title normalizeTitle(JSONObject raw) {
        Title t = new Title();
        String rawType = raw.optString("type", raw.optString("mediaType", raw.optString("rawType", "series")));
        String category = raw.optString("category", rawType);
        t.category = normalizeCategory(category, rawType);
        t.title = first(raw, "title", "titleRu", "title_ru", "name");
        t.originalTitle = first(raw, "origTitle", "originalTitle", "titleOrig", "title_orig", "original_title");
        t.id = first(raw, "id", "collapsId", "collaps_id");
        t.kpId = first(raw, "kpId", "kinopoiskId", "kinopoisk_id");
        t.poster = first(raw, "poster", "posterUrl", "poster_url", "anime_poster_url");
        t.backdrop = first(raw, "backdrop", "backdropUrl", "coverUrl", "cover_url");
        if (t.backdrop.trim().isEmpty()) t.backdrop = t.poster;
        t.iframeUrl = first(raw, "iframeUrl", "iframe_url", "playerUrl");
        t.description = first(raw, "description", "synopsis", "overview");
        t.quality = first(raw, "quality");
        t.age = first(raw, "age", "ageRating", "age_rating");
        t.year = raw.optInt("year", 0);
        t.rating = numeric(raw, "rating", "kpRating", "ratingKp", "kinopoisk", "kp_rating");
        t.imdbRating = numeric(raw, "imdbRating", "ratingImdb", "imdb_rating");
        t.seasonsCount = raw.optInt("seasonsCount", raw.optInt("seasons_count", 0));
        t.episodesTotal = raw.optInt("episodesTotal", raw.optInt("episodes_total", 0));
        readArray(raw, t.countries, "countries", "country");
        readArray(raw, t.genres, "genres", "genre");
        readArray(raw, t.voices, "voices", "voiceActing", "voice_acting");
        readArray(raw, t.subtitles, "subtitles", "subtitle");
        JSONArray seasons = raw.optJSONArray("seasons");
        if (seasons == null) seasons = raw.optJSONArray("seasonsData");
        if (seasons == null) seasons = raw.optJSONArray("seasons_data");
        if (seasons != null) {
            for (int i = 0; i < seasons.length(); i++) {
                JSONObject season = seasons.optJSONObject(i);
                if (season != null) t.seasons.add(Title.Season.fromJson(season));
            }
        }
        t.backend = raw.has("collapsId") || raw.has("collaps_id") || raw.has("iframeUrl") || raw.has("iframe_url") ? "siteB" : "siteA";
        if (t.id.trim().isEmpty()) t.id = t.kpId;
        return t;
    }

    private static JSONObject json(String rawUrl) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(rawUrl).openConnection();
        connection.setConnectTimeout(9000);
        connection.setReadTimeout(12000);
        connection.setRequestMethod("GET");
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "TSUYU-Android/1.0");
        try {
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
            if (stream == null) throw new IllegalStateException("HTTP " + status);
            try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                JSONObject response = new JSONObject(out.toString(StandardCharsets.UTF_8.name()));
                if (status < 200 || status >= 300) throw new IllegalStateException(response.optString("error", "HTTP " + status));
                return response;
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String episodeUrl(String raw, int season, int episode) {
        if (raw == null || raw.trim().isEmpty()) return "";
        if (season <= 0 || episode <= 0) return raw;
        String join = raw.contains("?") ? "&" : "?";
        return raw + join + "season=" + season + "&episode=" + episode;
    }

    private static String normalize(String base) {
        if (base == null) return "";
        String value = base.trim();
        while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
        if (!value.startsWith("https://")) return "";
        return value;
    }

    private static String first(JSONObject object, String... keys) {
        for (String key : keys) {
            String value = object.optString(key, "").trim();
            if (!value.isEmpty() && !"null".equals(value)) return value;
        }
        return "";
    }

    private static double numeric(JSONObject object, String... keys) {
        for (String key : keys) {
            Object value = object.opt(key);
            if (value instanceof Number) return ((Number) value).doubleValue();
            if (value != null) try { return Double.parseDouble(String.valueOf(value)); } catch (NumberFormatException ignored) { }
        }
        return 0;
    }

    private static String normalizeCategory(String category, String type) {
        String c = (category + " " + type).toLowerCase();
        if (c.contains("dorama") || c.contains("дорама")) return "dorama";
        if (c.contains("anime")) return "anime";
        if (c.contains("movie") || c.contains("film") || c.contains("фильм")) return "film";
        return "series";
    }

    private static void readArray(JSONObject object, List<String> target, String... keys) {
        for (String key : keys) {
            Object value = object.opt(key);
            if (value instanceof JSONArray) {
                JSONArray array = (JSONArray) value;
                for (int i = 0; i < array.length(); i++) {
                    String item = array.optString(i, "").trim();
                    if (!item.isEmpty() && !target.contains(item)) target.add(item);
                }
            } else if (value instanceof String && !((String) value).trim().isEmpty()) {
                target.add((String) value);
            }
            if (!target.isEmpty()) return;
        }
    }
}
