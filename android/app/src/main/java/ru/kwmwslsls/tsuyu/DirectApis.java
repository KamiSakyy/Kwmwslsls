package ru.kwmwslsls.tsuyu;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Direct upstream API integration combining all three supplied site archives:
 *  - Site 1 (balancers.ts): Kinobox/PlayCDN, Kodik public loader + get-player, Collaps mirror,
 *    Veoveo/Alloha/Turbo resolution, IMDb suggest + TVMaze episodes, health probes.
 *  - Site 2 (collaps.ts): Collaps (api.bhcesh.me) catalog/search/details, Collaps atomics mirror,
 *    Alloha (api.alloha.tv) direct backup resolver.
 *  - Site 3 (kodik.ts): KodikApi (kodik-api.com) with token rotation + dynamic loader fallback.
 *
 * Pure-Java URL/ordering helpers stay free of android.* and org.json so JVM unit tests run directly.
 */
public final class DirectApis {
    public static final String DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    public static final String MOBILE_CHROME_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";

    private static final String[] AGGREGATOR_HOSTS = {
            "https://playcdnfb.top",
            "https://fbphdplay.top"
    };
    private static final String COLLAPS_API_BASE = "https://api.bhcesh.me";
    private static final String COLLAPS_TOKEN = "4c250f7ac0a8c8a658c789186b9a58a5";
    private static final String COLLAPS_EMBED_PRIMARY = "https://api.datavex.ws";
    private static final String COLLAPS_EMBED_MIRROR = "https://api.kinogram.best";
    private static final String COLLAPS_EMBED_ATOMICS = "https://api.atomics.ws";

    private static final String ALLOHA_API_BASE = "https://api.alloha.tv";
    private static final String ALLOHA_TOKEN = "04941a9a3ca3ac16e2b4327347bbc1";

    private static final String KODIK_LOADER_URL = "https://kodik-add.com/add-players.min.js";
    private static final String KODIK_PLAYER_API = "https://v1.kod-api.com/get-player";
    private static final String IMDB_SUGGEST_BASE = "https://v3.sg.media-imdb.com/suggestion/x/";
    private static final String TVMAZE_BASE = "https://api.tvmaze.com";

    private static final String[] ALLOWED_IFRAME_HOSTS = {
            "api.datavex.ws",
            "datavex.ws",
            "api.kinogram.best",
            "kinogram.best",
            "api.atomics.ws",
            "atomics.ws",
            "api.nextembed.ws",
            "nextembed.ws",
            "kurolesya.link",
            "theatre.stravers.live",
            "obrut.show",
            "kodikplayer.com",
            "kodik.info",
            "kodik.biz",
            "kodik.cc",
            "aniqit.com",
            "lumex.space",
            "p.lumex.space",
            "vibix.org",
            "newplayjj.com",
            "alloeclub.com",
            "kinobot.top"
    };

    private static final Set<String> CIS_TIMEZONES = new HashSet<>(Arrays.asList(
            "Europe/Moscow", "Europe/Minsk", "Europe/Kiev", "Europe/Kyiv",
            "Europe/Samara", "Europe/Kaliningrad", "Europe/Volgograd", "Europe/Saratov",
            "Europe/Astrakhan", "Europe/Ulyanovsk", "Europe/Kirov", "Europe/Simferopol",
            "Europe/Chisinau", "Asia/Yekaterinburg", "Asia/Omsk", "Asia/Novosibirsk",
            "Asia/Barnaul", "Asia/Tomsk", "Asia/Novokuznetsk", "Asia/Krasnoyarsk",
            "Asia/Irkutsk", "Asia/Chita", "Asia/Yakutsk", "Asia/Vladivostok",
            "Asia/Magadan", "Asia/Sakhalin", "Asia/Kamchatka", "Asia/Anadyr",
            "Asia/Almaty", "Asia/Qyzylorda", "Asia/Qostanay", "Asia/Aqtobe",
            "Asia/Aqtau", "Asia/Atyrau", "Asia/Oral", "Asia/Tashkent",
            "Asia/Samarkand", "Asia/Bishkek", "Asia/Dushanbe", "Asia/Ashgabat",
            "Asia/Baku", "Asia/Yerevan", "Asia/Tbilisi"
    ));

    private static final String[] ASIAN_KEYWORDS = {
            "корея", "япония", "китай", "тайвань", "таиланд", "гонконг"
    };

    private static final Pattern KODIK_TOKEN_PATTERN = Pattern.compile("\"([a-z0-9]{32})\"");
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("<[^>]+>");
    private static final Pattern MULTI_SPACE_PATTERN = Pattern.compile("\\s+");
    private static final Pattern YANDEX_SIZE_PATTERN = Pattern.compile("/\\d+x\\d+$");

    private static final int CACHE_LIMIT = 400;
    private static final Map<String, CacheEntry> CACHE = new LinkedHashMap<String, CacheEntry>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, CacheEntry> eldest) {
            return size() > CACHE_LIMIT;
        }
    };

    private static volatile OkHttpClient client;
    private static volatile OkHttpClient noRedirectClient;
    private static volatile ExecutorService pool;

    private DirectApis() { }

    // ------------------------------------------------------------ Pure-Java helpers (unit-tested)

    public static boolean isAllowedIframeUrl(String raw) {
        String normalized = normalizeHttps(raw);
        if (normalized.isEmpty()) return false;
        try {
            URI uri = new URI(normalized);
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            String host = uri.getHost();
            if (host == null || host.isEmpty()) return false;
            String lower = host.toLowerCase(Locale.ROOT);
            for (String allowed : ALLOWED_IFRAME_HOSTS) {
                if (lower.equals(allowed) || lower.endsWith("." + allowed)) return true;
            }
            return false;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static String normalizeHttps(String raw) {
        if (raw == null) return "";
        String value = raw.trim().replace("\\/", "/");
        if (value.isEmpty() || "null".equalsIgnoreCase(value)) return "";
        if (value.startsWith("//")) value = "https:" + value;
        if (!value.startsWith("https://")) return "";
        try {
            URI uri = new URI(value);
            if (uri.getHost() == null || uri.getHost().isEmpty() || uri.getUserInfo() != null) return "";
            return value;
        } catch (Exception ignored) {
            return "";
        }
    }

    public static String optimizeYandexImage(String url, boolean cover) {
        if (url == null) return "";
        String trimmed = url.trim();
        if (trimmed.isEmpty() || "null".equalsIgnoreCase(trimmed)) return "";
        if (trimmed.contains("svc.cdn.yandex.net/get-ott/") && trimmed.endsWith("/orig")) {
            return trimmed.substring(0, trimmed.length() - 5) + (cover ? "/1920x1080" : "/600x900");
        }
        return trimmed;
    }

    public static String yandexOriginalFallback(String url) {
        if (url == null || !url.contains("svc.cdn.yandex.net/get-ott/")) return "";
        if (YANDEX_SIZE_PATTERN.matcher(url).find()) {
            return YANDEX_SIZE_PATTERN.matcher(url).replaceFirst("/orig");
        }
        return "";
    }

    public static String stripHtml(String input) {
        if (input == null || input.isEmpty()) return "";
        String noTags = HTML_TAG_PATTERN.matcher(input).replaceAll(" ");
        return MULTI_SPACE_PATTERN.matcher(noTags).replaceAll(" ").trim();
    }

    public static boolean isCisTimezone(String tzId, String langTag) {
        if (tzId != null && !tzId.trim().isEmpty()) {
            return CIS_TIMEZONES.contains(tzId.trim());
        }
        return false;
    }

    public static boolean isLikelyCisDevice() {
        try {
            return isCisTimezone(TimeZone.getDefault().getID(), Locale.getDefault().toLanguageTag());
        } catch (Exception ignored) {
            return false;
        }
    }

    public static String sourceIdFromUrl(String rawUrl, String fallback) {
        String fb = fallback == null ? "" : fallback.trim().toLowerCase(Locale.ROOT);
        if (!fb.isEmpty() && !"voice".equals(fb) && !"subtitles".equals(fb) && !"source".equals(fb)) return fb;
        String host = hostOf(rawUrl);
        if (host.contains("datavex") || host.contains("nextembed")) return "collaps";
        if (host.contains("kinogram")) return "collaps-mirror";
        if (host.contains("atomics")) return "collaps-atomics";
        if (host.contains("kodik") || host.contains("aniqit")) return "kodik";
        if (host.contains("kurolesya") || host.contains("veoveo")) return "veoveo";
        if (host.contains("alloha") || host.contains("alloeclub") || host.contains("newplayjj") || host.contains("sansa.")) return "alloha";
        if (host.contains("obrut") || host.contains("theatre.stravers")) return "turbo";
        if (host.contains("lumex")) return "lumex";
        if (host.contains("vibix")) return "vibix";
        return fb.isEmpty() ? "other" : fb;
    }

    public static String balancerLabel(String id) {
        if (id == null) return "Источник";
        switch (id.toLowerCase(Locale.ROOT)) {
            case "auto": return "Авто (умный)";
            case "collaps": return "Collaps HD";
            case "collaps-mirror": return "Collaps #2";
            case "collaps-atomics": return "Collaps #3";
            case "veoveo": return "Veoveo";
            case "kodik": return "Kodik";
            case "alloha": return "Alloha";
            case "turbo": return "Turbo";
            case "lumex": return "Lumex";
            case "vibix": return "Vibix";
            default:
                if (id.isEmpty()) return "Источник";
                return Character.toUpperCase(id.charAt(0)) + id.substring(1);
        }
    }

    public static String buildEmbedUrl(String baseUrl, String balancerId, boolean isSeries, int season, int episode) {
        String normalized = normalizeHttps(baseUrl);
        if (normalized.isEmpty()) return "";
        // A direct manifest/file is already episode-specific; appending player iframe parameters
        // can corrupt signed CDN URLs and break native Media3 playback.
        if (StreamUrl.isDirect(normalized) || !isSeries || season <= 0 || episode <= 0) return normalized;
        String id = sourceIdFromUrl(normalized, balancerId);
        try {
            URI uri = new URI(normalized);
            StringBuilder query = new StringBuilder();
            String rawQuery = uri.getRawQuery();
            if (rawQuery != null && !rawQuery.isEmpty()) {
                for (String pair : rawQuery.split("&")) {
                    if (pair.isEmpty()) continue;
                    int eq = pair.indexOf('=');
                    String key = (eq >= 0 ? pair.substring(0, eq) : pair).toLowerCase(Locale.ROOT);
                    if ("season".equals(key) || "episode".equals(key) || "s".equals(key) || "e".equals(key)) continue;
                    if (query.length() > 0) query.append('&');
                    query.append(pair);
                }
            }
            if (query.length() > 0) query.append('&');
            if ("veoveo".equals(id)) {
                query.append("s=").append(season).append("&e=").append(episode);
            } else {
                query.append("season=").append(season).append("&episode=").append(episode);
            }
            StringBuilder out = new StringBuilder();
            out.append("https://").append(uri.getRawAuthority());
            String path = uri.getRawPath();
            out.append(path == null || path.isEmpty() ? "/" : path);
            out.append('?').append(query);
            if (uri.getRawFragment() != null && !uri.getRawFragment().isEmpty()) {
                out.append('#').append(uri.getRawFragment());
            }
            return out.toString();
        } catch (Exception ignored) {
            String stripped = normalized.split("[?&](?:season|episode|s|e)=", 2)[0];
            String join = stripped.contains("?") ? "&" : "?";
            if ("veoveo".equals(id)) return stripped + join + "s=" + season + "&e=" + episode;
            return stripped + join + "season=" + season + "&episode=" + episode;
        }
    }

    public static List<String> balancerOrder(String preferred, String category, boolean cis) {
        String pref = preferred == null ? "auto" : preferred.trim().toLowerCase(Locale.ROOT);
        String cat = category == null ? "series" : category.trim().toLowerCase(Locale.ROOT);
        boolean asianOrAnime = "dorama".equals(cat) || "anime".equals(cat);
        List<String> base;
        if (asianOrAnime) {
            base = cis
                    ? Arrays.asList("kodik", "collaps", "veoveo", "alloha", "turbo", "collaps-mirror", "collaps-atomics", "lumex", "vibix")
                    : Arrays.asList("kodik", "veoveo", "collaps", "alloha", "turbo", "collaps-mirror", "collaps-atomics", "lumex", "vibix");
        } else {
            base = cis
                    ? Arrays.asList("collaps", "veoveo", "kodik", "alloha", "turbo", "collaps-mirror", "collaps-atomics", "lumex", "vibix")
                    : Arrays.asList("veoveo", "kodik", "collaps", "alloha", "turbo", "collaps-mirror", "collaps-atomics", "lumex", "vibix");
        }
        List<String> out = new ArrayList<>(base);
        if (!"auto".equals(pref) && !pref.isEmpty()) {
            out.remove(pref);
            out.add(0, pref);
        }
        return out;
    }

    public static String rootDomain(String rawUrl) {
        String host = hostOf(rawUrl);
        if (host.isEmpty()) return "";
        String[] parts = host.split("\\.");
        if (parts.length <= 2) return host;
        return parts[parts.length - 2] + "." + parts[parts.length - 1];
    }

    private static String hostOf(String rawUrl) {
        String normalized = normalizeHttps(rawUrl);
        if (normalized.isEmpty()) return "";
        try {
            String h = new URI(normalized).getHost();
            return h == null ? "" : h.toLowerCase(Locale.ROOT);
        } catch (Exception ignored) {
            return "";
        }
    }

    // ------------------------------------------------------------ Shared HTTP / Pool / Cache

    private static OkHttpClient http() {
        if (client == null) {
            synchronized (DirectApis.class) {
                if (client == null) {
                    client = new OkHttpClient.Builder()
                            .connectTimeout(6, TimeUnit.SECONDS)
                            .readTimeout(9, TimeUnit.SECONDS)
                            .callTimeout(11, TimeUnit.SECONDS)
                            .followRedirects(true)
                            .followSslRedirects(true)
                            .build();
                }
            }
        }
        return client;
    }

    private static OkHttpClient httpNoRedirect() {
        if (noRedirectClient == null) {
            synchronized (DirectApis.class) {
                if (noRedirectClient == null) {
                    noRedirectClient = http().newBuilder()
                            .followRedirects(false)
                            .followSslRedirects(false)
                            .build();
                }
            }
        }
        return noRedirectClient;
    }

    private static ExecutorService executor() {
        if (pool == null) {
            synchronized (DirectApis.class) {
                if (pool == null) {
                    pool = Executors.newFixedThreadPool(8, r -> {
                        Thread t = new Thread(r, "tsuyu-api");
                        t.setDaemon(true);
                        return t;
                    });
                }
            }
        }
        return pool;
    }

    private static <T> Future<T> submit(Callable<T> task) {
        return executor().submit(task);
    }

    private static <T> T await(Future<T> future, long timeoutMs, T fallback) {
        if (future == null) return fallback;
        try {
            T value = future.get(timeoutMs, TimeUnit.MILLISECONDS);
            return value == null ? fallback : value;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            future.cancel(true);
            return fallback;
        } catch (Exception ignored) {
            future.cancel(true);
            return fallback;
        }
    }

    private static <T> T awaitUntil(Future<T> future, long deadlineMs, T fallback) {
        return await(future, Math.max(1L, deadlineMs - System.currentTimeMillis()), fallback);
    }

    @SuppressWarnings("unchecked")
    private static <T> T cached(String key) {
        synchronized (CACHE) {
            CacheEntry entry = CACHE.get(key);
            if (entry == null) return null;
            if (System.currentTimeMillis() > entry.expiresAt) {
                CACHE.remove(key);
                return null;
            }
            return (T) entry.value;
        }
    }

    private static void putCache(String key, Object value, long ttlMs) {
        if (value == null) return;
        synchronized (CACHE) {
            CACHE.put(key, new CacheEntry(value, System.currentTimeMillis() + ttlMs));
        }
    }

    private static String fetchText(String url, int timeoutMs) {
        try {
            OkHttpClient c = timeoutMs == 9000 ? http() : http().newBuilder()
                    .connectTimeout(Math.min(timeoutMs, 6000), TimeUnit.MILLISECONDS)
                    .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .callTimeout(timeoutMs + 1500L, TimeUnit.MILLISECONDS)
                    .build();
            Request req = new Request.Builder()
                    .url(url)
                    .header("User-Agent", DESKTOP_UA)
                    .header("Accept", "application/json, text/plain, */*")
                    .build();
            try (Response res = c.newCall(req).execute()) {
                if (!res.isSuccessful()) return null;
                ResponseBody body = res.body();
                if (body == null) return null;
                return body.string();
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private static JSONObject fetchJsonObject(String url, int timeoutMs) {
        String text = fetchText(url, timeoutMs);
        if (text == null || text.trim().isEmpty()) return null;
        try {
            return new JSONObject(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static JSONArray fetchJsonArray(String url, int timeoutMs) {
        String text = fetchText(url, timeoutMs);
        if (text == null || text.trim().isEmpty()) return null;
        try {
            return new JSONArray(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String enc(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8.name());
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String clean(JSONObject obj, String... keys) {
        if (obj == null) return "";
        for (String key : keys) {
            if (!obj.has(key) || obj.isNull(key)) continue;
            String val = obj.optString(key, "").trim();
            if (!val.isEmpty() && !"null".equalsIgnoreCase(val) && !"undefined".equalsIgnoreCase(val)) return val;
        }
        return "";
    }

    private static double parseDouble(Object value) {
        if (value == null || value == JSONObject.NULL) return 0;
        if (value instanceof Number) {
            double d = ((Number) value).doubleValue();
            return Double.isFinite(d) && d > 0 ? Math.round(d * 10.0) / 10.0 : 0;
        }
        try {
            double d = Double.parseDouble(String.valueOf(value).trim());
            return Double.isFinite(d) && d > 0 ? Math.round(d * 10.0) / 10.0 : 0;
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static List<String> toStringList(Object raw, int limit) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw == JSONObject.NULL) return out;
        if (raw instanceof JSONArray) {
            JSONArray arr = (JSONArray) raw;
            for (int i = 0; i < arr.length() && out.size() < limit; i++) {
                if (arr.isNull(i)) continue;
                Object item = arr.opt(i);
                String s = item instanceof JSONObject ? clean((JSONObject) item, "name", "title")
                        : String.valueOf(item).trim();
                if (!s.isEmpty() && !"null".equalsIgnoreCase(s) && !out.contains(s)) out.add(s);
            }
        } else if (raw instanceof JSONObject) {
            JSONObject obj = (JSONObject) raw;
            Iterator<String> keys = obj.keys();
            while (keys.hasNext() && out.size() < limit) {
                Object item = obj.opt(keys.next());
                String s = item == null || item == JSONObject.NULL ? "" : String.valueOf(item).trim();
                if (!s.isEmpty() && !"null".equalsIgnoreCase(s) && !out.contains(s)) out.add(s);
            }
        }
        return out;
    }

    private static boolean hasAsianCountry(List<String> countries) {
        for (String c : countries) {
            String low = c.toLowerCase(Locale.ROOT);
            for (String kw : ASIAN_KEYWORDS) if (low.contains(kw)) return true;
        }
        return false;
    }

    private static boolean hasGenre(List<String> genres, String keyword) {
        for (String g : genres) if (g.toLowerCase(Locale.ROOT).contains(keyword)) return true;
        return false;
    }

    // ------------------------------------------------------------ Site 1: Kinobox / PlayCDN

    public static List<Title> searchKinobox(String query) {
        String trimmed = query == null ? "" : query.trim();
        if (trimmed.length() < 2) return Collections.emptyList();
        String cacheKey = "kb:search:" + trimmed.toLowerCase(Locale.ROOT);
        List<Title> hit = cached(cacheKey);
        if (hit != null) return hit;

        for (String host : AGGREGATOR_HOSTS) {
            JSONObject data = fetchJsonObject(host + "/api/movies/search?query=" + enc(trimmed), 6000);
            JSONObject inner = data == null ? null : data.optJSONObject("data");
            JSONArray items = inner == null ? null : inner.optJSONArray("items");
            if (items != null && items.length() > 0) {
                List<Title> out = new ArrayList<>();
                for (int i = 0; i < items.length() && out.size() < 24; i++) {
                    Title t = mapKinoboxMovie(items.optJSONObject(i));
                    if (t != null) out.add(t);
                }
                if (!out.isEmpty()) {
                    putCache(cacheKey, out, 10 * 60 * 1000L);
                    return out;
                }
            }
        }
        return Collections.emptyList();
    }

    public static Title fetchKinoboxDetails(String kpId) {
        if (!Title.isDigits(kpId)) return null;
        String cleanKp = kpId.trim();
        String cacheKey = "kb:movie:" + cleanKp;
        Title hit = cached(cacheKey);
        if (hit != null) return hit;

        for (String host : AGGREGATOR_HOSTS) {
            JSONObject data = fetchJsonObject(host + "/api/movies/" + cleanKp, 6000);
            JSONObject inner = data == null ? null : data.optJSONObject("data");
            JSONObject movie = inner == null ? null : inner.optJSONObject("movie");
            Title t = mapKinoboxMovie(movie);
            if (t != null) {
                putCache(cacheKey, t, 30 * 60 * 1000L);
                return t;
            }
        }
        return null;
    }

    private static Title mapKinoboxMovie(JSONObject raw) {
        if (raw == null) return null;
        int kp = raw.optInt("id", 0);
        if (kp <= 0) return null;
        JSONObject titleObj = raw.optJSONObject("title");
        String ru = clean(titleObj, "russian", "original");
        if (ru.isEmpty()) return null;
        Title t = new Title();
        t.id = String.valueOf(kp);
        t.kpId = String.valueOf(kp);
        t.backend = "kinobox";
        t.title = ru;
        t.originalTitle = clean(titleObj, "original");
        t.year = raw.optInt("year", 0);
        List<String> countries = toStringList(raw.opt("countries"), 8);
        List<String> genres = toStringList(raw.opt("genres"), 10);
        t.countries.addAll(countries);
        t.genres.addAll(genres);
        String rawType = clean(raw, "type").toLowerCase(Locale.ROOT);
        boolean isSeries = rawType.contains("series") || rawType.contains("tv") || "serial".equals(rawType);
        if (hasGenre(genres, "аниме")) t.category = "anime";
        else if (isSeries && hasAsianCountry(countries) && !hasGenre(genres, "мультфильм")) t.category = "dorama";
        else if (isSeries) t.category = "series";
        else t.category = "film";
        JSONObject rating = raw.optJSONObject("rating");
        if (rating != null) {
            JSONObject kpObj = rating.optJSONObject("kinopoisk");
            if (kpObj != null) {
                t.rating = parseDouble(kpObj.opt("value"));
                t.likesCount = kpObj.optInt("count", 0);
            }
            JSONObject imdbObj = rating.optJSONObject("imdb");
            if (imdbObj != null) t.imdbRating = parseDouble(imdbObj.opt("value"));
        }
        JSONObject restriction = raw.optJSONObject("restriction");
        if (restriction != null) {
            String digits = clean(restriction, "age").replaceAll("[^0-9]", "");
            if (!digits.isEmpty()) t.age = digits + "+";
        }
        JSONObject gallery = raw.optJSONObject("gallery");
        if (gallery != null) {
            t.poster = optimizeYandexImage(clean(gallery, "posterUrl"), false);
            t.backdrop = optimizeYandexImage(clean(gallery, "coverUrl"), true);
        }
        if (t.poster.isEmpty()) t.poster = "https://st.kp.yandex.net/images/film_big/" + kp + ".jpg";
        if (t.backdrop.isEmpty()) t.backdrop = t.poster;
        t.description = clean(raw, "description", "synopsis");
        t.quality = "FHD 1080p";
        t.iframeUrl = COLLAPS_EMBED_PRIMARY + "/embed/kp/" + kp;
        return t;
    }

    public static List<Title.Variant> resolveKinoboxPlayers(String kpId, boolean isSeries, int season, int episode) {
        if (!Title.isDigits(kpId)) return Collections.emptyList();
        String cleanKp = kpId.trim();
        String cacheKey = "kb:players:" + cleanKp;
        List<Title.Variant> rawCached = cached(cacheKey);
        if (rawCached == null) {
            JSONArray entries = null;
            for (String host : AGGREGATOR_HOSTS) {
                JSONObject res = fetchJsonObject(host + "/api/players?kinopoisk=" + cleanKp, 6000);
                JSONArray data = res == null ? null : res.optJSONArray("data");
                if (data != null && data.length() > 0) {
                    entries = data;
                    break;
                }
            }
            rawCached = new ArrayList<>();
            if (entries != null) {
                int nextId = 1;
                Set<String> seen = new HashSet<>();
                for (int i = 0; i < entries.length(); i++) {
                    JSONObject entry = entries.optJSONObject(i);
                    if (entry == null) continue;
                    String rawType = clean(entry, "type");
                    String typeLower = rawType.toLowerCase(Locale.ROOT);
                    String baseIframe = normalizeHttps(clean(entry, "iframeUrl"));
                    if (baseIframe.isEmpty() || !isAllowedIframeUrl(baseIframe)) continue;
                    String sourceId = typeLower.isEmpty() ? sourceIdFromUrl(baseIframe, "other") : typeLower;
                    String sourceLabel = balancerLabel(sourceId);
                    String region = ("veoveo".equals(sourceId) || "kodik".equals(sourceId)) ? "global" : "cis";

                    JSONArray translations = entry.optJSONArray("translations");
                    boolean addedAny = false;
                    if (translations != null) {
                        for (int j = 0; j < translations.length(); j++) {
                            JSONObject tr = translations.optJSONObject(j);
                            if (tr == null) continue;
                            String tUrl = normalizeHttps(clean(tr, "iframeUrl"));
                            if (tUrl.isEmpty()) tUrl = baseIframe;
                            if (!isAllowedIframeUrl(tUrl)) continue;
                            String name = cleanTranslationName(clean(tr, "name"), j);
                            String quality = clean(tr, "quality");
                            String key = sourceId + "::" + tUrl;
                            // For Collaps/Veoveo/Turbo where all translations share the exact same iframeUrl,
                            // keep only one clean entry (user switches audio inside the player).
                            if ("alloha".equals(sourceId)) key = sourceId + "::" + name.toLowerCase(Locale.ROOT) + "::" + tUrl;
                            if (seen.contains(key)) continue;
                            seen.add(key);
                            Title.Variant v = new Title.Variant();
                            v.id = nextId++;
                            v.source = sourceId;
                            v.title = "alloha".equals(sourceId) ? sourceLabel + " · " + name : sourceLabel;
                            v.quality = quality.isEmpty() ? ("collaps".equals(sourceId) ? "FHD 1080p" : "HD") : quality;
                            v.type = "source";
                            v.url = tUrl;
                            v.regionHint = region;
                            rawCached.add(v);
                            addedAny = true;
                        }
                    }
                    if (!addedAny && seen.add(sourceId + "::" + baseIframe)) {
                        Title.Variant v = new Title.Variant();
                        v.id = nextId++;
                        v.source = sourceId;
                        v.title = sourceLabel;
                        v.quality = "collaps".equals(sourceId) ? "FHD 1080p" : "HD";
                        v.type = "source";
                        v.url = baseIframe;
                        v.regionHint = region;
                        rawCached.add(v);
                    }
                }
            }
            putCache(cacheKey, rawCached, rawCached.isEmpty() ? 90 * 1000L : 8 * 60 * 1000L);
        }

        List<Title.Variant> result = new ArrayList<>(rawCached.size());
        for (Title.Variant base : rawCached) {
            Title.Variant copy = new Title.Variant();
            copy.id = base.id;
            copy.source = base.source;
            copy.title = base.title;
            copy.type = base.type;
            copy.quality = base.quality;
            copy.regionHint = base.regionHint;
            copy.url = buildEmbedUrl(base.url, base.source, isSeries, season, episode);
            result.add(copy);
        }
        return result;
    }

    private static String cleanTranslationName(String raw, int idx) {
        if (raw == null || raw.trim().isEmpty()) return idx == 0 ? "Основная озвучка" : "Дорожка " + (idx + 1);
        return raw.replaceAll("(?i)\\.AAC$", "").replaceAll("\\s+\\.", ".").trim();
    }

    // ------------------------------------------------------------ Site 1: Kodik loader + get-player

    public static String fetchKodikPublicToken() {
        String hit = cached("kodik:public-token");
        if (hit != null) return hit;
        String text = fetchText(KODIK_LOADER_URL, 5000);
        if (text != null) {
            Matcher m = KODIK_TOKEN_PATTERN.matcher(text);
            if (m.find()) {
                String token = m.group(1);
                putCache("kodik:public-token", token, 6 * 60 * 60 * 1000L);
                return token;
            }
        }
        return null;
    }

    public static Title.Variant resolveKodikGetPlayer(String kpId, String imdbId, boolean isSeries, int season, int episode) {
        if (!Title.isDigits(kpId) && !Title.hasValue(imdbId)) return null;
        String cacheKey = "kodik:gp:" + (kpId == null ? "" : kpId) + ":" + (imdbId == null ? "" : imdbId);
        Title.Variant cachedVariant = cached(cacheKey);
        if (cachedVariant == null) {
            String token = fetchKodikPublicToken();
            if (token == null) return null;
            StringBuilder url = new StringBuilder(KODIK_PLAYER_API).append("?token=").append(enc(token));
            if (Title.isDigits(kpId)) url.append("&kinopoiskID=").append(enc(kpId.trim()));
            if (Title.hasValue(imdbId)) url.append("&imdbID=").append(enc(imdbId.trim()));
            JSONObject data = fetchJsonObject(url.toString(), 5000);
            if (data != null && data.optBoolean("found", false)) {
                String link = normalizeHttps(clean(data, "link"));
                if (!link.isEmpty()) {
                    String tr = clean(data, "translation");
                    String quality = clean(data, "quality");
                    cachedVariant = new Title.Variant();
                    cachedVariant.source = "kodik";
                    cachedVariant.title = tr.isEmpty() ? "Kodik · Все озвучки" : "Kodik · " + tr;
                    cachedVariant.quality = quality.isEmpty() ? "HD 720p" : quality;
                    cachedVariant.type = "source";
                    cachedVariant.url = link;
                    cachedVariant.regionHint = "global";
                    putCache(cacheKey, cachedVariant, 15 * 60 * 1000L);
                }
            }
        }
        if (cachedVariant == null) return null;
        Title.Variant copy = new Title.Variant();
        copy.source = cachedVariant.source;
        copy.title = cachedVariant.title;
        copy.quality = cachedVariant.quality;
        copy.type = cachedVariant.type;
        copy.regionHint = cachedVariant.regionHint;
        copy.url = buildEmbedUrl(cachedVariant.url, "kodik", isSeries, season, episode);
        return copy;
    }

    // ------------------------------------------------------------ Site 1: IMDb + TVMaze episodes

    public static String lookupImdbId(String query, int year) {
        String cleanQuery = query == null ? "" : query.trim();
        if (cleanQuery.length() < 2) return "";
        String cacheKey = "imdb:" + cleanQuery.toLowerCase(Locale.ROOT) + ":" + year;
        String hit = cached(cacheKey);
        if (hit != null) return hit;
        JSONObject data = fetchJsonObject(IMDB_SUGGEST_BASE + enc(cleanQuery) + ".json", 4500);
        JSONArray list = data == null ? null : data.optJSONArray("d");
        if (list == null) return "";
        String fallback = "";
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item == null) continue;
            String id = clean(item, "id");
            if (!id.startsWith("tt")) continue;
            if (fallback.isEmpty()) fallback = id;
            int y = item.optInt("y", 0);
            if (year <= 0 || y <= 0 || Math.abs(y - year) <= 1) {
                putCache(cacheKey, id, 24 * 60 * 60 * 1000L);
                return id;
            }
        }
        if (!fallback.isEmpty()) putCache(cacheKey, fallback, 24 * 60 * 60 * 1000L);
        return fallback;
    }

    public static List<Title.Season> fetchTvMazeEpisodes(String titleOrig, String titleRu, int year, String imdbId) {
        String query = Title.hasValue(titleOrig) ? titleOrig.trim() : (titleRu == null ? "" : titleRu.trim());
        String resolvedImdb = Title.hasValue(imdbId) ? imdbId.trim() : lookupImdbId(query, year);
        String cacheKey = "tvmaze:" + resolvedImdb + ":" + query.toLowerCase(Locale.ROOT) + ":" + year;
        List<Title.Season> hit = cached(cacheKey);
        if (hit != null) return hit;

        int showId = 0;
        if (!resolvedImdb.isEmpty()) {
            JSONObject show = fetchJsonObject(TVMAZE_BASE + "/lookup/shows?imdb=" + enc(resolvedImdb), 4500);
            if (show != null) showId = show.optInt("id", 0);
        }
        if (showId <= 0 && !query.isEmpty()) {
            JSONArray search = fetchJsonArray(TVMAZE_BASE + "/search/shows?q=" + enc(query), 4500);
            if (search != null && search.length() > 0) {
                JSONObject picked = null;
                for (int i = 0; i < search.length(); i++) {
                    JSONObject row = search.optJSONObject(i);
                    JSONObject show = row == null ? null : row.optJSONObject("show");
                    if (show == null) continue;
                    String premiered = clean(show, "premiered");
                    if (year > 0 && premiered.length() >= 4) {
                        try {
                            if (Math.abs(Integer.parseInt(premiered.substring(0, 4)) - year) <= 1) {
                                picked = show;
                                break;
                            }
                        } catch (NumberFormatException ignored) { }
                    } else if (picked == null) {
                        picked = show;
                    }
                }
                if (picked == null && search.optJSONObject(0) != null) picked = search.optJSONObject(0).optJSONObject("show");
                if (picked != null) showId = picked.optInt("id", 0);
            }
        }
        if (showId <= 0) return Collections.emptyList();

        JSONArray rawEps = fetchJsonArray(TVMAZE_BASE + "/shows/" + showId + "/episodes", 5000);
        if (rawEps == null || rawEps.length() == 0) return Collections.emptyList();

        Map<Integer, Title.Season> grouped = new LinkedHashMap<>();
        for (int i = 0; i < rawEps.length(); i++) {
            JSONObject e = rawEps.optJSONObject(i);
            if (e == null) continue;
            int sNo = e.optInt("season", 0);
            int eNo = e.optInt("number", 0);
            if (sNo <= 0 || eNo <= 0) continue;
            Title.Season season = grouped.get(sNo);
            if (season == null) {
                season = new Title.Season();
                season.number = sNo;
                season.title = "Сезон " + sNo;
                grouped.put(sNo, season);
            }
            Title.Episode ep = new Title.Episode();
            ep.season = sNo;
            ep.number = eNo;
            ep.title = clean(e, "name");
            if (ep.title.isEmpty()) ep.title = "Серия " + eNo;
            JSONObject img = e.optJSONObject("image");
            if (img != null) ep.still = normalizeHttps(clean(img, "medium", "original"));
            season.episodes.add(ep);
        }
        List<Title.Season> out = new ArrayList<>(grouped.values());
        out.sort(Comparator.comparingInt(s -> s.number));
        for (Title.Season s : out) s.episodes.sort(Comparator.comparingInt(e -> e.number));
        putCache(cacheKey, out, 24 * 60 * 60 * 1000L);
        return out;
    }

    // ------------------------------------------------------------ Site 2: Collaps (api.bhcesh.me)

    public static List<Title> listCollaps(String category, String sort, int limit) {
        String cat = category == null ? "all" : category.toLowerCase(Locale.ROOT);
        String srt = sort == null ? "rating" : sort.toLowerCase(Locale.ROOT);
        String cacheKey = "col:list:" + cat + ":" + srt + ":" + limit;
        List<Title> hit = cached(cacheKey);
        if (hit != null) return hit;

        StringBuilder url = new StringBuilder(COLLAPS_API_BASE)
                .append("/list?token=").append(COLLAPS_TOKEN)
                .append("&limit=").append(Math.min(Math.max(limit, 1), 30));
        if ("film".equals(cat) || "movie".equals(cat)) url.append("&types=film");
        else if ("series".equals(cat) || "dorama".equals(cat)) url.append("&types=serial");
        if ("year".equals(srt)) url.append("&sort=year");
        else if ("rating".equals(srt)) url.append("&sort=rating");
        else url.append("&sort=updated");

        JSONObject data = fetchJsonObject(url.toString(), 8000);
        JSONArray results = data == null ? null : data.optJSONArray("results");
        List<Title> out = new ArrayList<>();
        if (results != null) {
            for (int i = 0; i < results.length(); i++) {
                Title t = normalizeCollapsFranchise(results.optJSONObject(i));
                if (t != null) out.add(t);
            }
        }
        if (!out.isEmpty()) putCache(cacheKey, out, 5 * 60 * 1000L);
        return out;
    }

    public static List<Title> searchCollaps(String query, int limit) {
        String trimmed = query == null ? "" : query.trim();
        if (trimmed.length() < 2) return Collections.emptyList();
        String cacheKey = "col:search:" + trimmed.toLowerCase(Locale.ROOT);
        List<Title> hit = cached(cacheKey);
        if (hit != null) return hit;

        String url = COLLAPS_API_BASE + "/list?token=" + COLLAPS_TOKEN
                + "&name=" + enc(trimmed)
                + "&limit=" + Math.min(Math.max(limit, 1), 30);
        JSONObject data = fetchJsonObject(url, 8000);
        JSONArray results = data == null ? null : data.optJSONArray("results");
        List<Title> out = new ArrayList<>();
        if (results != null) {
            for (int i = 0; i < results.length(); i++) {
                Title t = normalizeCollapsFranchise(results.optJSONObject(i));
                if (t != null) out.add(t);
            }
        }
        putCache(cacheKey, out, out.isEmpty() ? 60 * 1000L : 5 * 60 * 1000L);
        return out;
    }

    public static Title fetchCollapsDetails(int collapsId, String kpId) {
        int id = collapsId;
        if (id > 0) {
            Title hit = cached("col:detail:" + id);
            if (hit != null) return hit;
        }
        if (id <= 0 && Title.isDigits(kpId)) {
            Title kpHit = cached("col:kp:" + kpId.trim());
            if (kpHit != null) return kpHit;
            JSONObject byKp = fetchJsonObject(
                    COLLAPS_API_BASE + "/list?token=" + COLLAPS_TOKEN + "&kinopoisk_id=" + kpId.trim() + "&limit=1", 7000);
            JSONArray results = byKp == null ? null : byKp.optJSONArray("results");
            if (results != null && results.length() > 0) {
                Title found = normalizeCollapsFranchise(results.optJSONObject(0));
                if (found != null) {
                    id = found.collapsId;
                    if (!found.seasons.isEmpty()) {
                        putCache("col:kp:" + kpId.trim(), found, 20 * 60 * 1000L);
                        putCache("col:detail:" + id, found, 20 * 60 * 1000L);
                        return found;
                    }
                }
            }
        }
        if (id <= 0) return null;
        JSONObject raw = fetchJsonObject(
                COLLAPS_API_BASE + "/franchise/details?token=" + COLLAPS_TOKEN + "&id=" + id, 8000);
        Title detail = normalizeCollapsFranchise(raw);
        if (detail != null) {
            putCache("col:detail:" + id, detail, 20 * 60 * 1000L);
            if (Title.isDigits(detail.kpId)) putCache("col:kp:" + detail.kpId, detail, 20 * 60 * 1000L);
        }
        return detail;
    }

    private static Title normalizeCollapsFranchise(JSONObject raw) {
        if (raw == null) return null;
        int collapsId = raw.optInt("id", 0);
        String name = clean(raw, "name");
        String kp = clean(raw, "kinopoisk_id");
        String poster = normalizeHttps(clean(raw, "poster"));
        if (poster.isEmpty() && Title.isDigits(kp)) poster = "https://st.kp.yandex.net/images/film_big/" + kp + ".jpg";
        if (collapsId <= 0 || name.isEmpty()) return null;

        Title t = new Title();
        t.id = String.valueOf(collapsId);
        t.collapsId = collapsId;
        t.kpId = clean(raw, "kinopoisk_id");
        t.imdbId = clean(raw, "imdb_id");
        t.backend = "collaps";
        t.title = name;
        t.originalTitle = clean(raw, "name_eng", "origin_name");
        t.year = raw.optInt("year", 0);
        List<String> countries = toStringList(raw.opt("country"), 8);
        List<String> genres = toStringList(raw.opt("genre"), 10);
        t.countries.addAll(countries);
        t.genres.addAll(genres);
        String typeRaw = clean(raw, "type").toLowerCase(Locale.ROOT);
        boolean isSeries = typeRaw.contains("ser");
        if (hasGenre(genres, "аниме")) t.category = "anime";
        else if (!isSeries) t.category = "film";
        else if (hasAsianCountry(countries) || hasGenre(genres, "дорам")) t.category = "dorama";
        else t.category = "series";

        t.quality = clean(raw, "quality");
        if (t.quality.isEmpty()) t.quality = "FHD (1080p)";
        t.age = clean(raw, "age");
        if (t.age.isEmpty()) t.age = "16+";
        t.rating = parseDouble(raw.opt("kinopoisk"));
        t.imdbRating = parseDouble(raw.opt("imdb"));
        t.description = clean(raw, "description");
        t.poster = poster;
        t.backdrop = poster;
        String baseIframe = normalizeHttps(clean(raw, "iframe_url"));
        if (baseIframe.isEmpty()) baseIframe = COLLAPS_EMBED_PRIMARY + "/embed/movie/" + collapsId;
        int qIdx = baseIframe.indexOf('?');
        if (qIdx >= 0) baseIframe = baseIframe.substring(0, qIdx);
        t.iframeUrl = baseIframe;

        t.voices.addAll(toStringList(raw.opt("voiceActing"), 24));
        t.subtitles.addAll(toStringList(raw.opt("subtitle"), 12));

        JSONArray seasonsRaw = raw.optJSONArray("seasons");
        if (seasonsRaw != null) {
            int totalEps = 0;
            for (int i = 0; i < seasonsRaw.length(); i++) {
                JSONObject sObj = seasonsRaw.optJSONObject(i);
                if (sObj == null) continue;
                int sNum = sObj.optInt("season", 0);
                if (sNum <= 0) continue;
                Title.Season season = new Title.Season();
                season.number = sNum;
                season.title = "Сезон " + sNum;
                JSONArray epsRaw = sObj.optJSONArray("episodes");
                if (epsRaw != null) {
                    for (int j = 0; j < epsRaw.length(); j++) {
                        JSONObject eObj = epsRaw.optJSONObject(j);
                        if (eObj == null) continue;
                        int eNum = eObj.optInt("episode", 0);
                        if (eNum <= 0) continue;
                        Title.Episode ep = new Title.Episode();
                        ep.season = sNum;
                        ep.number = eNum;
                        ep.title = clean(eObj, "name");
                        if (ep.title.isEmpty()) ep.title = "Серия " + eNum;
                        String epUrl = normalizeHttps(clean(eObj, "iframe_url"));
                        ep.url = buildEmbedUrl(epUrl.isEmpty() ? baseIframe : epUrl, "collaps", true, sNum, eNum);
                        season.episodes.add(ep);
                    }
                }
                season.episodes.sort(Comparator.comparingInt(e -> e.number));
                totalEps += season.episodes.size();
                t.seasons.add(season);
            }
            t.seasons.sort(Comparator.comparingInt(s -> s.number));
            t.seasonsCount = t.seasons.size();
            t.episodesTotal = totalEps;
        }
        return t;
    }

    // ------------------------------------------------------------ Site 2: Alloha (api.alloha.tv)

    public static List<Title.Variant> resolveAllohaPlayer(String kpId, boolean isSeries, int season, int episode) {
        if (!Title.isDigits(kpId)) return Collections.emptyList();
        String cleanKp = kpId.trim();
        String cacheKey = "alloha:raw:" + cleanKp;
        JSONObject data = cached(cacheKey);
        if (data == null) {
            String url = ALLOHA_API_BASE + "/?token=" + ALLOHA_TOKEN + "&kp=" + cleanKp;
            JSONObject json = fetchJsonObject(url, 7000);
            if (json != null && "success".equals(clean(json, "status")) && json.optJSONObject("data") != null) {
                data = json.optJSONObject("data");
                putCache(cacheKey, data, 15 * 60 * 1000L);
            } else {
                putCache(cacheKey, new JSONObject(), 2 * 60 * 1000L);
                return Collections.emptyList();
            }
        }
        if (data.length() == 0) return Collections.emptyList();

        List<Title.Variant> out = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();
        String mainIframe = normalizeHttps(clean(data, "iframe"));

        if (isSeries && season > 0 && episode > 0) {
            JSONObject seasonsObj = data.optJSONObject("seasons");
            JSONObject seasonObj = seasonsObj == null ? null : seasonsObj.optJSONObject(String.valueOf(season));
            JSONObject episodesObj = seasonObj == null ? null : seasonObj.optJSONObject("episodes");
            JSONObject episodeObj = episodesObj == null ? null : episodesObj.optJSONObject(String.valueOf(episode));
            if (episodeObj != null) {
                appendAllohaDirectStreams(out, seenUrls, configWithoutPlayerChild(episodeObj, "translation"), 1,
                        "Сезон " + season + " · серия " + episode);
            }
            JSONObject trMap = episodeObj == null ? null : episodeObj.optJSONObject("translation");
            if (trMap != null) {
                Iterator<String> keys = trMap.keys();
                int translationIndex = 1;
                while (keys.hasNext()) {
                    JSONObject tr = trMap.optJSONObject(keys.next());
                    if (tr == null) continue;
                    String name = clean(tr, "translation", "name");
                    if (name.isEmpty()) name = "Озвучка " + translationIndex;
                    appendAllohaDirectStreams(out, seenUrls, tr.toString(), nextAllohaVariantId(out),
                            "Сезон " + season + " · серия " + episode + " · " + name);
                    String iframe = normalizeHttps(clean(tr, "iframe"));
                    if (iframe.isEmpty() || !seenUrls.add(iframe)) { translationIndex++; continue; }
                    String quality = clean(tr, "quality");
                    Title.Variant v = new Title.Variant();
                    v.id = nextAllohaVariantId(out);
                    v.source = "alloha";
                    v.title = "Alloha · " + name;
                    v.quality = quality.isEmpty() ? "HD" : quality;
                    v.type = "source";
                    v.url = iframe;
                    v.regionHint = "cis";
                    out.add(v);
                    translationIndex++;
                }
            } else if (seasonObj != null) {
                String sIframe = normalizeHttps(clean(seasonObj, "iframe"));
                if (!sIframe.isEmpty()) mainIframe = buildEmbedUrl(sIframe, "alloha", true, season, episode);
            }
        } else {
            appendAllohaDirectStreams(out, seenUrls, configWithoutPlayerChild(data, "translation_iframe"), 1, "");
            JSONObject trMap = data.optJSONObject("translation_iframe");
            if (trMap != null) {
                Iterator<String> keys = trMap.keys();
                int translationIndex = 1;
                while (keys.hasNext()) {
                    JSONObject tr = trMap.optJSONObject(keys.next());
                    if (tr == null) continue;
                    String name = clean(tr, "name", "translation");
                    if (name.isEmpty()) name = "Озвучка " + translationIndex;
                    appendAllohaDirectStreams(out, seenUrls, tr.toString(), nextAllohaVariantId(out), name);
                    String iframe = normalizeHttps(clean(tr, "iframe"));
                    if (iframe.isEmpty() || !seenUrls.add(iframe)) { translationIndex++; continue; }
                    String quality = clean(tr, "quality");
                    Title.Variant v = new Title.Variant();
                    v.id = nextAllohaVariantId(out);
                    v.source = "alloha";
                    v.title = "Alloha · " + name;
                    v.quality = quality.isEmpty() ? "HD" : quality;
                    v.type = "source";
                    v.url = iframe;
                    v.regionHint = "cis";
                    out.add(v);
                    translationIndex++;
                }
            }
        }

        boolean hasEmbedFallback = false;
        for (Title.Variant variant : out) {
            if (!StreamUrl.isDirect(variant.url)) { hasEmbedFallback = true; break; }
        }
        if (!hasEmbedFallback && !mainIframe.isEmpty() && seenUrls.add(mainIframe)) {
            Title.Variant v = new Title.Variant();
            v.id = nextAllohaVariantId(out);
            v.source = "alloha";
            v.title = "Alloha";
            v.quality = "HD";
            v.type = "source";
            v.url = buildEmbedUrl(mainIframe, "alloha", isSeries, season, episode);
            v.regionHint = "cis";
            out.add(v);
        }
        return out;
    }

    private static String configWithoutPlayerChild(JSONObject config, String childKey) {
        if (config == null) return "";
        try {
            JSONObject copy = new JSONObject(config.toString());
            copy.remove(childKey);
            return copy.toString();
        } catch (Exception ignored) {
            return config.toString();
        }
    }

    private static int nextAllohaVariantId(List<Title.Variant> variants) {
        int next = 1;
        if (variants == null) return next;
        for (Title.Variant variant : variants) {
            if (variant != null && variant.id >= next) next = variant.id + 1;
        }
        return next;
    }

    private static void appendAllohaDirectStreams(List<Title.Variant> target, Set<String> seenUrls,
                                                   String config, int firstId, String episodeLabel) {
        for (PlayerConfigParser.Source source : PlayerConfigParser.parse(config, "alloha", firstId)) {
            if (source.url.isEmpty() || !seenUrls.add(source.url)) continue;
            Title.Variant variant = new Title.Variant();
            variant.id = source.id;
            variant.source = "alloha";
            String quality = source.quality.isEmpty() ? "" : " · " + source.quality;
            String episode = episodeLabel == null || episodeLabel.isEmpty() ? "" : " · " + episodeLabel;
            variant.title = "Alloha" + episode + quality + " · прямой поток";
            variant.quality = source.quality;
            variant.type = "direct";
            variant.url = source.url;
            variant.regionHint = "cis";
            target.add(variant);
        }
    }

    // ------------------------------------------------------------ Unified 3-site orchestrators

    public static List<Title> fetchCatalog(String category, String sort) {
        String cat = category == null ? "all" : category.toLowerCase(Locale.ROOT);
        Future<List<Title>> collapsFuture = submit(() ->
                "anime".equals(cat) ? Collections.<Title>emptyList() : listCollaps(cat, sort, 30));
        Future<List<Title>> kodikFuture = submit(() -> {
            try { return KodikApi.category(cat, sort); }
            catch (Exception ignored) { return Collections.<Title>emptyList(); }
        });
        Future<List<Title>> animeFuture = "all".equals(cat) ? submit(() -> {
            try { return KodikApi.category("anime", sort); }
            catch (Exception ignored) { return Collections.<Title>emptyList(); }
        }) : null;
        long deadlineMs = System.currentTimeMillis() + 8500L;
        List<Title> collaps = awaitUntil(collapsFuture, deadlineMs, Collections.emptyList());
        List<Title> kodik = awaitUntil(kodikFuture, deadlineMs, Collections.emptyList());
        List<Title> anime = awaitUntil(animeFuture, deadlineMs, Collections.emptyList());
        if ("dorama".equals(cat) || "anime".equals(cat)) return mergeTitles(kodik, collaps, anime);
        return mergeTitles(collaps, kodik, anime);
    }

    public static List<Title> searchAll(String query) {
        String q = query == null ? "" : query.trim();
        if (q.length() < 2) return Collections.emptyList();
        Future<List<Title>> kbFuture = submit(() -> searchKinobox(q));
        Future<List<Title>> colFuture = submit(() -> searchCollaps(q, 18));
        Future<List<Title>> kodikFuture = submit(() -> {
            try { return KodikApi.search(q); }
            catch (Exception ignored) { return Collections.<Title>emptyList(); }
        });
        List<Title> kb = await(kbFuture, 7500, Collections.emptyList());
        List<Title> col = await(colFuture, 8000, Collections.emptyList());
        List<Title> kodik = await(kodikFuture, 8000, Collections.emptyList());

        List<Title> merged = mergeTitles(col, kb, kodik);
        String ql = q.toLowerCase(Locale.ROOT);
        merged.sort((a, b) -> {
            int sa = matchScore(a, ql);
            int sb = matchScore(b, ql);
            if (sa != sb) return Integer.compare(sb, sa);
            return Double.compare(b.rating, a.rating);
        });
        return merged;
    }

    private static int matchScore(Title t, String ql) {
        String ru = t.title == null ? "" : t.title.toLowerCase(Locale.ROOT);
        String orig = t.originalTitle == null ? "" : t.originalTitle.toLowerCase(Locale.ROOT);
        if (ru.equals(ql) || orig.equals(ql)) return 300;
        if (ru.startsWith(ql) || orig.startsWith(ql)) return 200;
        if (ru.contains(ql) || orig.contains(ql)) return 100;
        return 0;
    }

    public static final class PlayerBundle {
        public final List<Title.Variant> variants = new ArrayList<>();
        public final List<KodikApi.Cut> kodikCuts = new ArrayList<>();
    }

    public static PlayerBundle resolveAllPlayers(Title title, int season, int episode, String preferredBalancer) {
        PlayerBundle bundle = new PlayerBundle();
        if (title == null) return bundle;
        boolean isSeries = title.isSeries();
        int s = isSeries ? Math.max(1, season) : 0;
        int e = isSeries ? Math.max(1, episode) : 0;
        String kpId = Title.isDigits(title.kpId) ? title.kpId.trim() : "";
        String imdbId = Title.hasValue(title.imdbId) ? title.imdbId.trim() : "";
        int collapsId = title.collapsId > 0 ? title.collapsId : Title.inferCollapsId(title.iframeUrl, title.id, title.backend);

        Future<List<Title.Variant>> kbFuture = submit(() -> resolveKinoboxPlayers(kpId, isSeries, s, e));
        Future<List<Title.Variant>> allohaFuture = submit(() -> resolveAllohaPlayer(kpId, isSeries, s, e));
        Future<Title.Variant> kodikGpFuture = submit(() -> resolveKodikGetPlayer(kpId, imdbId, isSeries, s, e));
        Future<List<KodikApi.Cut>> kodikCutsFuture = submit(() -> {
            try { return KodikApi.fetchCuts(title); }
            catch (Exception ignored) { return Collections.<KodikApi.Cut>emptyList(); }
        });

        List<Title.Variant> kb = await(kbFuture, 6500, Collections.emptyList());
        List<Title.Variant> alloha = await(allohaFuture, 6500, Collections.emptyList());
        Title.Variant kodikGp = await(kodikGpFuture, 5000, null);
        List<KodikApi.Cut> kodikCuts = await(kodikCutsFuture, 6500, Collections.emptyList());

        bundle.kodikCuts.addAll(kodikCuts);

        Map<String, Title.Variant> byUrl = new LinkedHashMap<>();
        boolean hasCollapsPrimary = false;
        boolean hasCollapsMirror = false;
        boolean hasCollapsAtomics = false;

        for (Title.Variant v : kb) {
            if ("collaps".equals(v.source)) hasCollapsPrimary = true;
            if ("collaps-mirror".equals(v.source)) hasCollapsMirror = true;
            if ("collaps-atomics".equals(v.source)) hasCollapsAtomics = true;
            putVariant(byUrl, v);
        }

        // Direct Collaps primary & mirrors (Site 1 kinogram.best + Site 2 atomics.ws & datavex.ws)
        if (!hasCollapsPrimary) {
            String primary = collapsId > 0
                    ? COLLAPS_EMBED_PRIMARY + "/embed/movie/" + collapsId
                    : !kpId.isEmpty() ? COLLAPS_EMBED_PRIMARY + "/embed/kp/" + kpId : "";
            if (!primary.isEmpty()) {
                Title.Variant v = new Title.Variant();
                v.source = "collaps";
                v.title = "Collaps HD";
                v.quality = "FHD 1080p";
                v.regionHint = "cis";
                v.url = buildEmbedUrl(primary, "collaps", isSeries, s, e);
                putVariant(byUrl, v);
            }
        }
        if (!hasCollapsMirror) {
            String mirror = !kpId.isEmpty()
                    ? COLLAPS_EMBED_MIRROR + "/embed/kp/" + kpId
                    : collapsId > 0 ? COLLAPS_EMBED_MIRROR + "/embed/movie/" + collapsId : "";
            if (!mirror.isEmpty()) {
                Title.Variant v = new Title.Variant();
                v.source = "collaps-mirror";
                v.title = "Collaps #2 (kinogram)";
                v.quality = "FHD 1080p";
                v.regionHint = "cis";
                v.url = buildEmbedUrl(mirror, "collaps-mirror", isSeries, s, e);
                putVariant(byUrl, v);
            }
        }
        if (!hasCollapsAtomics) {
            String atomics = collapsId > 0
                    ? COLLAPS_EMBED_ATOMICS + "/embed/movie/" + collapsId
                    : !kpId.isEmpty() ? COLLAPS_EMBED_ATOMICS + "/embed/kp/" + kpId : "";
            if (!atomics.isEmpty()) {
                Title.Variant v = new Title.Variant();
                v.source = "collaps-atomics";
                v.title = "Collaps #3 (atomics)";
                v.quality = "FHD 1080p";
                v.regionHint = "cis";
                v.url = buildEmbedUrl(atomics, "collaps-atomics", isSeries, s, e);
                putVariant(byUrl, v);
            }
        }

        // Site 2 direct Alloha backup (often has exact per-episode translations)
        for (Title.Variant v : alloha) putVariant(byUrl, v);

        // Site 3 Kodik cuts (add top entry per cut URL for the active episode)
        for (KodikApi.Cut cut : kodikCuts) {
            String cutUrl = kodikEpisodeUrl(cut, isSeries, s, e);
            if (cutUrl.isEmpty()) continue;
            Title.Variant v = new Title.Variant();
            v.id = cut.id;
            v.source = "kodik";
            v.title = "Kodik · " + cut.title;
            v.quality = cut.quality.isEmpty() ? "HD 720p" : cut.quality;
            v.type = cut.type;
            v.regionHint = "global";
            v.url = cutUrl;
            putVariant(byUrl, v);
        }

        // Site 1 Kodik get-player fallback (in case KodikApi cuts were empty)
        if (kodikGp != null) putVariant(byUrl, kodikGp);

        // Keep any existing title.iframeUrl if not yet represented
        if (Title.hasValue(title.iframeUrl)) {
            String src = sourceIdFromUrl(title.iframeUrl, "collaps");
            String url = buildEmbedUrl(title.iframeUrl, src, isSeries, s, e);
            if (!url.isEmpty() && !byUrl.containsKey(url)) {
                Title.Variant v = new Title.Variant();
                v.source = src;
                v.title = balancerLabel(src);
                v.quality = title.quality.isEmpty() ? "HD" : title.quality;
                v.url = url;
                putVariant(byUrl, v);
            }
        }

        List<Title.Variant> sorted = new ArrayList<>(byUrl.values());
        List<String> order = balancerOrder(preferredBalancer, title.category, isLikelyCisDevice());
        sorted.sort((a, b) -> {
            int ia = order.indexOf(sourceIdFromUrl(a.url, a.source));
            int ib = order.indexOf(sourceIdFromUrl(b.url, b.source));
            if (ia < 0) ia = 99;
            if (ib < 0) ib = 99;
            return Integer.compare(ia, ib);
        });
        bundle.variants.addAll(sorted);
        return bundle;
    }

    public static String kodikEpisodeUrl(KodikApi.Cut cut, boolean isSeries, int season, int episode) {
        if (cut == null) return "";
        if (isSeries && !cut.seasons.isEmpty() && season > 0 && episode > 0) {
            for (Title.Season s : cut.seasons) {
                if (s.number != season) continue;
                for (Title.Episode e : s.episodes) {
                    if (e.number == episode && Title.hasValue(e.url)) return normalizeHttps(e.url);
                }
            }
        }
        return buildEmbedUrl(cut.url, "kodik", isSeries, season, episode);
    }

    private static void putVariant(Map<String, Title.Variant> byUrl, Title.Variant v) {
        if (v == null) return;
        String url = normalizeHttps(v.url);
        if (url.isEmpty()) return;
        v.url = url;
        if (!Title.hasValue(v.source)) v.source = sourceIdFromUrl(url, "other");
        if (!byUrl.containsKey(url)) byUrl.put(url, v);
    }

    public static final class DetailBundle {
        public Title title;
        public final List<KodikApi.Cut> kodikCuts = new ArrayList<>();
        public final List<Title.Variant> variants = new ArrayList<>();
    }

    public static DetailBundle enrichDetails(Title base, int season, int episode, String preferredBalancer) {
        DetailBundle out = new DetailBundle();
        Title merged = base == null ? new Title() : Title.fromJson(base.toJson());
        if (merged.collapsId <= 0) merged.collapsId = Title.inferCollapsId(merged.iframeUrl, merged.id, merged.backend);
        final Title playerSnapshot = Title.fromJson(merged.toJson());

        final int cid = merged.collapsId;
        final String kp = Title.isDigits(merged.kpId) ? merged.kpId.trim() : "";

        Future<Title> colFuture = submit(() -> (cid > 0 || !kp.isEmpty()) ? fetchCollapsDetails(cid, kp) : null);
        Future<Title> kbFuture = submit(() -> !kp.isEmpty() ? fetchKinoboxDetails(kp) : null);
        Future<PlayerBundle> playersFuture = submit(() -> resolveAllPlayers(playerSnapshot, season, episode, preferredBalancer));

        Title col = await(colFuture, 7500, null);
        Title kb = await(kbFuture, 6500, null);
        if (col != null) copyInto(col, merged, true);
        if (kb != null) copyInto(kb, merged, false);

        // If series still has no full seasons (or fewer episodes than episodesTotal), fetch TVMaze metadata
        boolean needsEpisodes = merged.isSeries()
                && (merged.seasons.isEmpty() || (merged.episodesTotal > merged.totalLoadedEpisodes() + 2));
        if (needsEpisodes) {
            List<Title.Season> tvSeasons = await(submit(() ->
                    fetchTvMazeEpisodes(merged.originalTitle, merged.title, merged.year, merged.imdbId)), 5500, Collections.emptyList());
            if (!tvSeasons.isEmpty()) {
                int tvTotal = 0;
                for (Title.Season s : tvSeasons) tvTotal += s.episodes.size();
                if (merged.seasons.isEmpty() || tvTotal > merged.totalLoadedEpisodes()) {
                    merged.seasons.clear();
                    merged.seasons.addAll(tvSeasons);
                    merged.seasonsCount = tvSeasons.size();
                    merged.episodesTotal = Math.max(merged.episodesTotal, tvTotal);
                } else {
                    // Enrich existing seasons with TVMaze stills/titles
                    Map<String, Title.Episode> lookup = new LinkedHashMap<>();
                    for (Title.Season s : tvSeasons) {
                        for (Title.Episode ep : s.episodes) lookup.put(s.number + ":" + ep.number, ep);
                    }
                    for (Title.Season s : merged.seasons) {
                        for (Title.Episode ep : s.episodes) {
                            Title.Episode meta = lookup.get(s.number + ":" + ep.number);
                            if (meta == null) continue;
                            if (!Title.hasValue(ep.still) && Title.hasValue(meta.still)) ep.still = meta.still;
                            if ((ep.title.isEmpty() || ep.title.startsWith("Серия ")) && Title.hasValue(meta.title)) ep.title = meta.title;
                        }
                    }
                }
            }
        }

        PlayerBundle players = await(playersFuture, 7000, new PlayerBundle());
        // If collaps/kinobox discovered a new kpId/collapsId/imdbId that we didn't have, re-resolve quickly
        if ((kp.isEmpty() && Title.isDigits(merged.kpId)) || (cid <= 0 && merged.collapsId > 0)) {
            PlayerBundle extra = resolveAllPlayers(merged, season, episode, preferredBalancer);
            out.variants.addAll(extra.variants);
            out.kodikCuts.addAll(extra.kodikCuts);
        } else {
            out.variants.addAll(players.variants);
            out.kodikCuts.addAll(players.kodikCuts);
        }

        if (merged.seasons.isEmpty() && !out.kodikCuts.isEmpty()) {
            for (KodikApi.Cut cut : out.kodikCuts) {
                if (!cut.seasons.isEmpty()) {
                    merged.seasons.addAll(cut.seasons);
                    merged.seasonsCount = cut.seasons.size();
                    merged.episodesTotal = Math.max(merged.episodesTotal, merged.totalLoadedEpisodes());
                    break;
                }
            }
        }
        if (!Title.hasValue(merged.iframeUrl) && !out.variants.isEmpty()) {
            merged.iframeUrl = out.variants.get(0).url;
        }
        out.title = merged;
        return out;
    }

    @SafeVarargs
    public static List<Title> mergeTitles(List<Title>... lists) {
        Map<String, Title> map = new LinkedHashMap<>();
        if (lists == null) return new ArrayList<>();
        for (List<Title> list : lists) {
            if (list == null) continue;
            for (Title item : list) {
                if (item == null || !Title.hasValue(item.title)) continue;
                String key = dedupeKey(item);
                Title existing = map.get(key);
                if (existing == null) {
                    map.put(key, item);
                } else {
                    copyInto(item, existing, false);
                }
            }
        }
        return new ArrayList<>(map.values());
    }

    private static String dedupeKey(Title t) {
        if (Title.isDigits(t.kpId)) return "kp:" + t.kpId.trim();
        if (Title.hasValue(t.imdbId)) return "imdb:" + t.imdbId.trim();
        if (t.collapsId > 0) return "col:" + t.collapsId;
        String cleanTitle = t.title.trim().toLowerCase(Locale.ROOT).split("\\s*/\\s*")[0];
        return "t:" + cleanTitle + "|" + t.year;
    }

    private static void copyInto(Title from, Title to, boolean preferFromSeasons) {
        if (!Title.isDigits(to.kpId) && Title.isDigits(from.kpId)) to.kpId = from.kpId.trim();
        if (!Title.hasValue(to.imdbId) && Title.hasValue(from.imdbId)) to.imdbId = from.imdbId.trim();
        if (to.collapsId <= 0 && from.collapsId > 0) to.collapsId = from.collapsId;
        if (!Title.hasValue(to.id) && Title.hasValue(from.id)) to.id = from.id;
        if ((!Title.hasValue(to.title) || "Без названия".equals(to.title)) && Title.hasValue(from.title)) to.title = from.title;
        if (!Title.hasValue(to.originalTitle) && Title.hasValue(from.originalTitle)) to.originalTitle = from.originalTitle;
        if (!Title.hasValue(to.poster) && Title.hasValue(from.poster)) to.poster = from.poster;
        if (Title.hasValue(from.backdrop) && (!Title.hasValue(to.backdrop) || to.backdrop.equals(to.poster))) {
            to.backdrop = from.backdrop;
        }
        if (Title.hasValue(from.description) && from.description.length() > to.description.length()) {
            to.description = from.description;
        }
        if (!Title.hasValue(to.iframeUrl) && Title.hasValue(from.iframeUrl)) to.iframeUrl = from.iframeUrl;
        if (!Title.hasValue(to.quality) && Title.hasValue(from.quality)) to.quality = from.quality;
        if (!Title.hasValue(to.age) && Title.hasValue(from.age)) to.age = from.age;
        if (to.year <= 0 && from.year > 0) to.year = from.year;
        if (to.rating <= 0 && from.rating > 0) to.rating = from.rating;
        if (to.imdbRating <= 0 && from.imdbRating > 0) to.imdbRating = from.imdbRating;
        if (from.likesCount > to.likesCount) to.likesCount = from.likesCount;
        if (preferFromSeasons && !from.seasons.isEmpty() && from.totalLoadedEpisodes() >= to.totalLoadedEpisodes()) {
            to.seasons.clear();
            to.seasons.addAll(from.seasons);
        } else if (to.seasons.isEmpty() && !from.seasons.isEmpty()) {
            to.seasons.addAll(from.seasons);
        }
        if (from.seasonsCount > to.seasonsCount) to.seasonsCount = from.seasonsCount;
        if (from.episodesTotal > to.episodesTotal) to.episodesTotal = from.episodesTotal;
        for (String s : from.countries) if (!to.countries.contains(s)) to.countries.add(s);
        for (String s : from.genres) if (!to.genres.contains(s)) to.genres.add(s);
        for (String s : from.voices) if (!to.voices.contains(s)) to.voices.add(s);
        for (String s : from.subtitles) if (!to.subtitles.contains(s)) to.subtitles.add(s);
        for (Title.Variant v : from.variants) {
            boolean exists = false;
            for (Title.Variant cur : to.variants) if (cur.url.equals(v.url)) { exists = true; break; }
            if (!exists) to.variants.add(v);
        }
    }

    // ------------------------------------------------------------ Health probes (all 3 sites)

    public static final class HealthItem {
        public final String id;
        public final String name;
        public final String role;
        public final String status; // online | geo | redirect | offline
        public final int latencyMs;
        public final int httpCode;
        public final String note;

        HealthItem(String id, String name, String role, String status, int latencyMs, int httpCode, String note) {
            this.id = id;
            this.name = name;
            this.role = role;
            this.status = status;
            this.latencyMs = latencyMs;
            this.httpCode = httpCode;
            this.note = note;
        }
    }

    public static List<HealthItem> checkSourcesHealth() {
        List<Future<HealthItem>> futures = Arrays.asList(
                submit(() -> probe("collaps", "Collaps (datavex.ws)", COLLAPS_EMBED_PRIMARY + "/embed/movie/394", "Сайт 1/2 · FHD 1080p", true, false, false)),
                submit(() -> probe("collaps-mirror", "Collaps #2 (kinogram)", COLLAPS_EMBED_MIRROR + "/embed/kp/453191", "Сайт 1 · резервный узел", true, false, false)),
                submit(() -> probe("collaps-atomics", "Collaps #3 (atomics)", COLLAPS_EMBED_ATOMICS + "/embed/movie/394", "Сайт 2 · зеркало", true, false, false)),
                submit(() -> probe("collaps-api", "Collaps API (bhcesh.me)", COLLAPS_API_BASE + "/list?token=" + COLLAPS_TOKEN + "&limit=1", "Сайт 2 · каталог 92 000+", false, false, false)),
                submit(() -> probe("kinobox", "Kinobox / PlayCDN", AGGREGATOR_HOSTS[0] + "/api/movies/453191", "Сайт 1 · каталог + Veoveo/Alloha/Turbo", false, false, false)),
                submit(() -> probe("alloha", "Alloha API", ALLOHA_API_BASE + "/?token=" + ALLOHA_TOKEN + "&kp=453191", "Сайт 2 · резерв и озвучки", false, false, false)),
                submit(() -> probe("kodik", "Kodik API", KODIK_LOADER_URL, "Сайт 1/3 · дорамы и аниме", false, false, false)),
                submit(() -> probe("tvmaze", "TVMaze", TVMAZE_BASE + "/shows/63", "Сайт 1 · сезоны, серии, кадры", false, false, false)),
                submit(() -> probe("kinobot", "Kinobot", "https://kinobot.top/", "Сайт 1 · проверка домена", false, true, true))
        );
        List<HealthItem> out = new ArrayList<>();
        for (Future<HealthItem> f : futures) {
            HealthItem item = await(f, 6000, null);
            if (item != null) out.add(item);
        }
        return out;
    }

    private static HealthItem probe(String id, String name, String url, String role,
                                    boolean checkGeo, boolean headOnly, boolean checkRedirect) {
        long start = System.currentTimeMillis();
        try {
            OkHttpClient c = (checkRedirect ? httpNoRedirect() : http()).newBuilder()
                    .connectTimeout(4, TimeUnit.SECONDS)
                    .readTimeout(4500, TimeUnit.MILLISECONDS)
                    .callTimeout(5500, TimeUnit.MILLISECONDS)
                    .build();
            Request.Builder rb = new Request.Builder().url(url).header("User-Agent", DESKTOP_UA);
            if (headOnly) rb.head();
            try (Response res = c.newCall(rb.build()).execute()) {
                int ms = (int) (System.currentTimeMillis() - start);
                int code = res.code();
                if (checkRedirect && code >= 300 && code < 400) {
                    String loc = res.header("Location", "");
                    return new HealthItem(id, name, role, "redirect", ms, code,
                            "Редирект на " + (loc == null || loc.isEmpty() ? "внешний домен" : loc));
                }
                if (checkGeo && (res.isSuccessful() || code == 403 || code == 410 || code == 451)) {
                    String txt = res.body() == null ? "" : res.body().string();
                    if (txt.contains("недоступно для вашего региона") || code == 410 || code == 451) {
                        return new HealthItem(id, name, role, "geo", ms, code,
                                "Ограничение по региону (нужен РФ/СНГ IP) — переключитесь на Veoveo/Kodik");
                    }
                    if (res.isSuccessful()) {
                        return new HealthItem(id, name, role, "online", ms, code, "Доступен напрямую");
                    }
                }
                if (res.isSuccessful()) {
                    return new HealthItem(id, name, role, "online", ms, code, "Доступен напрямую");
                }
                return new HealthItem(id, name, role, "offline", ms, code, "HTTP " + code);
            }
        } catch (Exception e) {
            int ms = (int) (System.currentTimeMillis() - start);
            return new HealthItem(id, name, role, "offline", ms, 0, "Таймаут или недоступен");
        }
    }

    private static final class CacheEntry {
        final Object value;
        final long expiresAt;
        CacheEntry(Object value, long expiresAt) {
            this.value = value;
            this.expiresAt = expiresAt;
        }
    }
}
