package com.tsuyu.line;

import android.net.Uri;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

final class LiveActionCatalog {
    static final String SOURCE = "tsuyu_liveaction";
    static final int ANIME = 0;
    static final int FILMS = 1;
    static final int SERIES = 2;
    static final int DORAMAS = 3;
    private static final int PAGE_SIZE = 60;
    private static final int SEARCH_LIMIT = 50;
    private static final String KODIK_API = "https://kodik-api.com";
    private static final String DRAMA_COUNTRIES = "Корея Южная,Китай,Япония,Таиланд,Тайвань";
    // Same rotating public catalog tokens and token fallback used by Tsuyu's KodikApi.
    private static final String[] ENCODED_TOKENS = {
            "==QO0ADM3kTZmRTNiRDNjFDM==QOxkDMzQjZ4ADZ4YzNhZTN",
            "==QNyE2NzIjM4ETM3MmNklDM==gY5EzNxIzY0gjZ1kDZkFDN",
            "==wMjhDN5QzYkNjZyQmM2ETO==QYjZjYkRjNxMWZ3YTNidzN"
    };
    private static volatile int tokenIndex;

    private LiveActionCatalog() {}

    static boolean isSource(Anime anime) {
        return anime != null && SOURCE.equals(anime.source);
    }

    static Anime.Page catalog(ApiRepository repo, String search, int page, ApiRepository.Filter filter, int category) throws Exception {
        if (category < FILMS || category > DORAMAS) throw new IOException("Неизвестная категория каталога");
        String q = search == null ? "" : search.trim();
        int requestedPage = Math.max(1, page);
        String endpoint = q.isEmpty() ? "list" : "search";
        LinkedHashMap<String, String> params = catalogParams(q, requestedPage, filter, category);
        JSONObject root = kodikRequest(repo, endpoint, params, true);
        JSONArray rows = root.optJSONArray("results");
        Anime.Page out = new Anime.Page();
        out.page = requestedPage;
        out.total = root.optLong("total", -1);
        LinkedHashMap<String, Anime> grouped = new LinkedHashMap<>();
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject item = rows.optJSONObject(i);
            if (item == null || !allowedType(item.optString("type", ""))
                    || ApiRepository.safeUrl(item.optString("link", "")).isEmpty()
                    || categoryOf(item) != category) continue;
            Anime anime = fromItem(item, category);
            if (!Anime.valid(anime) || !matchesFilter(anime, filter)) continue;
            String key = identity(item, anime);
            Anime old = grouped.get(key);
            if (old == null) grouped.put(key, anime);
            else SourceEngine.absorb(old, anime);
        }
        out.items.addAll(grouped.values());
        if (!q.isEmpty()) {
            out.items.sort((a, b) -> Integer.compare(SearchEngine.matchScore(b, q), SearchEngine.matchScore(a, q)));
        } else if (filter != null && "YEAR_DESC".equals(filter.sort)) {
            out.items.sort(Comparator.comparingInt((Anime a) -> a.year).reversed());
        } else if (filter != null && "NAME".equals(filter.sort)) {
            out.items.sort(Comparator.comparing((Anime a) -> a.title.toLowerCase(Locale.ROOT)));
        } else {
            out.items.sort(Comparator.comparingDouble((Anime a) -> a.score).reversed());
        }
        Object next = root.opt("next_page");
        if (next instanceof String && !((String) next).trim().isEmpty()) {
            out.more = true;
        } else if (out.total >= 0) {
            out.more = requestedPage * (q.isEmpty() ? PAGE_SIZE : SEARCH_LIMIT) < out.total;
        } else {
            out.more = rows != null && rows.length() >= (q.isEmpty() ? PAGE_SIZE : SEARCH_LIMIT);
        }
        out.note = categoryName(category);
        return out;
    }

    static LinkedHashMap<String, String> catalogParams(String search, int page, ApiRepository.Filter filter, int category) {
        String q = search == null ? "" : search.trim();
        LinkedHashMap<String, String> params = new LinkedHashMap<>();
        params.put("limit", String.valueOf(q.isEmpty() ? PAGE_SIZE : SEARCH_LIMIT));
        params.put("page", String.valueOf(Math.max(1, page)));
        if (q.isEmpty()) {
            params.put("types", apiTypes(category));
            if (category == FILMS) params.put("camrip", "false");
            if (category == DORAMAS) params.put("countries", DRAMA_COUNTRIES);
            params.put("sort", kodikSort(filter));
            params.put("order", "desc");
        } else {
            // Tsuyu's KodikApi searches titles first, then applies category/country filtering locally.
            params.put("title", q);
        }
        if (filter != null && filter.year != null && !filter.year.trim().isEmpty()) {
            params.put("year", filter.year.trim());
        }
        return params;
    }

    private static String kodikSort(ApiRepository.Filter filter) {
        String sort = filter == null || filter.sort == null ? "" : filter.sort;
        if ("YEAR_DESC".equals(sort)) return "year";
        if ("POPULARITY".equals(sort)) return "updated_at";
        return "kinopoisk_rating";
    }

    private static JSONObject kodikRequest(ApiRepository repo, String path, Map<String, String> params, boolean notBlocked) throws Exception {
        ArrayList<String> tokens = tokenCandidates();
        Exception last = null;
        for (int i = 0; i < tokens.size(); i++) {
            try {
                JSONObject result = executeKodik(repo, path, params, tokens.get(i), notBlocked);
                String error = result.optString("error", "").trim();
                if (error.isEmpty() || "null".equalsIgnoreCase(error)) {
                    tokenIndex = (tokenIndex + i) % ENCODED_TOKENS.length;
                    return result;
                }
                last = new IOException(error);
            } catch (Exception error) {
                last = error;
            }
        }
        String dynamicToken = "";
        try { dynamicToken = SourceResolver.token(repo); } catch (Exception error) { if (last == null) last = error; }
        if (!dynamicToken.isEmpty() && !tokens.contains(dynamicToken)) {
            try {
                JSONObject result = executeKodik(repo, path, params, dynamicToken, notBlocked);
                String error = result.optString("error", "").trim();
                if (error.isEmpty() || "null".equalsIgnoreCase(error)) return result;
                last = new IOException(error);
            } catch (Exception error) {
                last = error;
            }
        }
        if (last != null) throw last;
        return new JSONObject();
    }

    private static JSONObject executeKodik(ApiRepository repo, String path, Map<String, String> params, String token, boolean notBlocked) throws Exception {
        LinkedHashMap<String, String> query = ApiRepository.params(
                "token", token,
                "with_material_data", "true"
        );
        if (notBlocked) query.put("not_blocked_for_me", "true");
        query.putAll(params);
        String url = ApiRepository.query(KODIK_API + "/" + path, query);
        return new JSONObject(repo.requestPatient(url, "GET", null, false));
    }

    private static ArrayList<String> tokenCandidates() {
        ArrayList<String> tokens = new ArrayList<>();
        for (int attempt = 0; attempt < ENCODED_TOKENS.length; attempt++) {
            int index = (tokenIndex + attempt) % ENCODED_TOKENS.length;
            try {
                String decoded = decodeToken(ENCODED_TOKENS[index]);
                if (!decoded.isEmpty() && !tokens.contains(decoded)) tokens.add(decoded);
            } catch (Exception ignored) {}
        }
        return tokens;
    }

    private static String decodeToken(String token) {
        int mid = token.length() / 2;
        String head = new StringBuilder(token.substring(mid)).reverse().toString();
        String tail = new StringBuilder(token.substring(0, mid)).reverse().toString();
        return new String(Base64.decode(head, Base64.DEFAULT), java.nio.charset.StandardCharsets.UTF_8)
                + new String(Base64.decode(tail, Base64.DEFAULT), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static boolean allowedType(String value) {
        if (value == null) return false;
        switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "foreign-serial": case "foreign-movie": case "multi-part-film":
            case "russian-serial": case "russian-movie":
            case "anime-serial": case "anime-movie": case "cartoon-serial": case "cartoon-movie":
                return true;
            default:
                return false;
        }
    }

    static Anime details(ApiRepository repo, Anime base, boolean includeEpisodes) throws Exception {
        if (!isSource(base)) throw new IOException("Это не фильм из каталога Tsuyu");
        Anime out = Anime.from(base.json());
        out.source = SOURCE;
        if (!includeEpisodes) return out;
        if (!base.episodeList.isEmpty()) {
            out.episodeList.addAll(base.episodeList);
            out.episodes = Math.max(out.episodes, base.episodes);
            out.episodesAired = Math.max(out.episodesAired, base.episodesAired);
            return out;
        }
        JSONArray rows = findDetails(repo, base, true);
        if (rows == null || rows.length() == 0) throw new IOException("Видео для этого названия пока не найдено");
        int category = categoryOfAnime(base);
        TreeMap<String, EpisodeBucket> buckets = new TreeMap<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject item = rows.optJSONObject(i);
            if (item == null || !categoryMatches(item, category) || !sameMaterial(base, item)) continue;
            String baseLink = ApiRepository.safeUrl(item.optString("link", ""));
            if (baseLink.isEmpty()) continue;
            JSONObject translation = item.optJSONObject("translation");
            String voice = voiceName(translation);
            String quality = item.optString("quality", "").trim();
            boolean movie = isSingleMovie(item);
            if (movie) {
                addVariant(buckets, episodeKey(0, 1), 0, 1, "Фильм", voice, quality, baseLink);
                continue;
            }
            JSONObject seasons = item.optJSONObject("seasons");
            TreeSet<Integer> seasonNumbers = numericKeys(seasons);
            if (seasonNumbers.isEmpty()) {
                int seasonCount = Math.max(1, Math.min(30, item.optInt("last_season", 1)));
                int episodeCount = episodeCount(item, base);
                for (int seasonNumber = 1; seasonNumber <= seasonCount; seasonNumber++) {
                    for (int episodeNumber = 1; episodeNumber <= episodeCount; episodeNumber++) {
                        String key = episodeKey(seasonNumber, episodeNumber);
                        String link = episodeLink(baseLink, null, seasonNumber, episodeNumber);
                        addVariant(buckets, key, seasonNumber, episodeNumber, "", voice, quality, link);
                    }
                }
                continue;
            }
            for (int seasonNumber : seasonNumbers) {
                JSONObject season = seasons.optJSONObject(String.valueOf(seasonNumber));
                JSONObject episodes = season == null ? null : season.optJSONObject("episodes");
                TreeSet<Integer> episodeNumbers = numericKeys(episodes);
                if (episodeNumbers.isEmpty()) {
                    int episodeCount = episodeCount(item, base);
                    for (int episodeNumber = 1; episodeNumber <= episodeCount; episodeNumber++) {
                        String key = episodeKey(seasonNumber, episodeNumber);
                        String link = episodeLink(baseLink, null, seasonNumber, episodeNumber);
                        addVariant(buckets, key, seasonNumber, episodeNumber, "", voice, quality, link);
                    }
                    continue;
                }
                for (int episodeNumber : episodeNumbers) {
                    Object value = episodes.opt(String.valueOf(episodeNumber));
                    JSONObject episodeData = value instanceof JSONObject ? (JSONObject) value : null;
                    String linkValue = value instanceof String ? (String) value : episodeData == null ? "" : episodeData.optString("link", "");
                    String link = episodeLink(baseLink, linkValue, seasonNumber, episodeNumber);
                    String title = episodeData == null ? "" : episodeData.optString("title", "").trim();
                    addVariant(buckets, episodeKey(seasonNumber, episodeNumber), seasonNumber, episodeNumber, title, voice, quality, link);
                }
            }
        }
        if (buckets.isEmpty()) throw new IOException("В каталоге пока нет доступных серий");
        out.episodeList.clear();
        boolean movie = category == FILMS;
        for (EpisodeBucket bucket : buckets.values()) if (bucket.season > 0) movie = false;
        int number = 0;
        for (Map.Entry<String, EpisodeBucket> entry : buckets.entrySet()) {
            EpisodeBucket bucket = entry.getValue();
            Anime.Episode episode = new Anime.Episode();
            episode.id = out.id + "-" + bucket.season + "-" + bucket.episode;
            episode.number = movie ? 1 : ++number;
            episode.name = movie ? "Фильм" : episodeName(bucket, category);
            for (Anime.Variant variant : bucket.variants) episode.variants.add(variant);
            if (episode.variants.isEmpty()) continue;
            out.episodeList.add(episode);
        }
        out.episodes = movie ? 1 : Math.max(out.episodes, out.episodeList.size());
        out.episodesAired = movie ? 1 : Math.max(out.episodesAired, out.episodeList.size());
        if (out.status == null || out.status.isEmpty()) out.status = "released";
        out.source = SOURCE;
        return out;
    }

    static int categoryOf(JSONObject item) {
        String type = item == null ? "" : item.optString("type", "");
        return categoryOfType(type, isAsian(item));
    }

    static int categoryOfType(String value, boolean asian) {
        String type = value == null ? "" : value.toLowerCase(Locale.ROOT).trim();
        if (type.startsWith("anime")) return ANIME;
        if (type.contains("movie") || type.contains("multi-part-film")) return FILMS;
        if (type.contains("foreign-serial")) return asian ? DORAMAS : SERIES;
        if (type.contains("serial")) return SERIES;
        return ANIME;
    }

    private static boolean categoryMatches(JSONObject item, int category) {
        if (item == null || !allowedType(item.optString("type", ""))) return false;
        String type = item.optString("type", "").toLowerCase(Locale.ROOT);
        // Details may omit countries even when the selected catalog row had them.
        if ((category == SERIES || category == DORAMAS) && type.contains("foreign-serial")) return true;
        return categoryOf(item) == category;
    }

    private static boolean isSingleMovie(JSONObject item) {
        if (item == null) return false;
        String type = item.optString("type", "").trim().toLowerCase(Locale.ROOT);
        return type.endsWith("-movie");
    }

    private static int episodeCount(JSONObject item, Anime base) {
        int count = item == null ? 0 : item.optInt("last_episode", 0);
        if (count <= 0 && item != null) count = item.optInt("episodes_count", 0);
        if (count <= 0 && base != null) count = base.episodes;
        return Math.max(1, Math.min(250, count));
    }

    static boolean isAsian(JSONObject item) {
        if (item == null) return false;
        JSONObject material = item.optJSONObject("material_data");
        JSONArray countries = material == null ? null : material.optJSONArray("countries");
        for (int i = 0; countries != null && i < countries.length(); i++) {
            if (isAsianCountry(text(countries.opt(i)))) return true;
        }
        String original = first(
                material == null ? "" : material.optString("title_en", ""),
                item.optString("title_orig", ""),
                item.optString("other_title", "")
        );
        return hasAsianScript(original);
    }

    static boolean isAsianCountry(String value) {
        String country = value == null ? "" : value.toLowerCase(Locale.ROOT).trim();
        if (java.util.Arrays.asList("kr", "jp", "cn", "tw", "th", "hk", "vn", "ph", "id", "sg", "my").contains(country)) return true;
        return containsAny(country, "korea", "коре", "japan", "япон", "china", "кита", "taiwan", "тайван", "thailand", "тайланд", "таиланд", "hong kong", "гонкон", "vietnam", "вьетнам", "philippines", "филипп", "indonesia", "индонез", "singapore", "сингапур", "malaysia", "малайз", "азиат", "asia");
    }

    static boolean hasAsianScript(String value) {
        String text = value == null ? "" : value;
        return text.matches("(?s).*[\\u3040-\\u30ff\\u3400-\\u9fff\\uac00-\\ud7af].*");
    }

    private static JSONArray findDetails(ApiRepository repo, Anime base, boolean episodes) throws Exception {
        JSONArray rows = null;
        if (base.kpId > 0) {
            LinkedHashMap<String, String> params = detailParams(episodes);
            params.put("kinopoisk_id", String.valueOf(base.kpId));
            rows = searchDetails(repo, params);
        }
        if ((rows == null || rows.length() == 0) && !base.title.isEmpty()) {
            LinkedHashMap<String, String> params = detailParams(episodes);
            params.put("title", base.title);
            if (base.year > 0) params.put("year", String.valueOf(base.year));
            rows = searchDetails(repo, params);
        }
        if ((rows == null || rows.length() == 0) && !base.original.isEmpty() && !base.original.equalsIgnoreCase(base.title)) {
            LinkedHashMap<String, String> params = detailParams(episodes);
            params.put("title", base.original);
            if (base.year > 0) params.put("year", String.valueOf(base.year));
            rows = searchDetails(repo, params);
        }
        return rows;
    }

    private static JSONArray searchDetails(ApiRepository repo, LinkedHashMap<String, String> params) throws Exception {
        JSONArray rows = kodikRequest(repo, "search", params, true).optJSONArray("results");
        if (rows == null || rows.length() == 0) rows = kodikRequest(repo, "search", params, false).optJSONArray("results");
        return rows;
    }

    private static LinkedHashMap<String, String> detailParams(boolean episodes) {
        return ApiRepository.params(
                "limit", "100",
                "with_episodes_data", episodes ? "true" : "false"
        );
    }

    private static Anime fromItem(JSONObject item, int category) {
        JSONObject material = item.optJSONObject("material_data");
        Anime anime = new Anime();
        anime.source = SOURCE;
        String title = first(material == null ? "" : material.optString("title", ""), item.optString("title", ""), item.optString("title_orig", ""));
        String original = first(material == null ? "" : material.optString("title_en", ""), item.optString("title_orig", ""), item.optString("other_title", ""));
        String kp = item.optString("kinopoisk_id", "").trim();
        anime.kpId = parseInt(kp);
        anime.id = anime.kpId > 0 ? String.valueOf(anime.kpId) : fallbackId(item, title);
        anime.title = title.isEmpty() ? "Без названия" : title;
        anime.original = original;
        anime.alias = original;
        anime.type = categoryName(category);
        anime.year = material == null ? item.optInt("year", 0) : material.optInt("year", item.optInt("year", 0));
        anime.poster = ApiRepository.safeUrl(material == null ? "" : first(material.optString("poster_url", ""), material.optString("anime_poster_url", "")));
        anime.description = material == null ? "" : ApiRepository.plain(first(material.optString("description", ""), material.optString("anime_description", "")));
        anime.score = material == null ? 0 : material.optDouble("kinopoisk_rating", material.optDouble("imdb_rating", 0));
        if (!Double.isFinite(anime.score)) anime.score = 0;
        anime.durationMinutes = material == null ? 0 : material.optInt("duration", 0);
        int episodes = Math.max(item.optInt("episodes_count", 0), item.optInt("last_episode", 0));
        boolean movie = isSingleMovie(item);
        anime.episodes = movie ? 1 : episodes;
        anime.episodesAired = movie ? 1 : episodes;
        anime.status = material == null ? "released" : first(material.optString("all_status", ""), "released");
        int age = material == null ? 0 : material.optInt("minimal_age", 0);
        anime.age = age > 0 ? age + "+" : "";
        anime.countries = join(material == null ? null : material.optJSONArray("countries"));
        anime.genres.addAll(strings(material == null ? null : material.optJSONArray("genres")));
        JSONArray screenshots = item.optJSONArray("screenshots");
        for (int i = 0; screenshots != null && i < screenshots.length() && anime.screenshots.size() < 12; i++) {
            String screenshot = ApiRepository.safeUrl(text(screenshots.opt(i)));
            if (!screenshot.isEmpty() && !anime.screenshots.contains(screenshot)) anime.screenshots.add(screenshot);
        }
        return anime;
    }

    private static void addVariant(TreeMap<String, EpisodeBucket> buckets, String key, int season, int episode, String episodeTitle, String voice, String quality, String link) {
        String safe = ApiRepository.safeUrl(link);
        if (safe.isEmpty()) return;
        EpisodeBucket bucket = buckets.computeIfAbsent(key, ignored -> new EpisodeBucket(season, episode, episodeTitle));
        if (bucket.title.isEmpty() && episodeTitle != null) bucket.title = episodeTitle.trim();
        for (Anime.Variant old : bucket.variants) {
            if (old.url.equals(safe) && old.name.equals(voice)) return;
        }
        Anime.Variant variant = new Anime.Variant(voice, Src.u(138), safe);
        String display = voice;
        if (quality != null && !quality.trim().isEmpty()) display += " · " + quality.trim();
        variant.displayName = display;
        bucket.variants.add(variant);
    }

    private static String episodeLink(String baseLink, String supplied, int season, int episode) {
        String link = supplied == null ? "" : supplied.trim();
        if (link.startsWith("//")) link = "https:" + link;
        if (!link.isEmpty()) {
            if (Uri.parse(link).getHost() == null) {
                Uri base = Uri.parse(baseLink);
                link = base.buildUpon().encodedPath(link.startsWith("/") ? link : "/" + link).build().toString();
            }
            String safe = ApiRepository.safeUrl(link);
            if (!safe.isEmpty()) return safe;
        }
        return ApiRepository.safeUrl(Uri.parse(baseLink).buildUpon()
                .appendQueryParameter("season", String.valueOf(season))
                .appendQueryParameter("episode", String.valueOf(episode)).build().toString());
    }

    private static String episodeName(EpisodeBucket bucket, int category) {
        if (bucket.season == 0) return "Фильм";
        if (bucket.title != null && !bucket.title.trim().isEmpty()) return bucket.title.trim();
        if (category == FILMS) return "Часть " + bucket.episode;
        return "Сезон " + bucket.season + " · эпизод " + bucket.episode;
    }

    private static String voiceName(JSONObject translation) {
        String title = translation == null ? "" : translation.optString("title", "").trim();
        String type = translation == null ? "" : translation.optString("type", "").trim();
        if ("subtitles".equalsIgnoreCase(type) && !title.toLowerCase(Locale.ROOT).contains("субтит")) {
            title = title.isEmpty() ? "Субтитры" : "Субтитры · " + title;
        }
        return title.isEmpty() ? "Оригинал" : title;
    }

    private static String episodeKey(int season, int episode) {
        return String.format(Locale.ROOT, "%05d:%05d", season, episode);
    }

    private static TreeSet<Integer> numericKeys(JSONObject object) {
        TreeSet<Integer> out = new TreeSet<>();
        if (object == null) return out;
        java.util.Iterator<String> keys = object.keys();
        while (keys.hasNext()) {
            try {
                int value = Integer.parseInt(keys.next());
                if (value > 0) out.add(value);
            } catch (Exception ignored) {}
        }
        return out;
    }

    private static String genreName(String value) {
        if (value == null || value.trim().isEmpty()) return "";
        String wanted = value.trim();
        for (String[] row : ApiRepository.SHIKI_GENRE_ROWS) {
            if (row != null && row.length > 1 && row[0].equals(wanted)) return row[1];
        }
        return wanted.matches("\\d+") ? "" : wanted;
    }

    private static boolean matchesFilter(Anime anime, ApiRepository.Filter filter) {
        if (filter == null) return true;
        if (!filter.year.isEmpty() && anime.year != parseInt(filter.year)) return false;
        if (!filter.genre.isEmpty()) {
            String wanted = genreName(filter.genre);
            if (!wanted.isEmpty()) {
                String normalized = normalize(wanted);
                boolean match = false;
                for (String genre : anime.genres) {
                    String candidate = normalize(genre);
                    if (!candidate.isEmpty() && (candidate.contains(normalized) || normalized.contains(candidate))) match = true;
                }
                if (!match) return false;
            }
        }
        if ("ongoing".equals(filter.status) && !anime.ongoing()) return false;
        if ("released".equals(filter.status) && anime.ongoing()) return false;
        return true;
    }

    private static boolean sameMaterial(Anime base, JSONObject item) {
        int kp = parseInt(item.optString("kinopoisk_id", ""));
        if (base.kpId > 0 && kp > 0) return base.kpId == kp;
        JSONObject material = item.optJSONObject("material_data");
        String title = first(material == null ? "" : material.optString("title", ""), item.optString("title", ""), item.optString("title_orig", ""));
        String left = normalize(base.title);
        String right = normalize(title);
        if (left.isEmpty() || right.isEmpty()) return false;
        boolean titleMatch = left.equals(right) || (left.length() >= 5 && right.contains(left)) || (right.length() >= 5 && left.contains(right));
        int year = material == null ? item.optInt("year", 0) : material.optInt("year", item.optInt("year", 0));
        return titleMatch && (base.year == 0 || year == 0 || Math.abs(base.year - year) <= 1);
    }

    private static String identity(JSONObject item, Anime anime) {
        if (anime.kpId > 0) return "kp:" + anime.kpId;
        String imdb = item.optString("imdb_id", "").trim();
        if (!imdb.isEmpty()) return "imdb:" + imdb.toLowerCase(Locale.ROOT);
        return normalize(anime.title) + ":" + anime.year;
    }

    private static String fallbackId(JSONObject item, String title) {
        String imdb = item.optString("imdb_id", "").trim();
        if (!imdb.isEmpty()) return "imdb-" + imdb.replaceAll("[^A-Za-z0-9_-]", "");
        String value = normalize(title) + ":" + item.optInt("year", 0);
        return "title-" + Integer.toUnsignedString(value.hashCode(), 36);
    }

    private static int categoryOfAnime(Anime anime) {
        if (anime == null) return ANIME;
        if ("Дорама".equalsIgnoreCase(anime.type)) return DORAMAS;
        if ("Сериал".equalsIgnoreCase(anime.type)) return SERIES;
        if ("Фильм".equalsIgnoreCase(anime.type)) return FILMS;
        return ANIME;
    }

    static String apiTypes(int category) {
        if (category == FILMS) return "foreign-movie,russian-movie,multi-part-film";
        if (category == DORAMAS) return "foreign-serial";
        if (category == SERIES) return "foreign-serial,russian-serial,cartoon-serial";
        return "anime-serial,anime-movie";
    }

    private static String categoryName(int category) {
        if (category == FILMS) return "Фильм";
        if (category == DORAMAS) return "Дорама";
        if (category == SERIES) return "Сериал";
        return "Аниме";
    }

    private static String join(JSONArray values) {
        ArrayList<String> out = strings(values);
        return String.join(", ", out);
    }

    private static ArrayList<String> strings(JSONArray values) {
        ArrayList<String> out = new ArrayList<>();
        for (int i = 0; values != null && i < values.length(); i++) {
            String value = text(values.opt(i)).trim();
            if (!value.isEmpty() && !out.contains(value)) out.add(value);
        }
        return out;
    }

    private static String text(Object value) {
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            return first(object.optString("name", ""), object.optString("title", ""), object.optString("country", ""));
        }
        return value == null || value == JSONObject.NULL ? "" : String.valueOf(value);
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    private static boolean containsAny(String value, String... terms) {
        for (String term : terms) if (value.contains(term)) return true;
        return false;
    }

    private static String first(String... values) {
        for (String value : values) if (value != null && !value.trim().isEmpty() && !"null".equalsIgnoreCase(value.trim())) return value.trim();
        return "";
    }

    private static int parseInt(String value) {
        try { return Integer.parseInt(value == null ? "" : value.trim()); } catch (Exception ignored) { return 0; }
    }

    private static final class EpisodeBucket {
        final int season;
        final int episode;
        String title;
        final ArrayList<Anime.Variant> variants = new ArrayList<>();
        EpisodeBucket(int season, int episode, String title) {
            this.season = season;
            this.episode = episode;
            this.title = title == null ? "" : title.trim();
        }
    }
}
