package ru.kwmwslsls.tsuyu;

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
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Java port of Site 3's Kodik API client with token rotation, dynamic token fallback and caching. */
public final class KodikApi {
    private static final String API = "https://kodik-api.com";
    private static final String[] ENCODED_TOKENS = {
            "==QO0ADM3kTZmRTNiRDNjFDM==QOxkDMzQjZ4ADZ4YzNhZTN",
            "==QNyE2NzIjM4ETM3MmNklDM==gY5EzNxIzY0gjZ1kDZkFDN",
            "==wMjhDN5QzYkNjZyQmM2ETO==QYjZjYkRjNxMWZ3YTNidzN"
    };
    private static final Set<String> ALLOWED_TYPES = new HashSet<>(Arrays.asList(
            "foreign-serial", "foreign-movie", "multi-part-film",
            "russian-serial", "russian-movie",
            "anime-serial", "anime-movie", "cartoon-serial", "cartoon-movie"
    ));
    private static final Map<String, List<Cut>> CUTS_CACHE = new LinkedHashMap<String, List<Cut>>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, List<Cut>> eldest) {
            return size() > 160;
        }
    };
    private static volatile int tokenIndex;

    private KodikApi() { }

    public static List<Title> latestDramas() throws Exception {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("types", "foreign-serial");
        params.put("countries", "Корея Южная,Китай,Япония");
        params.put("sort", "updated_at");
        params.put("order", "desc");
        params.put("limit", "60");
        return group(request("list", params, true).optJSONArray("results"));
    }

    public static List<Title> category(String category) throws Exception {
        return category(category, "rating");
    }

    public static List<Title> category(String category, String sort) throws Exception {
        Map<String, String> params = new LinkedHashMap<>();
        String normalizedCategory = category == null ? "all" : category.toLowerCase(Locale.ROOT);
        params.put("types", typesForCategory(normalizedCategory));
        if ("film".equals(normalizedCategory)) params.put("camrip", "false");
        if ("dorama".equals(normalizedCategory)) {
            params.put("countries", "Корея Южная,Китай,Япония,Таиланд,Тайвань");
        }
        String kodikSort = "year".equals(sort) ? "year" : "popular".equals(sort) ? "updated_at" : "kinopoisk_rating";
        params.put("sort", kodikSort);
        params.put("order", "desc");
        params.put("limit", "60");
        return group(request("list", params, true).optJSONArray("results"));
    }

    static String typesForCategory(String category) {
        String value = category == null ? "all" : category.toLowerCase(Locale.ROOT);
        if ("anime".equals(value)) return "anime-serial,anime-movie";
        if ("film".equals(value)) return "foreign-movie,russian-movie,multi-part-film";
        if ("dorama".equals(value)) return "foreign-serial";
        if ("series".equals(value)) return "foreign-serial,russian-serial,cartoon-serial";
        return "foreign-serial,russian-serial,foreign-movie,russian-movie,multi-part-film,"
                + "anime-serial,anime-movie,cartoon-serial,cartoon-movie";
    }

    public static List<Title> search(String query) throws Exception {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("title", query == null ? "" : query.trim());
        params.put("limit", "50");
        return group(request("search", params, true).optJSONArray("results"));
    }

    public static List<Cut> fetchCuts(Title title) throws Exception {
        if (title == null) return Collections.emptyList();
        String cacheKey = title.stableKey();
        synchronized (CUTS_CACHE) {
            List<Cut> hit = CUTS_CACHE.get(cacheKey);
            if (hit != null) return hit;
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("with_episodes_data", "true");
        params.put("limit", "100");
        if (Title.isDigits(title.kpId)) {
            params.put("kinopoisk_id", title.kpId.trim());
        } else if (Title.hasValue(title.imdbId)) {
            params.put("imdb_id", title.imdbId.trim());
        } else {
            params.put("title", title.title);
            if (title.year > 0) params.put("year", String.valueOf(title.year));
        }
        JSONArray rows = request("search", params, true).optJSONArray("results");
        if ((rows == null || rows.length() == 0)) {
            rows = request("search", params, false).optJSONArray("results");
        }
        List<Cut> cuts = new ArrayList<>();
        if (rows != null) {
            for (int i = 0; i < rows.length(); i++) {
                JSONObject item = rows.optJSONObject(i);
                if (item == null || !ALLOWED_TYPES.contains(clean(item, "type"))) continue;
                Cut cut = toCut(item);
                if (cut != null) cuts.add(cut);
            }
        }
        cuts.sort((a, b) -> {
            if (a.type.equals(b.type)) return Integer.compare(a.id, b.id);
            return "voice".equals(a.type) ? -1 : 1;
        });
        synchronized (CUTS_CACHE) {
            if (!cuts.isEmpty()) CUTS_CACHE.put(cacheKey, cuts);
        }
        return cuts;
    }

    private static List<String> buildTokenCandidates() {
        List<String> tokens = new ArrayList<>();
        for (int attempt = 0; attempt < ENCODED_TOKENS.length; attempt++) {
            int idx = (tokenIndex + attempt) % ENCODED_TOKENS.length;
            try {
                String decoded = decodeToken(ENCODED_TOKENS[idx]);
                if (!decoded.isEmpty() && !tokens.contains(decoded)) tokens.add(decoded);
            } catch (Exception ignored) { }
        }
        return tokens;
    }

    private static JSONObject request(String path, Map<String, String> params, boolean notBlocked) throws Exception {
        List<String> tokens = buildTokenCandidates();
        Exception last = null;
        for (int i = 0; i < tokens.size(); i++) {
            try {
                JSONObject result = executeWithToken(path, params, tokens.get(i), notBlocked);
                String error = clean(result, "error");
                if (error.isEmpty()) {
                    tokenIndex = (tokenIndex + i) % ENCODED_TOKENS.length;
                    return result;
                }
                last = new IllegalStateException(error);
            } catch (Exception error) {
                last = error;
            }
        }
        // Dynamic fallback using Site 1's kodik-add.com public loader token
        String dynamicToken = DirectApis.fetchKodikPublicToken();
        if (dynamicToken != null && !tokens.contains(dynamicToken)) {
            try {
                JSONObject result = executeWithToken(path, params, dynamicToken, notBlocked);
                if (clean(result, "error").isEmpty()) return result;
            } catch (Exception error) {
                last = error;
            }
        }
        if (last != null) throw last;
        return new JSONObject();
    }

    private static JSONObject executeWithToken(String path, Map<String, String> params, String token, boolean notBlocked) throws Exception {
        LinkedHashMap<String, String> query = new LinkedHashMap<>();
        query.put("token", token);
        query.put("with_material_data", "true");
        if (notBlocked) query.put("not_blocked_for_me", "true");
        query.putAll(params);
        StringBuilder url = new StringBuilder(API).append('/').append(path).append('?');
        boolean first = true;
        for (Map.Entry<String, String> entry : query.entrySet()) {
            if (!first) url.append('&');
            first = false;
            url.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8.name()))
                    .append('=')
                    .append(URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8.name()));
        }
        return getJson(url.toString());
    }

    private static JSONObject getJson(String rawUrl) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(rawUrl).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(12000);
        connection.setRequestMethod("GET");
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", DirectApis.DESKTOP_UA);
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
            JSONObject json = new JSONObject(body);
            if (status < 200 || status >= 300) throw new IllegalStateException("HTTP " + status + ": " + clean(json, "error"));
            return json;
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

    private static String clean(JSONObject obj, String... keys) {
        if (obj == null) return "";
        for (String key : keys) {
            if (!obj.has(key) || obj.isNull(key)) continue;
            String val = obj.optString(key, "").trim();
            if (!val.isEmpty() && !"null".equalsIgnoreCase(val)) return val;
        }
        return "";
    }

    private static List<Title> group(JSONArray items) {
        LinkedHashMap<String, Bundle> grouped = new LinkedHashMap<>();
        if (items == null) return new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null || clean(item, "link").isEmpty() || !ALLOWED_TYPES.contains(clean(item, "type"))) continue;
            String kp = clean(item, "kinopoisk_id");
            String imdb = clean(item, "imdb_id");
            String key = Title.isDigits(kp) ? "kp:" + kp : !imdb.isEmpty() ? "imdb:" + imdb
                    : "t:" + clean(item, "title").toLowerCase(Locale.ROOT) + "|" + item.optInt("year", 0);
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
        title.id = clean(item, "id");
        if (title.id.isEmpty()) title.id = key;
        title.kpId = clean(item, "kinopoisk_id");
        title.imdbId = clean(item, "imdb_id");
        title.title = first(clean(material, "title"), clean(item, "title"));
        if (title.title.isEmpty()) title.title = "Без названия";
        title.originalTitle = first(clean(material, "title_en"), clean(item, "title_orig"));
        title.year = material.optInt("year", item.optInt("year", 0));
        title.category = categoryFor(clean(item, "type"), material.optJSONArray("countries"));
        title.quality = clean(item, "quality");
        title.description = first(clean(material, "description"), clean(material, "anime_description"));
        title.poster = absolute(first(clean(material, "poster_url"), clean(material, "anime_poster_url")));
        JSONArray shots = item.optJSONArray("screenshots");
        title.backdrop = shots != null && shots.length() > 0 && !shots.isNull(0)
                ? absolute(shots.optString(0, "")) : title.poster;
        if (title.backdrop.isEmpty()) title.backdrop = title.poster;
        title.iframeUrl = absolute(clean(item, "link"));
        title.backend = "kodik";
        title.rating = material.optDouble("kinopoisk_rating", 0);
        if (Double.isNaN(title.rating)) title.rating = 0;
        title.imdbRating = material.optDouble("imdb_rating", 0);
        if (Double.isNaN(title.imdbRating)) title.imdbRating = 0;
        title.episodesTotal = item.optInt("episodes_count", 0);
        title.seasonsCount = item.optInt("last_season", 0);
        readStrings(material.optJSONArray("countries"), title.countries);
        readStrings(material.optJSONArray("genres"), title.genres);
        for (JSONObject variant : bundle.variants) addVariant(title, variant);
        readSeasons(item.optJSONObject("seasons"), title);
        return title;
    }

    private static Cut toCut(JSONObject item) {
        String base = absolute(clean(item, "link"));
        if (base.isEmpty()) return null;
        Cut cut = new Cut();
        JSONObject translation = item.optJSONObject("translation");
        cut.id = translation == null ? 0 : translation.optInt("id", 0);
        String trTitle = clean(translation, "title");
        cut.title = trTitle.isEmpty() ? "Оригинал" : trTitle;
        String trType = clean(translation, "type");
        cut.type = trType.isEmpty() ? "voice" : trType;
        cut.quality = clean(item, "quality");
        cut.url = base;
        String type = clean(item, "type");
        cut.serial = type.contains("serial") || "multi-part-film".equals(type);
        cut.seasonsCount = item.optInt("last_season", 0);
        cut.episodesCount = item.optInt("episodes_count", 0);
        readSeasons(item.optJSONObject("seasons"), cut);
        if (cut.serial && cut.seasons.isEmpty() && (cut.seasonsCount > 0 || cut.episodesCount > 0)) {
            int seasonCount = Math.max(1, cut.seasonsCount);
            int episodeCount = Math.max(1, item.optInt("last_episode", cut.episodesCount));
            for (int s = 1; s <= Math.min(seasonCount, 30); s++) {
                Title.Season season = new Title.Season();
                season.number = s;
                for (int e = 1; e <= Math.min(episodeCount, 120); e++) {
                    Title.Episode episode = new Title.Episode();
                    episode.season = s;
                    episode.number = e;
                    episode.url = DirectApis.buildEmbedUrl(cut.url, "kodik", true, s, e);
                    season.episodes.add(episode);
                }
                cut.seasons.add(season);
            }
        }
        return cut;
    }

    private static void readSeasons(JSONObject source, Title title) {
        if (source == null) return;
        Iterator<String> seasonKeys = source.keys();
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
                    Iterator<String> episodeKeys = episodeMap.keys();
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
        Iterator<String> keys = source.keys();
        while (keys.hasNext()) {
            String seasonKey = keys.next();
            JSONObject rawSeason = source.optJSONObject(seasonKey);
            if (rawSeason == null) continue;
            Title.Season season = new Title.Season();
            try { season.number = Integer.parseInt(seasonKey); } catch (NumberFormatException ignored) { season.number = 1; }
            JSONObject episodes = rawSeason.optJSONObject("episodes");
            if (episodes != null) {
                Iterator<String> epKeys = episodes.keys();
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
            episode.url = clean(data, "link");
            episode.title = clean(data, "title", "name");
            JSONArray shots = data.optJSONArray("screenshots");
            if (shots != null && shots.length() > 0 && !shots.isNull(0)) episode.still = absolute(shots.optString(0, ""));
        }
        if (episode.url == null || episode.url.trim().isEmpty()) {
            episode.url = DirectApis.buildEmbedUrl(baseUrl, "kodik", true, seasonNumber, episode.number);
        } else {
            episode.url = absolute(episode.url);
        }
        return episode;
    }

    private static void addVariant(Title title, JSONObject item) {
        JSONObject translation = item.optJSONObject("translation");
        int id = translation == null ? -1 : translation.optInt("id", -1);
        for (Title.Variant existing : title.variants) if (existing.id == id && "kodik".equals(existing.source)) return;
        Title.Variant v = new Title.Variant();
        v.id = id;
        v.source = "kodik";
        String trTitle = clean(translation, "title");
        v.title = "Kodik · " + (trTitle.isEmpty() ? "Оригинал" : trTitle);
        String trType = clean(translation, "type");
        v.type = trType.isEmpty() ? "voice" : trType;
        v.quality = clean(item, "quality");
        v.url = absolute(clean(item, "link"));
        v.regionHint = "global";
        if (!v.url.isEmpty()) title.variants.add(v);
    }

    private static String categoryFor(String type, JSONArray countries) {
        String low = type == null ? "" : type.toLowerCase(Locale.ROOT);
        if (low.startsWith("anime")) return "anime";
        if (low.contains("movie") || low.contains("multi-part")) return "film";
        if (countries != null) {
            for (int i = 0; i < countries.length(); i++) {
                String country = countries.isNull(i) ? "" : countries.optString(i, "").toLowerCase(Locale.ROOT);
                if (country.contains("кор") || country.contains("япон") || country.contains("кита") || country.contains("тайван") || country.contains("таиланд")) return "dorama";
            }
        }
        return "series";
    }

    private static int score(JSONObject item) {
        JSONObject data = item.optJSONObject("material_data");
        if (data == null) return 0;
        int result = 0;
        if (!clean(data, "poster_url", "anime_poster_url").isEmpty()) result += 4;
        if (!clean(data, "description").isEmpty()) result += 3;
        JSONArray shots = item.optJSONArray("screenshots");
        if (shots != null && shots.length() > 0) result += 2;
        if (data.optDouble("kinopoisk_rating", 0) > 0) result++;
        return result;
    }

    private static void readStrings(JSONArray array, List<String> into) {
        if (array == null) return;
        for (int i = 0; i < array.length(); i++) {
            if (array.isNull(i)) continue;
            String value = array.optString(i, "").trim();
            if (!value.isEmpty() && !"null".equalsIgnoreCase(value) && !into.contains(value)) into.add(value);
        }
    }

    private static String absolute(String value) {
        if (value == null) return "";
        String t = value.trim();
        if (t.isEmpty() || "null".equalsIgnoreCase(t)) return "";
        if (t.startsWith("//")) return "https:" + t;
        return t;
    }

    private static String first(String a, String b) {
        return a != null && !a.trim().isEmpty() && !"null".equalsIgnoreCase(a.trim()) ? a.trim()
                : b == null || "null".equalsIgnoreCase(b.trim()) ? "" : b.trim();
    }

    private static final class Bundle {
        JSONObject main;
        final List<JSONObject> variants = new ArrayList<>();
        Bundle(JSONObject initial) { main = initial; variants.add(initial); }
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
