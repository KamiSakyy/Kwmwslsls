package com.tsuyu.line;

import android.net.Uri;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import okhttp3.*;

public final class AniListApi {
    private static final String GRAPHQL_URL = Src.u(43);
    public static final String ANI_FIELDS = Src.u(177);

    private static final ConcurrentHashMap<String, String> POSTER_FIX = new ConcurrentHashMap<>();
    private static final Set<String> POSTER_BUSY = ConcurrentHashMap.newKeySet();
    private static final ExecutorService POSTER_POOL = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "yoru-poster-fix");
        t.setDaemon(true);
        return t;
    });

    private AniListApi() {}

    public static String graphqlPayload(String q, JSONObject vars) throws JSONException {
        JSONObject body = new JSONObject().put("query", q);
        if (vars != null) body.put("variables", vars);
        return body.toString();
    }

    public static JSONObject query(String q, JSONObject vars, ApiRepository repo) throws Exception {
        HashMap<String, String> h = new HashMap<>();
        h.put("Content-Type", "application/json");
        h.put("Accept", "application/json");
        return new JSONObject(repo.request(GRAPHQL_URL, "POST", graphqlPayload(q, vars), false, h)).getJSONObject("data");
    }

    public static JSONObject query(String q, ApiRepository repo) throws Exception {
        String trimmed = q == null ? "" : q.trim();
        if (trimmed.startsWith("{") && trimmed.contains("\"query\"")) {
            try {
                JSONObject wrapped = new JSONObject(trimmed);
                if (wrapped.has("query")) {
                    return query(wrapped.getString("query"), wrapped.optJSONObject("variables"), repo);
                }
            } catch (Exception ignored) {}
        }
        return query(q, null, repo);
    }

    public static Anime anilistAnime(JSONObject j) {
        if (j == null) return null;
        Anime a = new Anime();
        a.source = Src.u(203);
        a.anilistId = j.optInt("id", 0);
        a.malId = j.optInt("idMal", j.optInt("malId", 0));
        int use = a.malId > 0 ? a.malId : a.anilistId;
        if (use <= 0) return null;
        a.id = String.valueOf(use);
        JSONObject t = j.optJSONObject("title");
        String ru = t == null ? "" : t.optString("russian", "");
        String en = t == null ? "" : t.optString("english", "");
        String romaji = t == null ? "" : t.optString("romaji", "");
        a.title = ru;
        if (a.title.isEmpty()) a.title = en;
        if (a.title.isEmpty()) a.title = romaji;
        if (a.title.isEmpty()) a.title = "Аниме";
        a.original = romaji;
        if (a.original.isEmpty()) a.original = en;
        a.alias = en;
        a.type = ApiRepository.kind(j.optString("format", ""));
        String st = j.optString("status", "");
        a.status = "FINISHED".equals(st) || "CANCELLED".equals(st) || "HIATUS".equals(st) ? "finished" : "NOT_YET_RELEASED".equals(st) ? "anons" : "ongoing";
        a.episodes = j.optInt("episodes", 0);
        a.episodesAired = 0;
        JSONObject d = j.optJSONObject("startDate");
        if (d != null && d.optInt("year", 0) > 0) {
            a.year = d.optInt("year");
            a.airedDate = String.format(Locale.ROOT, "%04d-%02d-%02d", a.year, d.optInt("month", 1), d.optInt("day", 1));
        }
        JSONObject c = j.optJSONObject("coverImage");
        a.poster = c == null ? "" : ApiRepository.safeUrl(c.optString("large", c.optString("medium", "")));
        a.score = j.optDouble("averageScore", 0) / 10.0;
        a.description = ApiRepository.plain(j.optString("description", ""));
        JSONArray genres = j.optJSONArray("genres");
        for (int i = 0; genres != null && i < genres.length(); i++) {
            String g = genres.optString(i, "");
            if (!g.isEmpty() && !a.genres.contains(g)) a.genres.add(g);
        }
        return a;
    }

    public static Anime.Page anilistCatalog(String search, int page, ApiRepository repo) throws Exception {
        Anime.Page out = new Anime.Page();
        out.page = page;
        String q = search == null ? "" : search.trim();
        if (q.isEmpty()) return out;
        String query = Src.u(176) + ANI_FIELDS + "}}}";
        JSONObject vars = new JSONObject().put("q", q).put("p", page);
        JSONObject root = query(query, vars, repo);
        JSONObject p = root.optJSONObject("Page");
        JSONArray rows = p == null ? null : p.optJSONArray("media");
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            Anime a = anilistAnime(row);
            if (Anime.valid(a)) out.items.add(repo.remember(a));
        }
        out.more = p != null && p.optJSONObject("pageInfo") != null && p.optJSONObject("pageInfo").optBoolean("hasNextPage", false);
        return out;
    }

    public static HashMap<Long, String> episodeThumbnails(int malId, int anilistId, ApiRepository repo) {
        HashMap<Long, String> map = new HashMap<>();
        if (malId <= 0 && anilistId <= 0) return map;
        try {
            String q = malId > 0 ? Src.u(175) : Src.u(174);
            JSONObject vars = new JSONObject().put("id", malId > 0 ? malId : anilistId);
            JSONObject root = query(q, vars, repo);
            JSONObject media = root == null ? null : root.optJSONObject("Media");
            JSONArray list = media == null ? null : media.optJSONArray("streamingEpisodes");
            if (list != null) {
                Pattern numPattern = Pattern.compile("(?:Episode|Ep\\.|Серия|#)?\\s*(\\d+)", Pattern.CASE_INSENSITIVE);
                for (int i = 0; i < list.length(); i++) {
                    JSONObject row = list.optJSONObject(i);
                    if (row == null) continue;
                    String thumb = ApiRepository.safeUrl(row.optString("thumbnail", ""));
                    if (thumb.isEmpty()) continue;
                    String title = row.optString("title", "");
                    Matcher m = numPattern.matcher(title);
                    long num = (m.find()) ? Long.parseLong(m.group(1)) : (i + 1);
                    if (num > 0 && !map.containsKey(num)) {
                        map.put(num, thumb);
                    }
                }
            }
        } catch (Exception ignored) {}
        return map;
    }

    public static void posterFix(Anime a, Runnable done) {
        if (a == null || a.malId <= 0) return;
        String key = "mal:" + a.malId;
        String hit = POSTER_FIX.get(key);
        if (hit != null) {
            if (!hit.isEmpty() && (a.poster == null || a.poster.isEmpty())) {
                a.poster = hit;
                if (done != null) try { done.run(); } catch (Exception ignored) {}
            }
            return;
        }
        if (!POSTER_BUSY.add(key)) return;
        POSTER_POOL.execute(() -> {
            String url = "";
            try { url = anilistCover(a.malId); } catch (Exception ignored) {}
            POSTER_BUSY.remove(key);
            POSTER_FIX.put(key, url);
            if (!url.isEmpty() && (a.poster == null || a.poster.isEmpty())) a.poster = url;
            if (done != null && !url.isEmpty()) postPosterDone(done);
        });
    }

    public static void posterFixReplace(Anime a, Runnable done) {
        if (a == null || a.malId <= 0) return;
        String key = "mal:" + a.malId;
        String hit = POSTER_FIX.get(key);
        if (hit != null) {
            if (!hit.isEmpty()) {
                a.poster = hit;
                if (done != null) try { done.run(); } catch (Exception ignored) {}
            }
            return;
        }
        if (!POSTER_BUSY.add(key)) return;
        POSTER_POOL.execute(() -> {
            String url = "";
            try { url = anilistCover(a.malId); } catch (Exception ignored) {}
            POSTER_BUSY.remove(key);
            POSTER_FIX.put(key, url);
            if (!url.isEmpty()) a.poster = url;
            if (done != null && !url.isEmpty()) postPosterDone(done);
        });
    }

    private static void postPosterDone(final Runnable done) {
        try {
            final App app = App.app();
            if (app != null && app.main != null) {
                app.main.post(() -> {
                    try { done.run(); } catch (Exception ignored) {}
                });
            }
        } catch (Exception ignored) {}
    }

    private static final MediaType JSON_MEDIA = MediaType.get("application/json; charset=utf-8");

    public static String anilistCover(int mal) {
        try {
            JSONObject vars = new JSONObject().put("id", mal);
            String payload = graphqlPayload(Src.u(173), vars);
            Request req = new Request.Builder()
                    .url(GRAPHQL_URL)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .header("Accept", "application/json")
                    .post(RequestBody.create(payload.getBytes(StandardCharsets.UTF_8), JSON_MEDIA))
                    .build();
            try (Response resp = Net.liveClient().newCall(req).execute()) {
                ResponseBody body = resp.body();
                if (body == null) return "";
                String text = body.string();
                JSONObject data = new JSONObject(text).optJSONObject("data");
                JSONObject media = data == null ? null : data.optJSONObject("Media");
                JSONObject img = media == null ? null : media.optJSONObject("coverImage");
                String url = img == null ? "" : img.optString("extraLarge", img.optString("large", ""));
                return ApiRepository.safeUrl(url);
            }
        } catch (Exception e) {
            return "";
        }
    }
}
