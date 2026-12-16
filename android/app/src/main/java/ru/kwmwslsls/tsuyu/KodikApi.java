package ru.kwmwslsls.tsuyu;

import android.content.Context;
import android.util.Base64;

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
import java.util.Map;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Java port of the Kodik catalogue client shipped with the supplied web prototype. */
public final class KodikApi {
    private static final String API = "https://kodik-api.com";
    private static final String[] ENCODED_TOKENS = {
            "==QO0ADM3kTZmRTNiRDNjFDM==QOxkDMzQjZ4ADZ4YzNhZTN",
            "==QNyE2NzIjM4ETM3MmNklDM==gY5EzNxIzY0gjZ1kDZkFDN",
            "==wMjhDN5QzYkNjZyQmM2ETO==QYjZjYkRjNxMWZ3YTNidzN"
    };
    private static final Set<String> ALLOWED_TYPES = new HashSet<>(Arrays.asList(
            "foreign-serial", "foreign-movie", "multi-part-film",
            "anime-serial", "anime-movie", "cartoon-serial", "cartoon-movie"
    ));
    private static volatile int tokenIndex;
    private KodikApi() { }

    public static List<Title> latestDramas() throws Exception {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("types", "foreign-serial");
        params.put("countries", "Корея Южная");
        params.put("sort", "updated_at");
        params.put("order", "desc");
        params.put("limit", "60");
        return group(request("list", params).optJSONArray("results"));
    }

    public static List<Title> category(String category) throws Exception {
        Map<String, String> params = new LinkedHashMap<>();
        if ("anime".equals(category)) params.put("types", "anime-serial,anime-movie");
        else if ("film".equals(category)) params.put("types", "foreign-movie,multi-part-film");
        else if ("dorama".equals(category)) {
            params.put("types", "foreign-serial");
            params.put("countries", "Корея Южная");
        } else if ("all".equals(category)) params.put("types", "foreign-serial,foreign-movie,multi-part-film,anime-serial,anime-movie,cartoon-serial,cartoon-movie");
        else params.put("types", "foreign-serial");
        params.put("sort", "all".equals(category) ? "updated_at" : "kinopoisk_rating");
        params.put("order", "desc");
        params.put("limit", "60");
        return group(request("list", params).optJSONArray("results"));
    }

    public static List<Title> search(String query) throws Exception {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("title", query.trim());
        params.put("limit", "50");
        return group(request("search", params).optJSONArray("results"));
    }

    public static Page listPage(Map<String, String> params) throws Exception {
        Map<String, String> query = new LinkedHashMap<>(); query.put("limit", "50");
        if (params != null) query.putAll(params);
        return page(request("list", query));
    }

    public static Page listMore(String next) throws Exception {
        if (next == null || !next.startsWith("https://")) return new Page();
        try {
            java.net.URI uri = new java.net.URI(next);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            if (!host.equals("kodik-api.com") && !host.endsWith(".kodik-api.com")) return new Page();
        } catch (Exception ignored) { return new Page(); }
        String url = next;
        if (!url.contains("token=")) url += (url.contains("?") ? "&" : "?") + "token=" + decodeToken(ENCODED_TOKENS[tokenIndex]);
        if (!url.contains("with_material_data=")) url += "&with_material_data=true";
        if (!url.contains("not_blocked_for_me=")) url += "&not_blocked_for_me=true";
        return page(getJson(url));
    }

    private static Page page(JSONObject result) {
        Page page = new Page(); page.items = group(result.optJSONArray("results"));
        page.next = first(result.optString("next_page", ""), ""); page.total = result.optInt("total", page.items.size()); return page;
    }

    public static List<Cut> fetchCuts(Title title) throws Exception {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("with_episodes_data", "true");
        params.put("limit", "100");
        if (title.kpId != null && !title.kpId.trim().isEmpty()) params.put("kinopoisk_id", title.kpId);
        else {
            params.put("title", title.title);
            if (title.year > 0) params.put("year", String.valueOf(title.year));
        }
        JSONArray rows = request("search", params).optJSONArray("results");
        List<Cut> cuts = new ArrayList<>();
        if (rows == null) return cuts;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject item = rows.optJSONObject(i);
            if (item == null || !ALLOWED_TYPES.contains(item.optString("type"))) continue;
            Cut cut = toCut(item);
            if (cut != null) cuts.add(cut);
        }
        cuts.sort((a, b) -> {
            if (a.type.equals(b.type)) return Integer.compare(a.id, b.id);
            return "voice".equals(a.type) ? -1 : 1;
        });
        return cuts;
    }

    private static JSONObject request(String path, Map<String, String> params) throws Exception {
        Exception last = null;
        for (int attempt = 0; attempt < ENCODED_TOKENS.length; attempt++) {
            int index = (tokenIndex + attempt) % ENCODED_TOKENS.length;
            LinkedHashMap<String, String> query = new LinkedHashMap<>();
            query.put("token", decodeToken(ENCODED_TOKENS[index]));
            query.put("with_material_data", "true");
            query.put("not_blocked_for_me", "true");
            query.putAll(params);
            StringBuilder url = new StringBuilder(API).append('/').append(path).append('?');
            boolean first = true;
            for (Map.Entry<String, String> entry : query.entrySet()) {
                if (!first) url.append('&');
                first = false;
                url.append(URLEncoder.encode(entry.getKey(), "UTF-8"))
                        .append('=')
                        .append(URLEncoder.encode(entry.getValue(), "UTF-8"));
            }
            try {
                JSONObject result = getJson(url.toString());
                String error = result.optString("error", "");
                if (error.toLowerCase(Locale.ROOT).contains("токен") || error.toLowerCase(Locale.ROOT).contains("token")) {
                    tokenIndex = (index + 1) % ENCODED_TOKENS.length;
                    last = new IllegalStateException(error);
                    continue;
                }
                tokenIndex = index;
                return result;
            } catch (Exception error) {
                last = error;
                String message = error.getMessage() == null ? "" : error.getMessage().toLowerCase(Locale.ROOT);
                if (message.contains("token") || message.contains("токен") || message.contains("http 401") || message.contains("http 403")) {
                    tokenIndex = (index + 1) % ENCODED_TOKENS.length;
                    continue;
                }
                break;
            }
        }
        if (last != null) throw last;
        return new JSONObject();
    }

    private static JSONObject getJson(String rawUrl) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(rawUrl).openConnection();
        connection.setConnectTimeout(6500);
        connection.setReadTimeout(8500);
        connection.setRequestMethod("GET");
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "TSUYU-Android/1.0");
        try {
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
            if (stream == null) throw new IllegalStateException("HTTP " + status);
            String body;
            try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                body = output.toString(StandardCharsets.UTF_8.name());
            }
            if (status < 200 || status >= 300) {
                try { JSONObject json = new JSONObject(body); throw new IllegalStateException("HTTP " + status + ": " + json.optString("error", "")); }
                catch (org.json.JSONException ignored) { throw new IllegalStateException("HTTP " + status); }
            }
            return new JSONObject(body);
        } finally {
            connection.disconnect();
        }
    }

    private static String decodeToken(String token) {
        int mid = token.length() / 2;
        String tail = reverse(token.substring(0, mid));
        String head = reverse(token.substring(mid));
        return new String(Base64.decode(head, Base64.DEFAULT), StandardCharsets.UTF_8)
                + new String(Base64.decode(tail, Base64.DEFAULT), StandardCharsets.UTF_8);
    }

    private static String reverse(String value) { return new StringBuilder(value).reverse().toString(); }

    private static List<Title> group(JSONArray items) {
        LinkedHashMap<String, Bundle> grouped = new LinkedHashMap<>();
        if (items == null) return new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null || item.optString("link", "").trim().isEmpty() || !ALLOWED_TYPES.contains(item.optString("type"))) continue;
            String kp = first(item.optString("kinopoisk_id", ""), "");
            String imdb = first(item.optString("imdb_id", ""), "");
            String key = !kp.trim().isEmpty() ? "kp:" + kp : !imdb.trim().isEmpty() ? "imdb:" + imdb
                    : "t:" + item.optString("title", "").trim().toLowerCase(Locale.ROOT) + "|" + item.optInt("year", 0);
            Bundle bundle = grouped.get(key);
            if (bundle == null) {
                bundle = new Bundle(item);
                grouped.put(key, bundle);
            } else {
                bundle.variants.add(item);
                if (score(item) > score(bundle.main)) bundle.main = item;
            }
        }
        List<Title> out = new ArrayList<>();
        for (Map.Entry<String, Bundle> entry : grouped.entrySet()) out.add(toTitle(entry.getKey(), entry.getValue()));
        return out;
    }

    private static Title toTitle(String key, Bundle bundle) {
        JSONObject item = bundle.main;
        JSONObject material = item.optJSONObject("material_data");
        if (material == null) material = new JSONObject();
        Title title = new Title();
        title.id = item.optString("id", key);
        title.kpId = first(item.optString("kinopoisk_id", ""), "");
        title.imdbId = first(item.optString("imdb_id", ""), "");
        title.title = first(material.optString("title", ""), item.optString("title", "Без названия"));
        title.originalTitle = first(material.optString("title_en", ""), item.optString("title_orig", ""));
        title.year = material.optInt("year", item.optInt("year", 0));
        title.category = categoryFor(item.optString("type"), material.optJSONArray("countries"));
        String rawType = item.optString("type", "");
        title.mediaType = rawType.contains("serial") || "multi-part-film".equals(rawType) ? "series" : "film";
        title.quality = item.optString("quality", "");
        title.description = first(material.optString("description", ""), material.optString("anime_description", ""));
        title.poster = first(material.optString("poster_url", ""), material.optString("anime_poster_url", ""));
        JSONArray shots = item.optJSONArray("screenshots");
        title.backdrop = shots != null && shots.length() > 0 ? shots.optString(0) : title.poster;
        title.iframeUrl = absolute(item.optString("link", ""));
        title.backend = "kodik";
        title.rating = material.optDouble("kinopoisk_rating", 0);
        title.imdbRating = material.optDouble("imdb_rating", 0);
        if (material.has("minimal_age") && !material.isNull("minimal_age")) title.age = material.optString("minimal_age", "") + "+";
        title.episodesTotal = item.optInt("episodes_count", 0);
        title.seasonsCount = item.optInt("last_season", 0);
        readStrings(material.optJSONArray("countries"), title.countries);
        readStrings(material.optJSONArray("genres"), title.genres);
        for (JSONObject variant : bundle.variants) addVariant(title, variant);
        readSeasons(item.optJSONObject("seasons"), title);
        return title;
    }

    private static Cut toCut(JSONObject item) {
        String base = item.optString("link", "");
        if (base.trim().isEmpty()) return null;
        Cut cut = new Cut();
        JSONObject translation = item.optJSONObject("translation");
        cut.id = translation == null ? 0 : translation.optInt("id", 0);
        cut.title = translation == null ? "Оригинал" : translation.optString("title", "Оригинал");
        cut.type = translation == null ? "voice" : translation.optString("type", "voice");
        cut.quality = item.optString("quality", "");
        cut.url = absolute(base);
        cut.serial = item.optString("type", "").contains("serial") || "multi-part-film".equals(item.optString("type"));
        cut.seasonsCount = item.optInt("last_season", 0);
        cut.episodesCount = item.optInt("episodes_count", 0);
        readSeasons(item.optJSONObject("seasons"), cut);
        if (cut.serial && cut.seasons.isEmpty() && (cut.seasonsCount > 0 || cut.episodesCount > 0)) {
            int seasonCount = Math.max(1, cut.seasonsCount);
            int episodeCount = Math.max(1, item.optInt("last_episode", cut.episodesCount));
            for (int s = 1; s <= Math.min(seasonCount, 30); s++) {
                Title.Season season = new Title.Season();
                season.number = s;
                for (int e = 1; e <= Math.min(episodeCount, 100); e++) {
                    Title.Episode episode = new Title.Episode();
                    episode.season = s;
                    episode.number = e;
                    episode.url = episodeUrl(cut.url, s, e);
                    season.episodes.add(episode);
                }
                cut.seasons.add(season);
            }
        }
        return cut;
    }

    private static void readSeasons(JSONObject source, Title title) {
        if (source == null) return;
        java.util.Iterator<String> seasonKeys = source.keys();
        while (seasonKeys.hasNext()) {
            String key = seasonKeys.next();
            JSONObject rawSeason = source.optJSONObject(key);
            if (rawSeason == null) continue;
            Title.Season season = new Title.Season();
            try { season.number = Integer.parseInt(key); } catch (NumberFormatException ignored) { season.number = rawSeason.optInt("season", 1); }
            JSONArray episodes = rawSeason.optJSONArray("episodes");
            if (episodes == null) {
                JSONObject episodeMap = rawSeason.optJSONObject("episodes");
                if (episodeMap != null) {
                    java.util.Iterator<String> episodeKeys = episodeMap.keys();
                    while (episodeKeys.hasNext()) {
                        String episodeKey = episodeKeys.next();
                        season.episodes.add(parseEpisode(episodeKey, episodeMap.opt(episodeKey), season.number, title.iframeUrl));
                    }
                }
            } else {
                for (int i = 0; i < episodes.length(); i++) season.episodes.add(parseEpisode(String.valueOf(i + 1), episodes.opt(i), season.number, title.iframeUrl));
            }
            season.episodes.sort((a, b) -> Integer.compare(a.number, b.number));
            title.seasons.add(season);
        }
        title.seasons.sort((a, b) -> Integer.compare(a.number, b.number));
        if (title.seasonsCount == 0) title.seasonsCount = title.seasons.size();
    }

    private static void readSeasons(JSONObject source, Cut cut) {
        if (source == null) return;
        java.util.Iterator<String> keys = source.keys();
        while (keys.hasNext()) {
            String seasonKey = keys.next();
            JSONObject rawSeason = source.optJSONObject(seasonKey);
            if (rawSeason == null) continue;
            Title.Season season = new Title.Season();
            try { season.number = Integer.parseInt(seasonKey); } catch (NumberFormatException ignored) { season.number = 1; }
            JSONObject episodes = rawSeason.optJSONObject("episodes");
            if (episodes != null) {
                java.util.Iterator<String> epKeys = episodes.keys();
                while (epKeys.hasNext()) {
                    String epKey = epKeys.next();
                    season.episodes.add(parseEpisode(epKey, episodes.opt(epKey), season.number, cut.url));
                }
            } else {
                JSONArray episodeArray = rawSeason.optJSONArray("episodes");
                if (episodeArray != null) {
                    for (int i = 0; i < episodeArray.length(); i++) season.episodes.add(parseEpisode(String.valueOf(i + 1), episodeArray.opt(i), season.number, cut.url));
                }
            }
            season.episodes.sort((a, b) -> Integer.compare(a.number, b.number));
            cut.seasons.add(season);
        }
        cut.seasons.sort((a, b) -> Integer.compare(a.number, b.number));
    }

    private static Title.Episode parseEpisode(String rawNumber, Object value, int seasonNumber, String baseUrl) {
        Title.Episode episode = new Title.Episode();
        try { episode.number = Integer.parseInt(rawNumber); } catch (NumberFormatException ignored) { episode.number = 1; }
        episode.season = seasonNumber;
        if (value instanceof String) episode.url = (String) value;
        else if (value instanceof JSONObject) {
            JSONObject data = (JSONObject) value;
            episode.url = data.optString("link", "");
            episode.title = data.optString("title", data.optString("name", ""));
            JSONArray shots = data.optJSONArray("screenshots");
            if (shots != null && shots.length() > 0) episode.still = shots.optString(0);
        }
        if (episode.url == null || episode.url.trim().isEmpty()) episode.url = episodeUrl(baseUrl, seasonNumber, episode.number);
        else episode.url = absolute(episode.url);
        return episode;
    }

    private static void addVariant(Title title, JSONObject item) {
        JSONObject translation = item.optJSONObject("translation");
        int id = translation == null ? -1 : translation.optInt("id", -1);
        for (Title.Variant existing : title.variants) if (existing.id == id) return;
        Title.Variant v = new Title.Variant();
        v.id = id;
        v.title = translation == null ? "Оригинал" : translation.optString("title", "Оригинал");
        v.type = translation == null ? "voice" : translation.optString("type", "voice");
        v.quality = item.optString("quality", "");
        v.url = absolute(item.optString("link", ""));
        title.variants.add(v);
    }

    private static String categoryFor(String type, JSONArray countries) {
        String low = type == null ? "" : type.toLowerCase(Locale.ROOT);
        if (low.startsWith("anime")) return "anime";
        if (low.contains("movie") || low.contains("multi-part")) return "film";
        if (countries != null) {
            for (int i = 0; i < countries.length(); i++) {
                String country = countries.optString(i, "").toLowerCase(Locale.ROOT);
                if (country.contains("кор") || country.contains("япон") || country.contains("кита") || country.contains("тайван") || country.contains("тайланд")) return "dorama";
            }
        }
        return "series";
    }

    private static int score(JSONObject item) {
        JSONObject data = item.optJSONObject("material_data");
        if (data == null) return 0;
        int result = 0;
        if (!data.optString("poster_url", "").trim().isEmpty() || !data.optString("anime_poster_url", "").trim().isEmpty()) result += 4;
        if (!data.optString("description", "").trim().isEmpty()) result += 3;
        JSONArray shots = item.optJSONArray("screenshots");
        if (shots != null && shots.length() > 0) result += 2;
        if (data.optDouble("kinopoisk_rating", 0) > 0) result++;
        return result;
    }

    private static void readStrings(JSONArray array, List<String> into) {
        if (array == null) return;
        for (int i = 0; i < array.length(); i++) {
            String value = array.optString(i, "").trim();
            if (!value.isEmpty() && !into.contains(value)) into.add(value);
        }
    }

    private static String episodeUrl(String base, int season, int episode) {
        if (base == null || base.trim().isEmpty()) return "";
        String normalized = absolute(base);
        int hash = normalized.indexOf('#'); String fragment = hash < 0 ? "" : normalized.substring(hash); if (hash >= 0) normalized = normalized.substring(0, hash);
        int question = normalized.indexOf('?'); String path = question < 0 ? normalized : normalized.substring(0, question);
        String old = question < 0 ? "" : normalized.substring(question + 1); List<String> parts = new ArrayList<>();
        for (String part : old.split("&")) { String name = part.split("=", 2)[0]; if (!part.isEmpty() && !"season".equalsIgnoreCase(name) && !"episode".equalsIgnoreCase(name)) parts.add(part); }
        parts.add("season=" + season); parts.add("episode=" + episode); return path + "?" + android.text.TextUtils.join("&", parts) + fragment;
    }

    private static String absolute(String value) {
        if (value == null || value.trim().isEmpty()) return "";
        if (value.startsWith("//")) return "https:" + value;
        return value;
    }

    private static String first(String a, String b) {
        if (a != null && !a.trim().isEmpty() && !"null".equalsIgnoreCase(a.trim())) return a.trim();
        return b == null || "null".equalsIgnoreCase(b.trim()) ? "" : b.trim();
    }

    private static final class Bundle {
        JSONObject main;
        final List<JSONObject> variants = new ArrayList<>();
        Bundle(JSONObject initial) { main = initial; variants.add(initial); }
    }

    public static final class Page {
        public List<Title> items = new ArrayList<>();
        public String next = "";
        public int total;
    }

    public static final class Cut {
        public int id;
        public String title = "Оригинал";
        public String type = "voice";
        public String quality = "";
        public String url = "";
        public boolean serial;
        public int seasonsCount;
        public int episodesCount;
        public final List<Title.Season> seasons = new ArrayList<>();
    }
}
