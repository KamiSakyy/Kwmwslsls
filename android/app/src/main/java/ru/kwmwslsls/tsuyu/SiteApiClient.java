package ru.kwmwslsls.tsuyu;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Adapter for both Next.js APIs shipped in the supplied reference ZIPs.
 * It normalizes the two response schemas and keeps their guest/session cookies
 * in app-private storage so favorites, history, auth and rooms work across calls.
 */
public final class SiteApiClient {
    private static final String PREFS = "tsuyu.local.v1";
    private static final String COOKIE_KEY = "site_cookies";
    private static final String KIND_KEY = "site_api_kind";
    private static final Object COOKIE_LOCK = new Object();
    private static final ExecutorService STREAM_EXECUTOR = Executors.newCachedThreadPool();
    private SiteApiClient() { }

    public enum ApiKind {
        UNKNOWN(""), SITE_A("siteA"), SITE_B("siteB");
        final String value;
        ApiKind(String value) { this.value = value; }
        static ApiKind parse(String value) {
            if ("siteA".equalsIgnoreCase(value)) return SITE_A;
            if ("siteB".equalsIgnoreCase(value)) return SITE_B;
            return UNKNOWN;
        }
    }

    public static ApiKind apiKind(Context context) {
        return ApiKind.parse(preferences(context).getString(KIND_KEY, ""));
    }

    public static void clearConnectionState(Context context) {
        preferences(context).edit().remove(KIND_KEY).remove(COOKIE_KEY).remove("api_display_name")
                .remove("api_username").apply();
    }

    public static List<Title> catalog(Context context, String category, String query) throws Exception {
        return catalog(context, category, query, "rating", "");
    }

    /** Loads either API's local/live catalog and applies a common category filter. */
    public static List<Title> catalog(Context context, String category, String query,
                                      String sort, String genre) throws Exception {
        return catalog(context, category, query, sort, genre, 60, 0, 0, false);
    }

    public static List<Title> catalog(Context context, String category, String query,
                                      String sort, String genre, int limit, int offset,
                                      int year, boolean featured) throws Exception {
        String base = normalize(UserStore.apiBase(context));
        if (base.isEmpty()) return new ArrayList<>();
        String cat = category == null ? "all" : category.toLowerCase(Locale.ROOT);
        String q = query == null ? "" : query.trim();
        ApiKind preferred = apiKind(context);
        JSONObject response;

        if (!q.isEmpty()) {
            if (preferred == ApiKind.SITE_A) {
                response = request(context, "GET", "/api/search?q=" + enc(q) + "&type=" + enc(siteAType(cat)), null);
                rememberKind(context, ApiKind.SITE_A);
            } else if (preferred == ApiKind.SITE_B) {
                response = request(context, "GET", "/api/catalog/search?q=" + enc(q) + "&live=true", null);
                rememberKind(context, ApiKind.SITE_B);
            } else {
                try {
                    response = request(context, "GET", "/api/catalog/search?q=" + enc(q) + "&live=true", null);
                    rememberKind(context, ApiKind.SITE_B);
                } catch (Exception firstFailure) {
                    try {
                        response = request(context, "GET", "/api/search?q=" + enc(q) + "&type=" + enc(siteAType(cat)), null);
                        rememberKind(context, ApiKind.SITE_A);
                    } catch (Exception secondFailure) {
                        secondFailure.addSuppressed(firstFailure);
                        throw secondFailure;
                    }
                }
            }
        } else if (preferred == ApiKind.SITE_A) {
            response = request(context, "GET", siteACatalogPath(cat, sort, genre, limit, offset), null);
        } else if (preferred == ApiKind.SITE_B) {
            response = request(context, "GET", siteBCatalogPath(cat, sort, genre, limit, year, featured), null);
        } else {
            // The catalog route is shared by both references. Try the site-B
            // query first, identify its item schema, then issue the correctly
            // filtered site-A query when that is the connected implementation.
            response = request(context, "GET", siteBCatalogPath(cat, sort, genre, limit, year, featured), null);
            ApiKind detected = detectKind(response, ApiKind.SITE_B);
            rememberKind(context, detected);
            if (detected == ApiKind.SITE_A) {
                response = request(context, "GET", siteACatalogPath(cat, sort, genre, limit, offset), null);
            } else if (itemsFrom(response).length() == 0) {
                try {
                    JSONObject siteAResponse = request(context, "GET", siteACatalogPath(cat, sort, genre, limit, offset), null);
                    if (itemsFrom(siteAResponse).length() > 0) {
                        response = siteAResponse;
                        rememberKind(context, ApiKind.SITE_A);
                    }
                } catch (Exception ignored) { }
            }
        }

        ApiKind kind = detectKind(response, apiKind(context));
        if (kind != ApiKind.UNKNOWN) rememberKind(context, kind);
        JSONArray items = itemsFrom(response);
        List<Title> out = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject raw = items.optJSONObject(i);
            if (raw == null) continue;
            Title title = normalizeTitle(raw, kind);
            if (!title.title.trim().isEmpty() && categoryMatches(title, cat)) out.add(title);
        }
        return out;
    }

    /** Resolves a Kodik/local title to a matching record on the configured site API. */
    public static Title resolveTitle(Context context, Title title) throws Exception {
        if (title == null) return new Title();
        if ("siteA".equals(title.backend) || "siteB".equals(title.backend)) return detail(context, title);
        ApiKind preferred = apiKind(context);
        String kpId = first(title.kpId, title.id);
        if (preferred != ApiKind.SITE_B && numericId(kpId) > 0) {
            try {
                JSONObject response = request(context, "GET", "/api/media/" + enc(kpId), null);
                JSONObject item = response.optJSONObject("item");
                if (item == null) item = response;
                Title match = normalizeTitle(item, ApiKind.SITE_A);
                copyMissing(title, match);
                rememberKind(context, ApiKind.SITE_A);
                return detail(context, match);
            } catch (Exception ignored) { }
        }
        String query = title.title == null ? "" : title.title.trim();
        if (query.length() < 2) throw new IllegalStateException("Не удалось найти тайтл на сайте");
        JSONObject response;
        if (preferred == ApiKind.SITE_A) {
            response = request(context, "GET", "/api/search?q=" + enc(query) + "&type=all", null);
        } else if (preferred == ApiKind.SITE_B) {
            response = request(context, "GET", "/api/catalog/search?q=" + enc(query) + "&live=true", null);
        } else {
            try {
                response = request(context, "GET", "/api/catalog/search?q=" + enc(query) + "&live=true", null);
            } catch (Exception firstFailure) {
                try { response = request(context, "GET", "/api/search?q=" + enc(query) + "&type=all", null); }
                catch (Exception secondFailure) { secondFailure.addSuppressed(firstFailure); throw secondFailure; }
            }
        }
        JSONArray items = itemsFrom(response);
        Title match = null;
        String wanted = query.toLowerCase(Locale.ROOT);
        for (int i = 0; i < items.length(); i++) {
            JSONObject raw = items.optJSONObject(i);
            if (raw == null) continue;
            Title candidate = normalizeTitle(raw, preferred == ApiKind.SITE_A ? ApiKind.SITE_A : ApiKind.SITE_B);
            if (!kpId.isEmpty() && kpId.equals(candidate.kpId)) { match = candidate; break; }
            if (match == null && (candidate.title.equalsIgnoreCase(wanted) || candidate.originalTitle.equalsIgnoreCase(wanted))) match = candidate;
            if (match == null && (candidate.title.toLowerCase(Locale.ROOT).contains(wanted)
                    || candidate.originalTitle.toLowerCase(Locale.ROOT).contains(wanted))) match = candidate;
        }
        if (match == null) throw new IllegalStateException("Тайтл не найден в API сайта");
        copyMissing(title, match);
        rememberKind(context, "siteA".equals(match.backend) ? ApiKind.SITE_A : ApiKind.SITE_B);
        return detail(context, match);
    }

    /** Fetches full title metadata and hydrates Site A's separate episode route. */
    public static Title detail(Context context, Title title) throws Exception {
        if (title == null) return new Title();
        String base = normalize(UserStore.apiBase(context));
        if (base.isEmpty()) return title;
        ApiKind kind = kindForTitle(context, title);
        String path;
        if (kind == ApiKind.SITE_A) {
            String kpId = first(title.kpId, title.id);
            if (kpId.isEmpty()) return title;
            path = "/api/media/" + enc(kpId);
        } else {
            String id = first(title.id, title.kpId);
            if (id.isEmpty()) return title;
            path = "/api/titles/" + enc(id);
        }

        JSONObject response = request(context, "GET", path, null);
        JSONObject item = response.optJSONObject("item");
        if (item == null) item = response;
        Title expanded = normalizeTitle(item, kind);
        if (expanded.title.trim().isEmpty()) expanded = title;
        copyMissing(title, expanded);
        expanded.favorited = response.optBoolean("isFavorite", title.favorited);
        expanded.liked = response.optBoolean("isLiked", title.liked);
        expanded.likesCount = response.optInt("likesCount", title.likesCount);
        rememberKind(context, kind);

        if (kind == ApiKind.SITE_A && expanded.seasons.isEmpty() && expanded.isSeries()) {
            try { expanded.seasons.addAll(fetchSiteAEpisodes(context, expanded)); }
            catch (Exception ignored) { }
        }
        return expanded;
    }

    public static List<Title.Variant> playerVariants(Context context, Title title,
                                                      int season, int episode) throws Exception {
        String base = normalize(UserStore.apiBase(context));
        if (base.isEmpty() || title == null) return new ArrayList<>();
        ApiKind kind = kindForTitle(context, title);
        List<Title.Variant> variants = new ArrayList<>();
        if (kind == ApiKind.SITE_A) {
            String kpId = first(title.kpId, title.id);
            if (kpId.isEmpty()) return variants;
            JSONObject response = request(context, "GET", "/api/media/" + enc(kpId) + "/players", null);
            JSONArray balancers = response.optJSONArray("balancers");
            if (balancers == null) return variants;
            int nextId = 1;
            for (int i = 0; i < balancers.length(); i++) {
                JSONObject source = balancers.optJSONObject(i);
                if (source == null) continue;
                String sourceName = first(source.optString("name"), source.optString("id"), "Источник " + (i + 1));
                String sourceUrl = first(source.optString("iframeUrl"), source.optString("iframe_url"));
                JSONArray translations = source.optJSONArray("translations");
                if (translations == null || translations.length() == 0) {
                    addVariant(variants, nextId++, sourceName, source.optString("quality"),
                            withEpisodeParams(sourceUrl, season, episode), "siteA");
                    continue;
                }
                for (int j = 0; j < translations.length(); j++) {
                    JSONObject translation = translations.optJSONObject(j);
                    if (translation == null) continue;
                    String name = first(translation.optString("name"), "Оригинал");
                    String url = first(translation.optString("iframeUrl"), translation.optString("iframe_url"), sourceUrl);
                    addVariant(variants, nextId++, sourceName + " · " + name,
                            first(translation.optString("quality"), source.optString("quality")),
                            withEpisodeParams(url, season, episode), "siteA");
                }
            }
            rememberKind(context, ApiKind.SITE_A);
            return variants;
        }

        String id = first(title.id, title.kpId);
        if (id.isEmpty()) return variants;
        String basePath = "/api/titles/" + enc(id) + "/player?season=" + Math.max(1, season)
                + "&episode=" + Math.max(1, episode);
        int nextId = 1;
        for (String source : new String[]{"collaps", "alloha"}) {
            try {
                JSONObject response = request(context, "GET", basePath + "&source=" + source, null);
                String mainUrl = first(response.optString("iframeUrl"), response.optString("iframe_url"));
                String label = first(response.optString("providerLabel"), "alloha".equals(source) ? "Alloha резерв" : "Collaps HD");
                addVariant(variants, nextId++, label, title.quality, mainUrl, source);
                JSONArray translations = response.optJSONArray("translations");
                if (translations != null) {
                    for (int i = 0; i < translations.length(); i++) {
                        JSONObject translation = translations.optJSONObject(i);
                        if (translation == null) continue;
                        addVariant(variants, nextId++, label + " · " + first(translation.optString("name"), "Озвучка"),
                                translation.optString("quality"),
                                first(translation.optString("iframeUrl"), mainUrl), source);
                    }
                }
            } catch (Exception ignored) { }
        }
        if (variants.isEmpty() && !title.iframeUrl.trim().isEmpty()) {
            addVariant(variants, 1, "Collaps HD", title.quality,
                    withEpisodeParams(title.iframeUrl, season, episode), "collaps");
        }
        rememberKind(context, ApiKind.SITE_B);
        return variants;
    }

    public static List<Title> favorites(Context context) throws Exception {
        ApiKind kind = apiKind(context);
        if (kind == ApiKind.SITE_A) return siteAFavorites(context);
        if (kind == ApiKind.SITE_B) return siteBBookmarks(context);
        try {
            List<Title> items = siteBBookmarks(context);
            rememberKind(context, ApiKind.SITE_B);
            return items;
        } catch (Exception firstFailure) {
            try {
                List<Title> items = siteAFavorites(context);
                rememberKind(context, ApiKind.SITE_A);
                return items;
            } catch (Exception secondFailure) {
                secondFailure.addSuppressed(firstFailure);
                throw secondFailure;
            }
        }
    }

    public static boolean toggleFavorite(Context context, Title title, boolean currentlyFavorite) throws Exception {
        ApiKind kind = kindForTitle(context, title);
        if (kind == ApiKind.SITE_A) {
            long kpId = numericId(first(title.kpId, title.id));
            if (kpId <= 0) throw new IllegalStateException("Для избранного нужен Kinopoisk ID");
            JSONObject body = new JSONObject();
            body.put("kpId", kpId);
            JSONObject response = request(context, "POST", "/api/favorites", body);
            rememberKind(context, ApiKind.SITE_A);
            return response.optBoolean("isFavorite", !currentlyFavorite);
        }
        long titleId = numericId(title.id);
        if (titleId <= 0) throw new IllegalStateException("Для закладки нужен ID тайтла сайта");
        String query = "?titleId=" + titleId;
        JSONObject existing = request(context, "GET", "/api/bookmarks" + query, null);
        if (existing.optJSONObject("bookmark") != null || currentlyFavorite) {
            request(context, "DELETE", "/api/bookmarks" + query, null);
            rememberKind(context, ApiKind.SITE_B);
            return false;
        }
        JSONObject body = new JSONObject();
        body.put("titleId", titleId);
        body.put("collection", "planned");
        request(context, "POST", "/api/bookmarks", body);
        rememberKind(context, ApiKind.SITE_B);
        return true;
    }

    public static List<HistoryEntry> history(Context context) throws Exception { return history(context, 50); }

    public static List<HistoryEntry> history(Context context, int limit) throws Exception {
        String path = apiKind(context) == ApiKind.SITE_B ? "/api/history?limit=" + Math.max(1, Math.min(50, limit)) : "/api/history";
        JSONObject response = request(context, "GET", path, null);
        ApiKind kind = detectKind(response, apiKind(context));
        if (kind == ApiKind.UNKNOWN) kind = apiKind(context);
        if (kind != ApiKind.UNKNOWN) rememberKind(context, kind);
        JSONArray items = itemsFrom(response);
        List<HistoryEntry> out = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject row = items.optJSONObject(i);
            if (row == null) continue;
            JSONObject rawTitle = row.optJSONObject("title");
            if (rawTitle == null) rawTitle = row;
            Title title = normalizeTitle(rawTitle, kind);
            JSONObject progress = row.optJSONObject("history");
            if (progress == null) progress = row;
            HistoryEntry entry = new HistoryEntry();
            entry.title = title;
            entry.season = progress.optInt("season", 1);
            entry.episode = progress.optInt("episode", 1);
            entry.progressSec = progress.optInt("progressSec", 0);
            entry.durationSec = progress.optInt("durationSec", 0);
            entry.progressPercent = progress.optInt("progressPercent", 0);
            entry.watched = progress.optBoolean("watched", false);
            entry.source = first(progress.optString("balancer"), progress.optString("source"));
            entry.translation = first(progress.optString("translation"), progress.optString("voiceActing"));
            out.add(entry);
        }
        return out;
    }

    public static void saveHistory(Context context, Title title, int season, int episode,
                                   int progressSec, int durationSec, boolean watched,
                                   String sourceName) throws Exception {
        ApiKind kind = kindForTitle(context, title);
        JSONObject body = new JSONObject();
        if (kind == ApiKind.SITE_A) {
            long kpId = numericId(first(title.kpId, title.id));
            if (kpId <= 0) return;
            body.put("kpId", kpId);
            body.put("season", Math.max(1, season));
            body.put("episode", Math.max(1, episode));
            body.put("progressSec", Math.max(0, progressSec));
            body.put("durationSec", Math.max(60, durationSec));
            body.put("watched", watched);
            body.put("balancer", sourceName == null ? JSONObject.NULL : sourceId(sourceName));
            body.put("translation", sourceName == null ? JSONObject.NULL : sourceName);
            request(context, "POST", "/api/history", body);
            rememberKind(context, ApiKind.SITE_A);
        } else {
            long titleId = numericId(title.id);
            if (titleId <= 0) return;
            body.put("titleId", titleId);
            body.put("season", Math.max(1, season));
            body.put("episode", Math.max(1, episode));
            body.put("source", siteBSource(sourceName));
            body.put("voiceActing", sourceName == null ? JSONObject.NULL : sourceName);
            int percent = durationSec > 0 ? Math.max(1, Math.min(99, progressSec * 100 / durationSec)) : 1;
            body.put("progressPercent", watched ? 100 : percent);
            request(context, "POST", "/api/history", body);
            rememberKind(context, ApiKind.SITE_B);
        }
    }

    public static boolean clearRemoteHistory(Context context) throws Exception { return clearRemoteHistory(context, ""); }

    public static boolean clearRemoteHistory(Context context, String kpId) throws Exception {
        if (apiKind(context) == ApiKind.SITE_B) return false;
        String path = "/api/history";
        if (numericId(kpId) > 0) path += "?kpId=" + enc(kpId);
        request(context, "DELETE", path, null);
        rememberKind(context, ApiKind.SITE_A);
        return true;
    }

    public static JSONArray comments(Context context, Title title) throws Exception {
        String path = commentsPath(context, title);
        JSONObject response = request(context, "GET", path, null);
        JSONArray comments = response.optJSONArray("comments");
        if (comments == null) comments = response.optJSONArray("items");
        return comments == null ? new JSONArray() : comments;
    }

    public static JSONObject postComment(Context context, Title title, String bodyText,
                                         String authorName, int season, int episode,
                                         boolean spoiler) throws Exception {
        JSONObject body = new JSONObject();
        body.put("body", bodyText.trim());
        if (authorName != null && !authorName.trim().isEmpty()) body.put("authorName", authorName.trim());
        JSONObject response;
        if (kindForTitle(context, title) == ApiKind.SITE_A) {
            body.put("isSpoiler", spoiler);
            response = request(context, "POST", commentsPath(context, title), body);
        } else {
            body.put("season", Math.max(1, season));
            body.put("episode", Math.max(1, episode));
            response = request(context, "POST", commentsPath(context, title), body);
        }
        return response.optJSONObject("comment") == null ? response : response.optJSONObject("comment");
    }

    public static JSONObject reactComment(Context context, Title title, int commentId,
                                           String emoji) throws Exception {
        JSONObject body = new JSONObject();
        body.put("emoji", emoji);
        if (kindForTitle(context, title) == ApiKind.SITE_A) {
            return request(context, "POST", "/api/comments/" + commentId + "/react", body);
        }
        body.put("commentId", commentId);
        return request(context, "PATCH", commentsPath(context, title), body);
    }

    public static JSONObject toggleLike(Context context, Title title) throws Exception {
        if (kindForTitle(context, title) != ApiKind.SITE_A) {
            throw new IllegalStateException("Лайки недоступны в этом API");
        }
        String kpId = first(title.kpId, title.id);
        return request(context, "POST", "/api/media/" + enc(kpId) + "/like", new JSONObject());
    }

    public static JSONObject health(Context context) throws Exception { return request(context, "GET", "/api/health", null); }

    public static JSONObject sourceHealth(Context context) throws Exception {
        if (apiKind(context) == ApiKind.SITE_B) return health(context);
        return request(context, "GET", "/api/sources/health", null);
    }

    public static String imageProxy(Context context, String url) {
        if (url == null) return "";
        String base = normalize(UserStore.apiBase(context));
        if (base.isEmpty() || apiKind(context) != ApiKind.SITE_A || !url.startsWith("https://")) return url;
        try {
            String host = new URL(url).getHost().toLowerCase(Locale.ROOT);
            for (String allowed : new String[]{"svc.cdn.yandex.net", "avatars.mds.yandex.net", "st.kp.yandex.net", "m.media-amazon.com", "static.tvmaze.com"}) {
                if (host.equals(allowed) || host.endsWith("." + allowed)) return base + "/api/image?url=" + enc(url);
            }
        } catch (Exception ignored) { }
        return url;
    }

    public static JSONObject bookmark(Context context, Title title) throws Exception {
        long id = numericId(title.id);
        if (id <= 0) throw new IllegalStateException("Для закладки нужен ID тайтла сайта");
        return request(context, "GET", "/api/bookmarks?titleId=" + id, null);
    }

    public static JSONObject setBookmark(Context context, Title title, String collection) throws Exception {
        long id = numericId(title.id);
        if (id <= 0) throw new IllegalStateException("Для закладки нужен ID тайтла сайта");
        JSONObject body = new JSONObject(); body.put("titleId", id);
        String value = collection == null ? "watching" : collection.toLowerCase(Locale.ROOT);
        if (!"watching".equals(value) && !"planned".equals(value) && !"completed".equals(value)) value = "watching";
        body.put("collection", value);
        return request(context, "POST", "/api/bookmarks", body);
    }

    public static JSONObject removeBookmark(Context context, Title title) throws Exception {
        long id = numericId(title.id);
        if (id <= 0) throw new IllegalStateException("Для закладки нужен ID тайтла сайта");
        return request(context, "DELETE", "/api/bookmarks?titleId=" + id, null);
    }

    public static JSONObject updateProfile(Context context, String displayName, String preferredBalancer, String uiTheme) throws Exception {
        if (apiKind(context) != ApiKind.SITE_A) throw new IllegalStateException("Редактирование профиля доступно в API сайта A");
        JSONObject body = new JSONObject();
        if (displayName != null && !displayName.trim().isEmpty()) body.put("displayName", displayName.trim());
        if (preferredBalancer != null && !preferredBalancer.trim().isEmpty()) body.put("preferredBalancer", preferredBalancer.trim());
        if (uiTheme != null && !uiTheme.trim().isEmpty()) body.put("uiTheme", uiTheme.trim());
        return request(context, "PATCH", "/api/auth/me", body);
    }

    public static JSONObject authMe(Context context) throws Exception {
        ApiKind kind = apiKind(context);
        if (kind == ApiKind.SITE_B) return request(context, "GET", "/api/auth", null);
        if (kind == ApiKind.SITE_A) return request(context, "GET", "/api/auth/me", null);
        try {
            JSONObject result = request(context, "GET", "/api/auth/me", null);
            rememberKind(context, ApiKind.SITE_A);
            return result;
        } catch (Exception firstFailure) {
            try {
                JSONObject result = request(context, "GET", "/api/auth", null);
                rememberKind(context, ApiKind.SITE_B);
                return result;
            } catch (Exception secondFailure) {
                secondFailure.addSuppressed(firstFailure);
                throw secondFailure;
            }
        }
    }

    public static JSONObject login(Context context, String login, String password) throws Exception {
        ApiKind kind = apiKind(context);
        if (kind == ApiKind.SITE_B) {
            JSONObject body = new JSONObject();
            body.put("action", "login");
            body.put("username", login);
            body.put("password", password);
            JSONObject result = request(context, "POST", "/api/auth", body);
            rememberKind(context, ApiKind.SITE_B);
            return result;
        }
        if (kind == ApiKind.SITE_A) {
            JSONObject body = new JSONObject();
            body.put("login", login);
            body.put("password", password);
            JSONObject result = request(context, "POST", "/api/auth/login", body);
            rememberKind(context, ApiKind.SITE_A);
            return result;
        }
        try {
            JSONObject body = new JSONObject();
            body.put("login", login);
            body.put("password", password);
            JSONObject result = request(context, "POST", "/api/auth/login", body);
            rememberKind(context, ApiKind.SITE_A);
            return result;
        } catch (Exception firstFailure) {
            try {
                JSONObject body = new JSONObject();
                body.put("action", "login");
                body.put("username", login);
                body.put("password", password);
                JSONObject result = request(context, "POST", "/api/auth", body);
                rememberKind(context, ApiKind.SITE_B);
                return result;
            } catch (Exception secondFailure) {
                secondFailure.addSuppressed(firstFailure);
                throw secondFailure;
            }
        }
    }

    public static JSONObject register(Context context, String username, String email,
                                      String displayName, String password) throws Exception {
        ApiKind kind = apiKind(context);
        if (kind == ApiKind.SITE_B) {
            JSONObject body = new JSONObject();
            body.put("action", "register");
            body.put("username", username);
            body.put("displayName", displayName);
            body.put("password", password);
            JSONObject result = request(context, "POST", "/api/auth", body);
            rememberKind(context, ApiKind.SITE_B);
            return result;
        }
        if (kind == ApiKind.SITE_A) {
            JSONObject body = new JSONObject();
            body.put("username", username);
            body.put("email", email);
            body.put("displayName", displayName);
            body.put("password", password);
            JSONObject result = request(context, "POST", "/api/auth/register", body);
            rememberKind(context, ApiKind.SITE_A);
            return result;
        }
        try {
            JSONObject body = new JSONObject();
            body.put("username", username);
            body.put("email", email);
            body.put("displayName", displayName);
            body.put("password", password);
            JSONObject result = request(context, "POST", "/api/auth/register", body);
            rememberKind(context, ApiKind.SITE_A);
            return result;
        } catch (Exception firstFailure) {
            try {
                JSONObject body = new JSONObject();
                body.put("action", "register");
                body.put("username", username);
                body.put("displayName", displayName);
                body.put("password", password);
                JSONObject result = request(context, "POST", "/api/auth", body);
                rememberKind(context, ApiKind.SITE_B);
                return result;
            } catch (Exception secondFailure) {
                secondFailure.addSuppressed(firstFailure);
                throw secondFailure;
            }
        }
    }

    public static JSONObject logout(Context context) throws Exception {
        if (apiKind(context) == ApiKind.SITE_B) {
            JSONObject body = new JSONObject();
            body.put("action", "logout");
            return request(context, "POST", "/api/auth", body);
        }
        return request(context, "POST", "/api/auth/logout", new JSONObject());
    }

    public static List<Room> rooms(Context context) throws Exception {
        JSONObject response = request(context, "GET", "/api/rooms", null);
        JSONArray items = response.optJSONArray("rooms");
        ApiKind kind = ApiKind.SITE_A;
        if (items == null) {
            items = response.optJSONArray("items");
            kind = ApiKind.SITE_B;
        }
        if (items == null) items = new JSONArray();
        rememberKind(context, kind);
        List<Room> out = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item != null) out.add(Room.fromJson(item, kind));
        }
        return out;
    }

    public static Room createRoom(Context context, Title title, String roomName,
                                  String hostName, int season, int episode) throws Exception {
        ApiKind kind = kindForTitle(context, title);
        JSONObject body = new JSONObject();
        if (kind == ApiKind.SITE_A) {
            long kpId = numericId(first(title.kpId, title.id));
            if (kpId <= 0) throw new IllegalStateException("Для комнаты нужен Kinopoisk ID");
            body.put("kpId", kpId);
            body.put("title", roomName == null || roomName.trim().isEmpty() ? "Смотрим: " + title.title : roomName.trim());
            body.put("hostName", hostName == null || hostName.trim().isEmpty() ? "Зритель TSUYU" : hostName.trim());
            body.put("season", Math.max(1, season));
            body.put("episode", Math.max(1, episode));
            body.put("isPublic", true);
        } else {
            long titleId = numericId(title.id);
            if (titleId <= 0) throw new IllegalStateException("Для комнаты нужен ID тайтла сайта");
            body.put("titleId", titleId);
            body.put("roomName", roomName == null || roomName.trim().isEmpty() ? "Смотрим «" + title.title + "»" : roomName.trim());
            body.put("hostName", hostName == null || hostName.trim().isEmpty() ? "Зритель TSUYU" : hostName.trim());
            body.put("season", Math.max(1, season));
            body.put("episode", Math.max(1, episode));
            body.put("source", "collaps");
        }
        JSONObject response = request(context, "POST", "/api/rooms", body);
        JSONObject room = response.optJSONObject("room");
        if (room == null) room = response;
        JSONObject media = response.optJSONObject("media");
        if (media != null && !room.has("media")) room.put("media", media);
        if (response.optJSONObject("title") != null && !room.has("title")) room.put("title", response.optJSONObject("title"));
        rememberKind(context, kind);
        return Room.fromJson(room, kind);
    }

    public static Room room(Context context, String code) throws Exception {
        JSONObject response = request(context, "GET", "/api/rooms/" + enc(code.trim().toUpperCase(Locale.ROOT)), null);
        ApiKind kind = apiKind(context);
        JSONObject room = response.optJSONObject("room");
        if (room == null) room = response;
        if (response.optJSONObject("media") != null && !room.has("media")) room.put("media", response.optJSONObject("media"));
        if (response.optJSONObject("title") != null && !room.has("title")) room.put("title", response.optJSONObject("title"));
        JSONArray messages = response.optJSONArray("messages");
        if (messages != null && !room.has("messages")) room.put("messages", messages);
        if (kind == ApiKind.UNKNOWN) {
            JSONObject nestedTitle = room.optJSONObject("media");
            if (nestedTitle == null) nestedTitle = room.optJSONObject("title");
            kind = detectKind(nestedTitle, detectKind(response, ApiKind.SITE_A));
        }
        rememberKind(context, kind);
        return Room.fromJson(room, kind);
    }

    public static JSONObject sendRoomMessage(Context context, String code, String message,
                                             String authorName) throws Exception {
        JSONObject body = new JSONObject();
        body.put("body", message.trim());
        if (authorName != null && !authorName.trim().isEmpty()) body.put("authorName", authorName.trim());
        return request(context, "POST", "/api/rooms/" + enc(code.toUpperCase(Locale.ROOT)) + "/messages", body);
    }

    public static JSONObject syncRoom(Context context, String code, int season, int episode,
                                      boolean playing, int positionSec, String sourceName) throws Exception {
        JSONObject body = new JSONObject();
        body.put("season", Math.max(1, season));
        body.put("episode", Math.max(1, episode));
        body.put("isPlaying", playing);
        if (apiKind(context) == ApiKind.SITE_A) {
            body.put("positionSec", Math.max(0, positionSec));
            body.put("balancer", sourceId(sourceName));
            body.put("translation", sourceName == null ? JSONObject.NULL : sourceName);
            body.put("announce", false);
            return request(context, "PATCH", "/api/rooms/" + enc(code.toUpperCase(Locale.ROOT)) + "/sync", body);
        }
        body.put("source", siteBSource(sourceName));
        body.put("voiceActing", sourceName == null ? JSONObject.NULL : sourceName);
        return request(context, "PATCH", "/api/rooms/" + enc(code.toUpperCase(Locale.ROOT)), body);
    }

    public static JSONObject reactRoomMessage(Context context, String code, int messageId,
                                              String emoji) throws Exception {
        JSONObject body = new JSONObject();
        body.put("emoji", emoji);
        String root = "/api/rooms/" + enc(code.toUpperCase(Locale.ROOT));
        if (apiKind(context) == ApiKind.SITE_A) {
            return request(context, "POST", root + "/messages/" + messageId + "/react", body);
        }
        body.put("messageId", messageId);
        return request(context, "PATCH", root + "/messages", body);
    }

    /** Opens the reference SSE endpoint; close() disconnects the active HTTP stream. */
    public static RoomStream openRoomStream(Context context, String code, Consumer<String> onEvent) {
        RoomStream stream = new RoomStream(context.getApplicationContext(), code, onEvent);
        stream.start();
        return stream;
    }

    public static final class RoomStream implements AutoCloseable {
        private final Context context;
        private final String code;
        private final Consumer<String> onEvent;
        private final AtomicBoolean running = new AtomicBoolean(true);
        private volatile HttpURLConnection connection;
        private volatile Thread thread;
        private RoomStream(Context context, String code, Consumer<String> onEvent) {
            this.context = context;
            this.code = code;
            this.onEvent = onEvent;
        }
        private void start() {
            thread = new Thread(() -> {
                String base = normalize(UserStore.apiBase(context));
                if (base.isEmpty()) return;
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL(base + "/api/rooms/" + enc(code.toUpperCase(Locale.ROOT)) + "/stream").openConnection();
                    connection = conn;
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(45000);
                    conn.setRequestMethod("GET");
                    conn.setRequestProperty("Accept", "text/event-stream");
                    conn.setRequestProperty("Cache-Control", "no-cache");
                    conn.setRequestProperty("User-Agent", "TSUYU-Android/1.0");
                    String cookie = cookieHeader(context);
                    if (!cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);
                    int status = conn.getResponseCode();
                    saveResponseCookies(context, conn);
                    if (status < 200 || status >= 300) return;
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        String eventName = "message";
                        StringBuilder data = new StringBuilder();
                        while (running.get() && (line = reader.readLine()) != null) {
                            if (line.startsWith("event:")) eventName = line.substring(6).trim();
                            else if (line.startsWith("data:")) {
                                if (data.length() > 0) data.append('\n');
                                data.append(line.substring(5).trim());
                            } else if (line.isEmpty()) {
                                if (data.length() > 0 && onEvent != null && !"ping".equals(eventName)) {
                                    onEvent.accept(eventName + "\n" + data);
                                }
                                eventName = "message";
                                data.setLength(0);
                            }
                        }
                    }
                } catch (Exception ignored) {
                } finally {
                    HttpURLConnection conn = connection;
                    if (conn != null) conn.disconnect();
                    connection = null;
                    running.set(false);
                }
            }, "tsuyu-room-sse");
            thread.setDaemon(true);
            thread.start();
        }
        public boolean isRunning() { return running.get(); }

        @Override public void close() {
            running.set(false);
            HttpURLConnection conn = connection;
            if (conn != null) conn.disconnect();
            Thread current = thread;
            if (current != null) current.interrupt();
        }
    }

    public static final class HistoryEntry {
        public Title title;
        public int season = 1;
        public int episode = 1;
        public int progressSec;
        public int durationSec;
        public int progressPercent;
        public boolean watched;
        public String source = "";
        public String translation = "";
    }

    public static final class Room {
        public String code = "";
        public String name = "";
        public String hostName = "";
        public int season = 1;
        public int episode = 1;
        public int positionSec;
        public int onlineCount = 1;
        public boolean hasPosition;
        public boolean isPlaying;
        public String source = "";
        public String voiceActing = "";
        public Title title = new Title();
        public final List<JSONObject> messages = new ArrayList<>();

        static Room fromJson(JSONObject raw, ApiKind kind) {
            Room room = new Room();
            room.code = raw.optString("code", "");
            Object rawTitle = raw.opt("title");
            String titleLabel = rawTitle instanceof String ? (String) rawTitle : "";
            room.name = first(raw.optString("roomName"), titleLabel, "Комната " + room.code);
            room.hostName = raw.optString("hostName", "Зритель");
            room.season = raw.optInt("season", 1);
            room.episode = raw.optInt("episode", 1);
            room.hasPosition = raw.has("positionSec") && !raw.isNull("positionSec");
            room.positionSec = raw.optInt("positionSec", 0);
            room.onlineCount = Math.max(1, raw.optInt("onlineCount", 1));
            room.isPlaying = raw.optBoolean("isPlaying", false);
            room.source = first(raw.optString("balancer"), raw.optString("source"));
            room.voiceActing = first(raw.optString("translation"), raw.optString("voiceActing"));
            JSONObject titleObject = raw.optJSONObject("media");
            if (titleObject == null) titleObject = raw.optJSONObject("title");
            if (titleObject != null) room.title = normalizeTitle(titleObject, kind);
            JSONArray msg = raw.optJSONArray("messages");
            if (msg != null) for (int i = 0; i < msg.length(); i++) {
                JSONObject item = msg.optJSONObject(i);
                if (item != null) room.messages.add(item);
            }
            return room;
        }
    }

    private static List<Title> siteAFavorites(Context context) throws Exception {
        JSONObject response = request(context, "GET", "/api/favorites", null);
        JSONArray items = itemsFrom(response);
        List<Title> out = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject row = items.optJSONObject(i);
            if (row != null) out.add(normalizeTitle(row, ApiKind.SITE_A));
        }
        return out;
    }

    private static List<Title> siteBBookmarks(Context context) throws Exception {
        JSONObject response = request(context, "GET", "/api/bookmarks", null);
        JSONArray items = itemsFrom(response);
        List<Title> out = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject row = items.optJSONObject(i);
            if (row == null) continue;
            JSONObject title = row.optJSONObject("title");
            out.add(normalizeTitle(title == null ? row : title, ApiKind.SITE_B));
        }
        return out;
    }

    private static List<Title.Season> fetchSiteAEpisodes(Context context, Title title) throws Exception {
        String kpId = first(title.kpId, title.id);
        JSONObject response = request(context, "GET", "/api/media/" + enc(kpId) + "/episodes", null);
        JSONArray episodes = response.optJSONArray("episodes");
        if (episodes == null) return new ArrayList<>();
        Map<Integer, Title.Season> grouped = new LinkedHashMap<>();
        for (int i = 0; i < episodes.length(); i++) {
            JSONObject raw = episodes.optJSONObject(i);
            if (raw == null) continue;
            int seasonNo = Math.max(1, raw.optInt("season", 1));
            int episodeNo = Math.max(1, raw.optInt("episode", 1));
            Title.Season season = grouped.get(seasonNo);
            if (season == null) {
                season = new Title.Season();
                season.number = seasonNo;
                season.title = "Сезон " + seasonNo;
                grouped.put(seasonNo, season);
            }
            Title.Episode episode = new Title.Episode();
            episode.season = seasonNo;
            episode.number = episodeNo;
            episode.title = first(raw.optString("title"), raw.optString("name"), "Серия " + episodeNo);
            episode.still = first(raw.optString("stillUrl"), raw.optString("still_url"), raw.optString("image"));
            season.episodes.add(episode);
        }
        List<Title.Season> result = new ArrayList<>(grouped.values());
        result.sort(Comparator.comparingInt(s -> s.number));
        for (Title.Season season : result) season.episodes.sort(Comparator.comparingInt(e -> e.number));
        if (result.isEmpty() && title.episodesTotal > 0) {
            Title.Season fallback = new Title.Season();
            fallback.number = 1;
            for (int i = 1; i <= Math.min(120, title.episodesTotal); i++) {
                Title.Episode episode = new Title.Episode();
                episode.season = 1;
                episode.number = i;
                episode.title = "Серия " + i;
                fallback.episodes.add(episode);
            }
            result.add(fallback);
        }
        return result;
    }

    private static String commentsPath(Context context, Title title) {
        if (kindForTitle(context, title) == ApiKind.SITE_A) {
            return "/api/media/" + enc(first(title.kpId, title.id)) + "/comments";
        }
        return "/api/titles/" + enc(first(title.id, title.kpId)) + "/comments";
    }

    private static ApiKind kindForTitle(Context context, Title title) {
        if (title != null) {
            if ("siteA".equalsIgnoreCase(title.backend)) return ApiKind.SITE_A;
            if ("siteB".equalsIgnoreCase(title.backend)) return ApiKind.SITE_B;
        }
        return apiKind(context);
    }

    private static void addVariant(List<Title.Variant> variants, int id, String title,
                                   String quality, String url, String type) {
        if (url == null || url.trim().isEmpty()) return;
        String normalizedUrl = url.startsWith("//") ? "https:" + url : url.trim();
        for (Title.Variant existing : variants) if (normalizedUrl.equals(existing.url)) return;
        Title.Variant variant = new Title.Variant();
        variant.id = id;
        variant.title = title == null || title.trim().isEmpty() ? "Источник" : title.trim();
        variant.quality = quality == null ? "" : quality.trim();
        variant.url = normalizedUrl;
        variant.type = type == null ? "source" : type;
        variants.add(variant);
    }

    private static void copyMissing(Title from, Title to) {
        if (to.id.trim().isEmpty()) to.id = from.id;
        if (to.kpId.trim().isEmpty()) to.kpId = from.kpId;
        if (to.imdbId.trim().isEmpty()) to.imdbId = from.imdbId;
        if (to.mediaType.trim().isEmpty()) to.mediaType = from.mediaType;
        if (to.title.trim().isEmpty()) to.title = from.title;
        if (to.originalTitle.trim().isEmpty()) to.originalTitle = from.originalTitle;
        if (to.poster.trim().isEmpty()) to.poster = from.poster;
        if (to.backdrop.trim().isEmpty()) to.backdrop = from.backdrop;
        if (to.iframeUrl.trim().isEmpty()) to.iframeUrl = from.iframeUrl;
        if (to.description.trim().isEmpty()) to.description = from.description;
        if (to.seasons.isEmpty()) to.seasons.addAll(from.seasons);
        if (to.variants.isEmpty()) to.variants.addAll(from.variants);
        if (to.voices.isEmpty()) to.voices.addAll(from.voices);
        if (to.genres.isEmpty()) to.genres.addAll(from.genres);
        if (to.countries.isEmpty()) to.countries.addAll(from.countries);
        if (to.rating <= 0) to.rating = from.rating;
        if (to.year <= 0) to.year = from.year;
        if (to.seasonsCount <= 0) to.seasonsCount = from.seasonsCount;
        if (to.episodesTotal <= 0) to.episodesTotal = from.episodesTotal;
    }

    private static Title normalizeTitle(JSONObject raw, ApiKind fallbackKind) {
        Title title = new Title();
        if (raw == null) return title;
        ApiKind kind = detectKind(raw, fallbackKind);
        String rawType = first(raw.optString("type"), raw.optString("mediaType"),
                raw.optString("rawType"), raw.optString("raw_type"));
        String category = first(raw.optString("category"), raw.optString("type"), rawType);
        title.category = normalizeCategory(category, rawType);
        title.title = first(raw.optString("title"), raw.optString("titleRu"), raw.optString("title_ru"),
                raw.optString("name"), raw.optString("title_orig"), "Без названия");
        title.originalTitle = first(raw.optString("origTitle"), raw.optString("originalTitle"),
                raw.optString("titleOrig"), raw.optString("title_orig"), raw.optString("name_eng"));
        title.id = first(raw.optString("id"), raw.optString("collapsId"), raw.optString("collaps_id"));
        title.kpId = first(raw.optString("kpId"), raw.optString("kinopoiskId"),
                raw.optString("kinopoisk_id"), raw.optString("kp_id"));
        title.imdbId = first(raw.optString("imdbId"), raw.optString("imdb_id"));
        title.mediaType = first(raw.optString("mediaType"), raw.optString("rawType"), raw.optString("raw_type"));
        title.poster = first(raw.optString("poster"), raw.optString("posterUrl"),
                raw.optString("poster_url"), raw.optString("anime_poster_url"));
        title.backdrop = first(raw.optString("backdrop"), raw.optString("backdropUrl"),
                raw.optString("coverUrl"), raw.optString("cover_url"), raw.optString("cover"));
        if (title.backdrop.isEmpty()) title.backdrop = title.poster;
        title.iframeUrl = first(raw.optString("iframeUrl"), raw.optString("iframe_url"), raw.optString("playerUrl"));
        title.description = first(raw.optString("description"), raw.optString("synopsis"), raw.optString("overview"));
        title.quality = raw.optString("quality", "");
        title.age = first(raw.optString("age"), raw.optString("ageRating"), raw.optString("age_rating"));
        title.year = raw.optInt("year", 0);
        title.rating = numeric(raw, "rating", "kpRating", "ratingKp", "kinopoisk", "kp_rating");
        title.imdbRating = numeric(raw, "imdbRating", "ratingImdb", "imdb_rating");
        title.seasonsCount = raw.optInt("seasonsCount", raw.optInt("seasons_count", raw.optInt("last_season", 0)));
        title.episodesTotal = raw.optInt("episodesTotal", raw.optInt("episodes_total", raw.optInt("episodes_count", 0)));
        title.liked = raw.optBoolean("isLiked", raw.optBoolean("liked", false));
        title.favorited = raw.optBoolean("isFavorite", raw.optBoolean("favorited", false));
        title.likesCount = raw.optInt("likesCount", raw.optInt("likes_count", 0));
        readStrings(raw.opt("countries"), title.countries);
        if (title.countries.isEmpty()) readStrings(raw.opt("country"), title.countries);
        readStrings(raw.opt("genres"), title.genres);
        if (title.genres.isEmpty()) readStrings(raw.opt("genre"), title.genres);
        readStrings(raw.opt("voices"), title.voices);
        if (title.voices.isEmpty()) readStrings(raw.opt("voiceActing"), title.voices);
        if (title.voices.isEmpty()) readStrings(raw.opt("voice_acting"), title.voices);
        readStrings(raw.opt("subtitles"), title.subtitles);
        if (title.subtitles.isEmpty()) readStrings(raw.opt("subtitle"), title.subtitles);
        JSONArray seasons = raw.optJSONArray("seasons");
        if (seasons == null) seasons = raw.optJSONArray("seasonsData");
        if (seasons == null) seasons = raw.optJSONArray("seasons_data");
        if (seasons != null) {
            for (int i = 0; i < seasons.length(); i++) {
                JSONObject season = seasons.optJSONObject(i);
                if (season != null) title.seasons.add(parseSeason(season));
            }
        }
        JSONArray variants = raw.optJSONArray("variants");
        if (variants != null) {
            for (int i = 0; i < variants.length(); i++) {
                JSONObject item = variants.optJSONObject(i);
                if (item != null) title.variants.add(Title.Variant.fromJson(item));
            }
        }
        if (title.id.isEmpty()) title.id = title.kpId;
        if (title.kpId.isEmpty() && kind == ApiKind.SITE_A && numericId(title.id) > 0) title.kpId = title.id;
        if (kind == ApiKind.SITE_A && numericId(title.kpId) > 0) title.id = title.kpId;
        title.backend = kind == ApiKind.SITE_B ? "siteB" : kind == ApiKind.SITE_A ? "siteA" : "kodik";
        if (title.seasonsCount == 0) title.seasonsCount = title.seasons.size();
        if (title.episodesTotal == 0) {
            for (Title.Season season : title.seasons) title.episodesTotal += season.episodes.size();
        }
        return title;
    }

    private static Title.Season parseSeason(JSONObject raw) {
        Title.Season season = new Title.Season();
        season.number = Math.max(1, raw.optInt("season", raw.optInt("num", raw.optInt("number", 1))));
        season.title = first(raw.optString("name"), raw.optString("title"), "Сезон " + season.number);
        Object episodes = raw.opt("episodes");
        if (episodes instanceof JSONArray) {
            JSONArray array = (JSONArray) episodes;
            for (int i = 0; i < array.length(); i++) {
                Object item = array.opt(i);
                Title.Episode episode = parseEpisode(item, i + 1, season.number);
                if (episode != null) season.episodes.add(episode);
            }
        } else if (episodes instanceof JSONObject) {
            JSONObject object = (JSONObject) episodes;
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                int number = parseInt(key, season.episodes.size() + 1);
                Title.Episode episode = parseEpisode(object.opt(key), number, season.number);
                if (episode != null) season.episodes.add(episode);
            }
        }
        season.episodes.sort(Comparator.comparingInt(e -> e.number));
        return season;
    }

    private static Title.Episode parseEpisode(Object value, int fallbackNo, int seasonNo) {
        if (!(value instanceof JSONObject)) return null;
        JSONObject raw = (JSONObject) value;
        Title.Episode episode = new Title.Episode();
        episode.number = Math.max(1, raw.optInt("episode", raw.optInt("num", raw.optInt("number", fallbackNo))));
        episode.season = Math.max(1, raw.optInt("season", seasonNo));
        episode.title = first(raw.optString("name"), raw.optString("title"), raw.optString("episodeName"));
        episode.url = first(raw.optString("iframeUrl"), raw.optString("iframe_url"), raw.optString("url"), raw.optString("link"));
        episode.still = first(raw.optString("shot"), raw.optString("stillUrl"), raw.optString("still_url"),
                raw.optString("still"), raw.optString("poster"));
        return episode;
    }

    private static JSONArray itemsFrom(JSONObject response) {
        JSONArray items = response.optJSONArray("items");
        if (items == null) items = response.optJSONArray("results");
        if (items == null) items = response.optJSONArray("rooms");
        if (items == null) items = response.optJSONArray("comments");
        if (items == null) items = new JSONArray();
        return items;
    }

    private static ApiKind detectKind(JSONObject object, ApiKind fallback) {
        if (object == null) return fallback;
        if (object.has("collapsId") || object.has("collaps_id") || object.has("mediaType")
                || object.has("seasonsData") || object.has("voiceActing")) return ApiKind.SITE_B;
        if (object.has("kpId") || object.has("titleRu") || object.has("title_ru") || object.has("ratingKp") || object.has("rawType")) return ApiKind.SITE_A;
        JSONArray items = object.optJSONArray("items");
        if (items != null && items.length() > 0) {
            JSONObject first = items.optJSONObject(0);
            if (first != null) return detectKind(first, fallback);
        }
        if (object.has("liveAdded")) return ApiKind.SITE_B;
        if (object.has("remoteCount")) return ApiKind.SITE_A;
        return fallback;
    }

    private static String siteACatalogPath(String category, String sort, String genre, int limit, int offset) {
        String type = siteAType(category);
        StringBuilder path = new StringBuilder("/api/catalog?type=").append(enc(type))
                .append("&sort=").append(enc(sort == null || sort.isEmpty() ? "rating" : sort))
                .append("&limit=").append(Math.max(1, Math.min(100, limit)))
                .append("&offset=").append(Math.max(0, offset));
        if (genre != null && !genre.trim().isEmpty()) path.append("&genre=").append(enc(genre.trim()));
        return path.toString();
    }

    private static String siteBCatalogPath(String category, String sort, String genre, int limit, int year, boolean featured) {
        StringBuilder path = new StringBuilder("/api/catalog?category=").append(enc(siteBCategory(category)))
                .append("&sort=").append(enc(sort == null || sort.isEmpty() ? "popular" : sort))
                .append("&limit=").append(Math.max(1, Math.min(100, limit)));
        if (genre != null && !genre.trim().isEmpty()) path.append("&genre=").append(enc(genre.trim()));
        if (year >= 1000 && year <= 9999) path.append("&year=").append(year);
        if (featured) path.append("&featured=true");
        return path.toString();
    }

    private static String siteAType(String category) {
        if ("film".equals(category) || "movie".equals(category)) return "movie";
        if ("series".equals(category) || "dorama".equals(category)) return category;
        return "all";
    }

    private static String siteBCategory(String category) {
        if ("movie".equals(category)) return "film";
        return category == null ? "all" : category;
    }

    private static boolean categoryMatches(Title title, String category) {
        if (title == null || category == null || category.isEmpty() || "all".equals(category)) return true;
        if ("movie".equals(category)) category = "film";
        return category.equals(title.category);
    }

    private static String normalizeCategory(String category, String type) {
        String value = ((category == null ? "" : category) + " " + (type == null ? "" : type)).toLowerCase(Locale.ROOT);
        if (value.contains("dorama") || value.contains("дорам")) return "dorama";
        if (value.contains("anime") || value.contains("аниме")) return "anime";
        if (value.contains("movie") || value.contains("film") || value.contains("фильм")) return "film";
        return "series";
    }

    private static void readStrings(Object value, List<String> target) {
        if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            for (int i = 0; i < array.length(); i++) addString(target, array.opt(i));
        } else if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) addString(target, object.opt(keys.next()));
        } else addString(target, value);
    }

    private static void addString(List<String> target, Object value) {
        if (value == null || value == JSONObject.NULL) return;
        String text = String.valueOf(value).trim();
        if (!text.isEmpty() && !"null".equalsIgnoreCase(text) && !target.contains(text)) target.add(text);
    }

    private static double numeric(JSONObject object, String... keys) {
        for (String key : keys) {
            Object value = object.opt(key);
            if (value instanceof Number) return ((Number) value).doubleValue();
            if (value != null && value != JSONObject.NULL) {
                try { return Double.parseDouble(String.valueOf(value)); } catch (NumberFormatException ignored) { }
            }
        }
        return 0;
    }

    private static String first(String... values) {
        for (String value : values) {
            if (value == null) continue;
            String normalized = value.trim();
            if (!normalized.isEmpty() && !"null".equalsIgnoreCase(normalized)) return normalized;
        }
        return "";
    }

    private static int parseInt(String value, int fallback) {
        try { return Integer.parseInt(value); } catch (Exception ignored) { return fallback; }
    }

    private static long numericId(String value) {
        try { return Long.parseLong(value); } catch (Exception ignored) { return -1; }
    }

    private static String siteBSource(String sourceName) { return sourceName != null && sourceName.toLowerCase(Locale.ROOT).contains("alloha") ? "alloha" : "collaps"; }

    private static String sourceId(String sourceName) {
        String value = sourceName == null ? "" : sourceName.toLowerCase(Locale.ROOT);
        return value.contains("alloha") ? "alloha" : value.contains("kodik") ? "kodik"
                : value.contains("veoveo") ? "veoveo" : value.contains("turbo") ? "turbo" : "collaps";
    }

    private static String withEpisodeParams(String raw, int season, int episode) {
        if (raw == null || raw.trim().isEmpty() || season <= 0 || episode <= 0) return raw == null ? "" : raw;
        if (raw.startsWith("//")) raw = "https:" + raw;
        try {
            Uri old = Uri.parse(raw);
            Uri.Builder builder = old.buildUpon().clearQuery();
            Set<String> names = old.getQueryParameterNames();
            for (String name : names) {
                if ("season".equalsIgnoreCase(name) || "episode".equalsIgnoreCase(name)) continue;
                for (String value : old.getQueryParameters(name)) builder.appendQueryParameter(name, value);
            }
            builder.appendQueryParameter("season", String.valueOf(season));
            builder.appendQueryParameter("episode", String.valueOf(episode));
            return builder.build().toString();
        } catch (Exception ignored) {
            String base = raw.split("[?&]season=|[?&]episode=", 2)[0];
            return base + (base.contains("?") ? "&" : "?") + "season=" + season + "&episode=" + episode;
        }
    }

    private static JSONObject request(Context context, String method, String path, JSONObject body) throws Exception {
        String base = normalize(UserStore.apiBase(context));
        if (base.isEmpty()) throw new IllegalStateException("Сначала укажите HTTPS-адрес API сайта в профиле");
        HttpURLConnection connection = (HttpURLConnection) new URL(base + path).openConnection();
        connection.setConnectTimeout(9000);
        connection.setReadTimeout(14000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestMethod(method);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "TSUYU-Android/1.0");
        String cookies = cookieHeader(context);
        if (!cookies.isEmpty()) connection.setRequestProperty("Cookie", cookies);
        if (body != null && !"GET".equals(method)) {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream output = connection.getOutputStream()) { output.write(payload); }
        }
        try {
            int status = connection.getResponseCode();
            saveResponseCookies(context, connection);
            InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
            String text = "";
            if (stream != null) {
                try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (output.size() + count > 4 * 1024 * 1024) throw new IllegalStateException("API response is too large");
                        output.write(buffer, 0, count);
                    }
                    text = output.toString(StandardCharsets.UTF_8.name());
                }
            }
            JSONObject response;
            try { response = text.trim().isEmpty() ? new JSONObject() : new JSONObject(text); }
            catch (Exception parseError) {
                if (status < 200 || status >= 300) throw new IllegalStateException("HTTP " + status);
                throw new IllegalStateException("API вернул ответ не в формате JSON");
            }
            if (status < 200 || status >= 300) {
                String message = first(response.optString("error"), response.optString("message"), "HTTP " + status);
                throw new ApiException(status, message);
            }
            return response;
        } finally {
            connection.disconnect();
        }
    }

    private static String cookieHeader(Context context) {
        synchronized (COOKIE_LOCK) {
            try {
                JSONObject cookies = new JSONObject(preferences(context).getString(COOKIE_KEY, "{}"));
                List<String> parts = new ArrayList<>();
                Iterator<String> keys = cookies.keys();
                while (keys.hasNext()) {
                    String name = keys.next();
                    String value = cookies.optString(name, "");
                    if (!value.isEmpty()) parts.add(name + "=" + value);
                }
                return android.text.TextUtils.join("; ", parts);
            } catch (Exception ignored) { return ""; }
        }
    }

    private static void saveResponseCookies(Context context, HttpURLConnection connection) {
        synchronized (COOKIE_LOCK) {
            try {
                JSONObject cookies = new JSONObject(preferences(context).getString(COOKIE_KEY, "{}"));
                Map<String, List<String>> headers = connection.getHeaderFields();
                if (headers != null) for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                    if (entry.getKey() == null || !"set-cookie".equalsIgnoreCase(entry.getKey()) || entry.getValue() == null) continue;
                    for (String header : entry.getValue()) {
                        if (header == null || header.trim().isEmpty()) continue;
                        String[] fields = header.split(";");
                        int equals = fields[0].indexOf('=');
                        if (equals <= 0) continue;
                        String name = fields[0].substring(0, equals).trim();
                        String value = fields[0].substring(equals + 1).trim();
                        boolean expired = value.isEmpty();
                        for (int i = 1; i < fields.length; i++) {
                            String field = fields[i].trim().toLowerCase(Locale.ROOT);
                            if (field.startsWith("max-age=0") || field.startsWith("expires=thu, 01 jan 1970")) expired = true;
                        }
                        if (expired) cookies.remove(name);
                        else cookies.put(name, value);
                    }
                }
                preferences(context).edit().putString(COOKIE_KEY, cookies.toString()).apply();
            } catch (Exception ignored) { }
        }
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void rememberKind(Context context, ApiKind kind) {
        if (kind != null && kind != ApiKind.UNKNOWN) preferences(context).edit().putString(KIND_KEY, kind.value).apply();
    }

    private static String normalize(String base) {
        if (base == null) return "";
        String value = base.trim();
        while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
        if (!value.startsWith("https://")) return "";
        try {
            URL parsed = new URL(value);
            if (parsed.getHost() == null || parsed.getUserInfo() != null || parsed.getQuery() != null || parsed.getRef() != null) return "";
            return value;
        } catch (Exception ignored) { return ""; }
    }

    private static String enc(String value) {
        try { return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8.name()); }
        catch (Exception ignored) { return ""; }
    }

    public static final class ApiException extends IllegalStateException {
        public final int statusCode;
        ApiException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }
    }
}
