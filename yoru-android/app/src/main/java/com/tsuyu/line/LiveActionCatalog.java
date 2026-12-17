package com.tsuyu.line;

import android.net.Uri;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

final class LiveActionCatalog {
    static final String SOURCE = "tsuyu_liveaction";
    static final int ANIME = 0;
    static final int FILMS = 1;
    static final int SERIES = 2;
    static final int DORAMAS = 3;
    private static final int PAGE_SIZE = 60;
    private static final int SEARCH_LIMIT = 50;
    private static final String KODIK_API = "https://kodik-api.com";
    private static final String SEED_ASSET = "live_action_seed.json";
    private static final String DRAMA_COUNTRIES = "Корея Южная,Китай,Япония,Таиланд,Тайвань";
    private static final Map<String, String> NEXT_PAGES = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile List<Anime> siteSeedCache;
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
        ApiRepository.Filter safeFilter = filter == null ? new ApiRepository.Filter() : filter;
        Anime.Page out = new Anime.Page();
        out.page = requestedPage;
        out.note = categoryName(category);

        LinkedHashMap<String, Anime> grouped = new LinkedHashMap<>();
        if (requestedPage == 1) {
            for (Anime seed : siteSeed()) {
                if (categoryOfAnime(seed) == category && matchesQuery(seed, q) && matchesFilter(seed, safeFilter)) {
                    mergeItem(grouped, copy(seed));
                }
            }
        }

        String nextKey = pageKey(q, safeFilter, category);
        ArrayList<Callable<ProviderRows>> requests = new ArrayList<>();
        requests.add(() -> new ProviderRows("Kodik", kodikPage(repo, q, requestedPage, safeFilter, category, nextKey)));
        if (requestedPage == 1 && q.length() >= 2) {
            // These are the exact live search APIs used by the supplied TSUYU site and site-dev project.
            requests.add(() -> new ProviderRows("Collaps", LiveActionProviders.searchCollaps(repo, q)));
            requests.add(() -> new ProviderRows("Kinobox", LiveActionProviders.searchKinobox(repo, q)));
        }

        ArrayList<String> failures = new ArrayList<>();
        int successfulProviders = 0;
        KodikPage kodik = null;
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(3, requests.size()));
        CompletionService<ProviderRows> completed = new ExecutorCompletionService<>(pool);
        for (Callable<ProviderRows> request : requests) completed.submit(request);
        long deadline = System.currentTimeMillis() + 10000L;
        try {
            for (int i = 0; i < requests.size(); i++) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) break;
                Future<ProviderRows> future = completed.poll(left, TimeUnit.MILLISECONDS);
                if (future == null) break;
                try {
                    ProviderRows provider = future.get();
                    successfulProviders++;
                    if (provider == null) continue;
                    if (provider.kodikPage != null) {
                        kodik = provider.kodikPage;
                        out.total = kodik.total;
                        out.more = kodik.more;
                    }
                    for (Anime item : provider.items) {
                        if (item == null || categoryOfAnime(item) != category || !matchesFilter(item, safeFilter)) continue;
                        mergeItem(grouped, item);
                    }
                } catch (ExecutionException error) {
                    failures.add(providerError(error.getCause()));
                } catch (Exception error) {
                    failures.add(providerError(error));
                }
            }
        } finally {
            pool.shutdownNow();
        }

        out.items.addAll(grouped.values());
        if (!q.isEmpty()) {
            out.items.sort((a, b) -> Integer.compare(SearchEngine.matchScore(b, q), SearchEngine.matchScore(a, q)));
        } else if ("YEAR_DESC".equals(safeFilter.sort)) {
            out.items.sort(Comparator.comparingInt((Anime a) -> a.year).reversed());
        } else if ("NAME".equals(safeFilter.sort)) {
            out.items.sort(Comparator.comparing(a -> normalize(a.title)));
        } else {
            out.items.sort(Comparator.comparingDouble((Anime a) -> a.score).reversed());
        }
        if (out.total < 0) out.total = out.items.size();
        else out.total = Math.max(out.total, out.items.size());
        if (kodik == null && requestedPage > 1) out.more = false;
        if (out.items.isEmpty() && successfulProviders == 0 && !failures.isEmpty()) {
            throw new IOException("Не удалось связаться с каталогами Kodik, Collaps и Kinobox: " + String.join("; ", failures));
        }
        return out;
    }

    static LinkedHashMap<String, String> catalogParams(String search, int page, ApiRepository.Filter filter, int category) {
        String q = search == null ? "" : search.trim();
        ApiRepository.Filter safeFilter = filter == null ? new ApiRepository.Filter() : filter;
        LinkedHashMap<String, String> params = new LinkedHashMap<>();
        params.put("limit", String.valueOf(q.isEmpty() ? PAGE_SIZE : SEARCH_LIMIT));
        params.put("page", String.valueOf(Math.max(1, page)));
        if (q.isEmpty()) {
            params.put("types", apiTypes(category));
            if (category == FILMS) params.put("camrip", "false");
            if (category == DORAMAS) params.put("countries", DRAMA_COUNTRIES);
            if (safeFilter.genre != null && !safeFilter.genre.trim().isEmpty()) params.put("genres", genreName(safeFilter.genre));
            params.put("sort", kodikSort(safeFilter));
            params.put("order", "desc");
        } else {
            // TSUYU searches the title on Kodik, Collaps and Kinobox, then applies the selected media category locally.
            params.put("title", q);
        }
        if (safeFilter.year != null && !safeFilter.year.trim().isEmpty()) params.put("year", safeFilter.year.trim());
        return params;
    }

    private static String kodikSort(ApiRepository.Filter filter) {
        String sort = filter == null || filter.sort == null ? "" : filter.sort;
        if ("YEAR_DESC".equals(sort)) return "year";
        if ("POPULARITY".equals(sort) || "FRESH_AT_DESC".equals(sort) || "UPDATED_AT".equals(sort)) return "updated_at";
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

    private static KodikPage kodikPage(ApiRepository repo, String query, int page, ApiRepository.Filter filter, int category, String key) throws Exception {
        JSONObject root;
        if (page > 1) {
            String next = NEXT_PAGES.get(key);
            if (next == null || next.trim().isEmpty()) return new KodikPage(new ArrayList<>(), -1, false);
            root = kodikNextRequest(repo, next);
        } else {
            root = kodikRequest(repo, query.isEmpty() ? "list" : "search", catalogParams(query, page, filter, category), true);
        }
        JSONArray rows = root.optJSONArray("results");
        ArrayList<Anime> items = new ArrayList<>();
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject item = rows.optJSONObject(i);
            if (item == null || !allowedType(item.optString("type", "")) || categoryOf(item) != category) continue;
            Anime anime = fromItem(item, category);
            if (Anime.valid(anime) && matchesFilter(anime, filter)) items.add(anime);
        }
        Object rawNext = root.opt("next_page");
        String next = rawNext instanceof String ? ((String) rawNext).trim() : "";
        if (next.isEmpty() || "false".equalsIgnoreCase(next)) NEXT_PAGES.remove(key);
        else NEXT_PAGES.put(key, next);
        return new KodikPage(items, root.optLong("total", -1), !next.isEmpty() && !"false".equalsIgnoreCase(next));
    }

    private static JSONObject kodikNextRequest(ApiRepository repo, String rawNext) throws Exception {
        String next = rawNext == null ? "" : rawNext.replace("&amp;", "&").trim();
        if (next.startsWith("/")) next = KODIK_API + next;
        Uri uri = Uri.parse(next);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !"kodik-api.com".equalsIgnoreCase(uri.getHost())
                || uri.getUserInfo() != null) throw new IOException("Kodik вернул некорректную ссылку следующей страницы");
        ArrayList<String> tokens = tokenCandidates();
        Exception last = null;
        for (int i = 0; i < tokens.size(); i++) {
            try {
                JSONObject result = new JSONObject(repo.requestPatient(withKodikParams(uri, tokens.get(i)), "GET", null, false));
                String error = result.optString("error", "").trim();
                if (error.isEmpty() || "null".equalsIgnoreCase(error)) {
                    tokenIndex = (tokenIndex + i) % ENCODED_TOKENS.length;
                    return result;
                }
                last = new IOException(error);
            } catch (Exception error) {
                last = error;
                if (!isTokenError(String.valueOf(error.getMessage()))) break;
            }
        }
        if (last != null && isTokenError(String.valueOf(last.getMessage()))) {
            try {
                String dynamic = SourceResolver.token(repo);
                if (dynamic != null && dynamic.matches("[a-z0-9]{32}") && !tokens.contains(dynamic)) {
                    JSONObject result = new JSONObject(repo.requestPatient(withKodikParams(uri, dynamic), "GET", null, false));
                    String error = result.optString("error", "").trim();
                    if (error.isEmpty() || "null".equalsIgnoreCase(error)) return result;
                    last = new IOException(error);
                }
            } catch (Exception error) { last = error; }
        }
        if (last != null) throw last;
        return new JSONObject();
    }

    private static String withKodikParams(Uri uri, String token) {
        Uri.Builder builder = uri.buildUpon().clearQuery();
        for (String name : uri.getQueryParameterNames()) {
            if ("token".equalsIgnoreCase(name)) continue;
            for (String value : uri.getQueryParameters(name)) builder.appendQueryParameter(name, value);
        }
        builder.appendQueryParameter("token", token);
        if (!uri.getQueryParameterNames().contains("with_material_data")) builder.appendQueryParameter("with_material_data", "true");
        if (!uri.getQueryParameterNames().contains("not_blocked_for_me")) builder.appendQueryParameter("not_blocked_for_me", "true");
        return builder.build().toString();
    }

    private static String pageKey(String query, ApiRepository.Filter filter, int category) {
        ApiRepository.Filter f = filter == null ? new ApiRepository.Filter() : filter;
        return category + "|" + normalize(query) + "|" + f.year + "|" + f.genre + "|" + f.status + "|" + f.sort;
    }

    private static String providerError(Throwable error) {
        if (error == null) return "источник не ответил";
        String message = error.getMessage();
        return message == null || message.trim().isEmpty() ? error.getClass().getSimpleName() : message.trim();
    }

    private static boolean isTokenError(String value) {
        String text = value == null ? "" : value.toLowerCase(Locale.ROOT);
        return text.contains("token") || text.contains("токен");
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
        if (!isSource(base)) throw new IOException("Это не видео из каталога Tsuyu");
        Anime out = copy(base);
        if (!includeEpisodes) return out;
        int category = categoryOfAnime(base);
        if (category < FILMS || category > DORAMAS) throw new IOException("Неизвестный тип видео");

        ProviderDetails providers = loadProviderDetails(repo, base, category);
        if (Anime.valid(providers.kinoboxMetadata)) mergeMetadata(out, providers.kinoboxMetadata);
        if (Anime.valid(providers.collapsMetadata)) {
            mergeMetadata(out, providers.collapsMetadata);
            mergeEpisodes(out, providers.collapsMetadata);
        }
        if (providers.kodikRows != null) addKodikEpisodes(out, base, providers.kodikRows, category);
        if (providers.alloha != null) addAllohaEpisodes(out, providers.alloha, category);
        if (!providers.tvmazeEpisodes.isEmpty()) addTvMazeEpisodes(out, providers.tvmazeEpisodes);

        addBuiltInFallbackPlayers(providers.players, out);
        addPlayerVariants(out, providers.players, providers.alloha);
        if (out.episodeList.isEmpty() && !providers.players.isEmpty()) {
            Anime.Episode episode = new Anime.Episode();
            episode.id = out.id + (category == FILMS ? "-0-1" : "-1-1");
            episode.number = 1;
            episode.name = category == FILMS ? "Фильм" : "Сезон 1 · эпизод 1";
            out.episodeList.add(episode);
            addPlayerVariants(out, providers.players, providers.alloha);
        }
        if (out.episodeList.isEmpty()) throw new IOException("Для этого названия пока не найден список серий или плеер");
        out.episodes = Math.max(out.episodes, out.episodeList.size());
        out.episodesAired = Math.max(out.episodesAired, out.episodeList.size());
        if (out.status == null || out.status.isEmpty()) out.status = "released";
        out.source = SOURCE;
        return out;
    }

    private static ProviderDetails loadProviderDetails(ApiRepository repo, Anime base, int category) {
        ArrayList<Callable<DetailsPart>> requests = new ArrayList<>();
        requests.add(() -> new DetailsPart("kodik", findDetails(repo, base, true)));
        requests.add(() -> new DetailsPart("collaps", findCollapsDetails(repo, base)));
        if (base.kpId > 0) {
            requests.add(() -> new DetailsPart("kinobox", LiveActionProviders.fetchKinoboxDetails(repo, base.kpId)));
            requests.add(() -> new DetailsPart("players", LiveActionProviders.fetchKinoboxPlayers(repo, base.kpId)));
            requests.add(() -> new DetailsPart("alloha", LiveActionProviders.fetchAlloha(repo, base.kpId)));
            requests.add(() -> new DetailsPart("kodik-player", LiveActionProviders.fetchKodikPlayer(repo, base)));
        }
        if (category == SERIES || category == DORAMAS) {
            requests.add(() -> new DetailsPart("tvmaze", LiveActionProviders.fetchTvMazeEpisodes(repo, base)));
        }

        ProviderDetails out = new ProviderDetails();
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(7, requests.size()));
        try {
            List<Future<DetailsPart>> results = pool.invokeAll(requests, 13000L, TimeUnit.MILLISECONDS);
            for (Future<DetailsPart> future : results) {
                if (future.isCancelled()) continue;
                try {
                    DetailsPart part = future.get();
                    if (part == null || part.value == null) continue;
                    switch (part.name) {
                        case "kodik": out.kodikRows = (JSONArray) part.value; break;
                        case "collaps": out.collapsMetadata = (Anime) part.value; break;
                        case "kinobox": out.kinoboxMetadata = (Anime) part.value; break;
                        case "players": case "kodik-player": out.players.addAll(castPlayers(part.value)); break;
                        case "alloha": out.alloha = (JSONObject) part.value; break;
                        case "tvmaze": out.tvmazeEpisodes.addAll(castTvEpisodes(part.value)); break;
                    }
                } catch (Exception ignored) {
                    // A provider is optional; don't prevent details from the other live integrations.
                }
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } finally {
            pool.shutdownNow();
        }
        return out;
    }

    private static Anime findCollapsDetails(ApiRepository repo, Anime base) {
        int id = collapsId(base.alias);
        if (id > 0) {
            try {
                JSONObject raw = LiveActionProviders.fetchCollapsDetails(repo, id);
                Anime detail = LiveActionProviders.fromCollaps(unwrapCollaps(raw));
                if (Anime.valid(detail)) return detail;
            } catch (Exception ignored) {}
        }
        for (String term : searchTerms(base)) {
            try {
                List<Anime> candidates = LiveActionProviders.searchCollaps(repo, term);
                for (Anime candidate : candidates) {
                    if (!sameMaterial(base, candidate)) continue;
                    int foundId = collapsId(candidate.alias);
                    JSONObject raw = foundId > 0 ? LiveActionProviders.fetchCollapsDetails(repo, foundId) : null;
                    Anime detail = LiveActionProviders.fromCollaps(unwrapCollaps(raw));
                    return Anime.valid(detail) ? detail : candidate;
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    private static JSONObject unwrapCollaps(JSONObject raw) {
        if (raw == null) return null;
        JSONObject data = raw.optJSONObject("data");
        return data == null ? raw : data;
    }

    private static int collapsId(String alias) {
        if (alias == null) return 0;
        int at = alias.indexOf("collaps:");
        if (at < 0) return 0;
        int start = at + "collaps:".length();
        int end = start;
        while (end < alias.length() && Character.isDigit(alias.charAt(end))) end++;
        return parseInt(alias.substring(start, end));
    }

    private static ArrayList<String> searchTerms(Anime anime) {
        LinkedHashSet<String> terms = new LinkedHashSet<>();
        if (anime != null) {
            if (anime.title != null && !anime.title.trim().isEmpty()) terms.add(anime.title.trim());
            if (anime.original != null && !anime.original.trim().isEmpty()) terms.add(anime.original.trim());
        }
        return new ArrayList<>(terms);
    }

    private static ArrayList<LiveActionProviders.PlayerOption> castPlayers(Object value) {
        ArrayList<LiveActionProviders.PlayerOption> out = new ArrayList<>();
        if (!(value instanceof List)) return out;
        for (Object row : (List<?>) value) {
            if (row instanceof LiveActionProviders.PlayerOption) out.add((LiveActionProviders.PlayerOption) row);
        }
        return out;
    }

    private static List<LiveActionProviders.EpisodeInfo> castTvEpisodes(Object value) {
        ArrayList<LiveActionProviders.EpisodeInfo> out = new ArrayList<>();
        if (!(value instanceof List)) return out;
        for (Object row : (List<?>) value) {
            if (row instanceof LiveActionProviders.EpisodeInfo) out.add((LiveActionProviders.EpisodeInfo) row);
        }
        return out;
    }

    private static void addKodikEpisodes(Anime out, Anime base, JSONArray rows, int category) {
        TreeMap<String, EpisodeBucket> buckets = new TreeMap<>();
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject item = rows.optJSONObject(i);
            if (item == null || !categoryMatches(item, category) || !sameMaterial(base, item)) continue;
            String baseLink = ApiRepository.safeUrl(item.optString("link", ""));
            if (baseLink.isEmpty()) continue;
            JSONObject translation = item.optJSONObject("translation");
            String voice = voiceName(translation);
            String quality = item.optString("quality", "").trim();
            if (isSingleMovie(item)) {
                addVariant(buckets, episodeKey(0, 1), 0, 1, "Фильм", voice, quality, baseLink);
                continue;
            }
            JSONObject seasons = item.optJSONObject("seasons");
            TreeSet<Integer> seasonNumbers = numericKeys(seasons);
            if (seasonNumbers.isEmpty()) {
                int seasonCount = Math.max(1, Math.min(30, item.optInt("last_season", 1)));
                int episodeCount = episodeCount(item, base);
                for (int season = 1; season <= seasonCount; season++) {
                    for (int episode = 1; episode <= episodeCount; episode++) {
                        addVariant(buckets, episodeKey(season, episode), season, episode, "", voice, quality,
                                episodeLink(baseLink, null, season, episode));
                    }
                }
                continue;
            }
            for (int seasonNumber : seasonNumbers) {
                JSONObject season = seasons.optJSONObject(String.valueOf(seasonNumber));
                JSONObject episodes = season == null ? null : season.optJSONObject("episodes");
                TreeSet<Integer> episodeNumbers = numericKeys(episodes);
                if (episodeNumbers.isEmpty()) {
                    int count = episodeCount(item, base);
                    for (int episode = 1; episode <= count; episode++) {
                        addVariant(buckets, episodeKey(seasonNumber, episode), seasonNumber, episode, "", voice, quality,
                                episodeLink(baseLink, null, seasonNumber, episode));
                    }
                    continue;
                }
                for (int episodeNumber : episodeNumbers) {
                    Object value = episodes.opt(String.valueOf(episodeNumber));
                    JSONObject episodeData = value instanceof JSONObject ? (JSONObject) value : null;
                    String supplied = value instanceof String ? (String) value
                            : episodeData == null ? "" : episodeData.optString("link", "");
                    String title = episodeData == null ? "" : episodeData.optString("title", "").trim();
                    addVariant(buckets, episodeKey(seasonNumber, episodeNumber), seasonNumber, episodeNumber,
                            title, voice, quality, episodeLink(baseLink, supplied, seasonNumber, episodeNumber));
                }
            }
        }
        boolean movie = category == FILMS;
        for (EpisodeBucket bucket : buckets.values()) if (bucket.season > 0) movie = false;
        int number = out.episodeList.size();
        for (EpisodeBucket bucket : buckets.values()) {
            Anime.Episode episode = new Anime.Episode();
            episode.id = out.id + "-" + bucket.season + "-" + bucket.episode;
            episode.number = movie ? 1 : ++number;
            episode.name = movie ? "Фильм" : episodeName(bucket, category);
            episode.variants.addAll(bucket.variants);
            mergeEpisode(out, episode);
        }
    }

    private static void addAllohaEpisodes(Anime out, JSONObject data, int category) {
        if (data == null) return;
        JSONObject seasons = data.optJSONObject("seasons");
        int sequence = maxEpisodeNumber(out);
        for (int seasonNumber : numericKeys(seasons)) {
            JSONObject season = seasons.optJSONObject(String.valueOf(seasonNumber));
            JSONObject episodes = season == null ? null : season.optJSONObject("episodes");
            for (int episodeNumber : numericKeys(episodes)) {
                Anime.Episode episode = new Anime.Episode();
                episode.id = out.id + "-" + seasonNumber + "-" + episodeNumber;
                episode.number = ++sequence;
                episode.name = "Сезон " + seasonNumber + " · эпизод " + episodeNumber;
                addProviderVariants(episode, LiveActionProviders.allohaEpisodePlayers(data, seasonNumber, episodeNumber));
                mergeEpisode(out, episode);
            }
        }
        if (category == FILMS && out.episodeList.isEmpty()) {
            List<LiveActionProviders.PlayerOption> players = LiveActionProviders.allohaEpisodePlayers(data, 0, 0);
            if (!players.isEmpty()) {
                Anime.Episode movie = new Anime.Episode();
                movie.id = out.id + "-0-1";
                movie.number = 1;
                movie.name = "Фильм";
                addProviderVariants(movie, players);
                mergeEpisode(out, movie);
            }
        }
    }

    private static void addTvMazeEpisodes(Anime out, List<LiveActionProviders.EpisodeInfo> rows) {
        int sequence = maxEpisodeNumber(out);
        for (LiveActionProviders.EpisodeInfo info : rows) {
            Anime.Episode episode = findEpisode(out, info.season, info.episode);
            if (episode == null) {
                episode = new Anime.Episode();
                episode.id = out.id + "-" + info.season + "-" + info.episode;
                episode.number = ++sequence;
                episode.name = "Сезон " + info.season + " · эпизод " + info.episode;
                mergeEpisode(out, episode);
                episode = findEpisode(out, info.season, info.episode);
            }
            if (episode == null) continue;
            if (episode.name.isEmpty() || episode.name.startsWith("Сезон ")) episode.name = info.title;
            episode.airDate = info.airDate;
            if (episode.duration <= 0) episode.duration = info.duration;
            if (episode.poster.isEmpty()) episode.poster = info.still;
        }
    }

    private static void addPlayerVariants(Anime anime, List<LiveActionProviders.PlayerOption> players, JSONObject alloha) {
        if (anime == null) return;
        for (Anime.Episode episode : anime.episodeList) {
            int[] coordinates = episodeCoordinates(episode.id);
            if (players != null) {
                for (LiveActionProviders.PlayerOption player : players) {
                    String url = coordinates[0] > 0 && coordinates[1] > 0
                            ? LiveActionProviders.episodeUrl(player.url, coordinates[0], coordinates[1])
                            : player.url;
                    addVariant(episode, player.name, player.quality, player.player, url);
                }
            }
            if (alloha != null && coordinates[0] >= 0 && coordinates[1] > 0) {
                addProviderVariants(episode, LiveActionProviders.allohaEpisodePlayers(alloha, coordinates[0], coordinates[1]));
            }
        }
    }

    private static void addBuiltInFallbackPlayers(List<LiveActionProviders.PlayerOption> players, Anime base) {
        if (players == null || base == null) return;
        boolean collaps = false;
        boolean mirror = false;
        for (LiveActionProviders.PlayerOption player : players) {
            String name = player.player.toLowerCase(Locale.ROOT);
            if (name.contains("collaps")) collaps = true;
            if (name.contains("collaps #2")) mirror = true;
        }
        if (!collaps) {
            int id = collapsId(base.alias);
            String url = id > 0
                    ? LiveActionProviders.safePlayerUrl(LiveActionProviders.COLLAPS_EMBED + "/embed/movie/" + id)
                    : base.kpId > 0 ? LiveActionProviders.safePlayerUrl(LiveActionProviders.COLLAPS_EMBED + "/embed/kp/" + base.kpId) : "";
            if (!url.isEmpty()) players.add(new LiveActionProviders.PlayerOption("Оригинал", "Collaps", "FHD 1080p", url));
        }
        if (base.kpId > 0 && !mirror) {
            String mirrorUrl = LiveActionProviders.safePlayerUrl("https://api.kinogram.best/embed/kp/" + base.kpId);
            if (!mirrorUrl.isEmpty()) players.add(new LiveActionProviders.PlayerOption("Оригинал", "Collaps #2", "FHD 1080p", mirrorUrl));
        }
    }

    private static void addProviderVariants(Anime.Episode episode, List<LiveActionProviders.PlayerOption> players) {
        for (LiveActionProviders.PlayerOption player : players) {
            addVariant(episode, player.name, player.quality, player.player, player.url);
        }
    }

    private static void addVariant(Anime.Episode episode, String voice, String quality, String player, String url) {
        String safe = LiveActionProviders.safePlayerUrl(url);
        if (episode == null || safe.isEmpty()) return;
        String safePlayer = player == null || player.trim().isEmpty() ? "Плеер" : player.trim();
        String safeVoice = voice == null || voice.trim().isEmpty() ? "Оригинал" : voice.trim();
        for (Anime.Variant old : episode.variants) {
            if (old.url.equals(safe) && old.player.equalsIgnoreCase(safePlayer)) return;
        }
        Anime.Variant variant = new Anime.Variant(safeVoice, safePlayer, safe);
        String label = quality == null ? "" : quality.trim();
        variant.displayName = label.contains(" · ") ? label
                : safeVoice + " · " + safePlayer + (label.isEmpty() ? "" : " · " + label);
        episode.variants.add(variant);
    }

    private static void mergeEpisodes(Anime target, Anime source) {
        if (target == null || source == null) return;
        for (Anime.Episode episode : source.episodeList) mergeEpisode(target, episode);
    }

    private static void mergeEpisode(Anime target, Anime.Episode incoming) {
        if (target == null || incoming == null) return;
        Anime.Episode old = null;
        for (Anime.Episode candidate : target.episodeList) {
            if (candidate.id.equals(incoming.id)) { old = candidate; break; }
            int[] left = episodeCoordinates(candidate.id);
            int[] right = episodeCoordinates(incoming.id);
            if (left[0] == right[0] && left[1] == right[1] && right[1] > 0) { old = candidate; break; }
        }
        if (old == null) {
            target.episodeList.add(copyEpisode(incoming));
            target.episodeList.sort(Comparator.comparingInt(row -> episodeSortKey(row.id)));
            return;
        }
        if ((old.name == null || old.name.isEmpty() || old.name.startsWith("Сезон ")) && incoming.name != null) old.name = incoming.name;
        if (old.poster.isEmpty()) old.poster = incoming.poster;
        if (old.airDate.isEmpty()) old.airDate = incoming.airDate;
        if (old.duration <= 0) old.duration = incoming.duration;
        for (Anime.Variant variant : incoming.variants) addVariant(old, variant.name, variant.displayName, variant.player, variant.url);
        old.streams.putAll(incoming.streams);
        if (old.resolverUrl.isEmpty()) old.resolverUrl = incoming.resolverUrl;
        if (old.lazy.isEmpty()) old.lazy = incoming.lazy;
    }

    private static Anime.Episode findEpisode(Anime anime, int season, int episode) {
        for (Anime.Episode row : anime.episodeList) {
            int[] coordinates = episodeCoordinates(row.id);
            if (coordinates[0] == season && coordinates[1] == episode) return row;
        }
        return null;
    }

    private static int[] episodeCoordinates(String id) {
        int[] out = new int[]{-1, -1};
        if (id == null) return out;
        String[] parts = id.split("-");
        if (parts.length < 3) return out;
        try {
            out[1] = Integer.parseInt(parts[parts.length - 1]);
            out[0] = Integer.parseInt(parts[parts.length - 2]);
        } catch (Exception ignored) {}
        return out;
    }

    private static int episodeSortKey(String id) {
        int[] coordinates = episodeCoordinates(id);
        return coordinates[0] < 0 || coordinates[1] < 0 ? Integer.MAX_VALUE : coordinates[0] * 10000 + coordinates[1];
    }

    private static int maxEpisodeNumber(Anime anime) {
        double max = 0;
        if (anime != null) for (Anime.Episode episode : anime.episodeList) max = Math.max(max, episode.number);
        return (int) Math.ceil(max);
    }

    private static void mergeMetadata(Anime target, Anime source) {
        if (target == null || source == null) return;
        SourceEngine.absorb(target, source);
        if (target.imdbId.isEmpty()) target.imdbId = source.imdbId;
        if (target.poster.isEmpty()) target.poster = source.poster;
        if (target.description.isEmpty()) target.description = source.description;
        if (target.score == 0) target.score = source.score;
        if (target.countries.isEmpty()) target.countries = source.countries;
        for (String genre : source.genres) if (!genre.isEmpty() && !target.genres.contains(genre)) target.genres.add(genre);
    }

    private static Anime copy(Anime base) {
        Anime out = Anime.from(base.json());
        out.source = SOURCE;
        for (Anime.Episode episode : base.episodeList) out.episodeList.add(copyEpisode(episode));
        return out;
    }

    private static Anime.Episode copyEpisode(Anime.Episode source) {
        Anime.Episode out = new Anime.Episode();
        out.id = source.id;
        out.name = source.name;
        out.lazy = source.lazy;
        out.resolverUrl = source.resolverUrl;
        out.poster = source.poster;
        out.airDate = source.airDate;
        out.number = source.number;
        out.duration = source.duration;
        out.openingStart = source.openingStart;
        out.openingEnd = source.openingEnd;
        out.future = source.future;
        out.streams.putAll(source.streams);
        for (Anime.Variant variant : source.variants) {
            Anime.Variant copy = new Anime.Variant(variant.name, variant.player, variant.url);
            copy.displayName = variant.displayName;
            copy.duration = variant.duration;
            copy.openingStart = variant.openingStart;
            copy.openingEnd = variant.openingEnd;
            out.variants.add(copy);
        }
        return out;
    }

    private static boolean sameMaterial(Anime left, Anime right) {
        if (left == null || right == null) return false;
        if (left.kpId > 0 && right.kpId > 0) return left.kpId == right.kpId;
        String a = normalize(left.title + " " + left.original);
        String b = normalize(right.title + " " + right.original);
        return !a.isEmpty() && !b.isEmpty() && (a.contains(b) || b.contains(a))
                && (left.year == 0 || right.year == 0 || Math.abs(left.year - right.year) <= 1);
    }

    private static void mergeItem(Map<String, Anime> grouped, Anime incoming) {
        if (!Anime.valid(incoming)) return;
        String key = itemIdentity(incoming);
        Anime target = grouped.get(key);
        if (target == null) {
            for (Map.Entry<String, Anime> entry : grouped.entrySet()) {
                if (sameMaterial(entry.getValue(), incoming)) { key = entry.getKey(); target = entry.getValue(); break; }
            }
        }
        if (target == null) grouped.put(key, incoming);
        else {
            SourceEngine.absorb(target, incoming);
            mergeEpisodes(target, incoming);
        }
    }

    private static void mergeItem(Collection<Anime> rows, Anime incoming) {
        if (!Anime.valid(incoming)) return;
        for (Anime target : rows) {
            if (itemIdentity(target).equals(itemIdentity(incoming)) || sameMaterial(target, incoming)) {
                SourceEngine.absorb(target, incoming);
                mergeEpisodes(target, incoming);
                return;
            }
        }
        rows.add(incoming);
    }

    private static String itemIdentity(Anime anime) {
        if (anime.kpId > 0) return "kp:" + anime.kpId;
        if (anime.imdbId != null && !anime.imdbId.isEmpty()) return "imdb:" + anime.imdbId.toLowerCase(Locale.ROOT);
        return normalize(first(anime.original, anime.title)) + ":" + anime.year;
    }

    static ArrayList<Anime> parseSiteSeed(String json) throws JSONException {
        ArrayList<Anime> rows = new ArrayList<>();
        JSONArray items = new JSONArray(json == null ? "[]" : json);
        for (int i = 0; i < items.length(); i++) {
            Anime anime = LiveActionProviders.fromCollaps(items.optJSONObject(i));
            if (Anime.valid(anime)) mergeItem(rows, anime);
        }
        ensureGameOfThrones(rows);
        return rows;
    }

    static ArrayList<Anime> siteSeed() {
        List<Anime> cached = siteSeedCache;
        if (cached != null) return new ArrayList<>(cached);
        synchronized (LiveActionCatalog.class) {
            if (siteSeedCache != null) return new ArrayList<>(siteSeedCache);
            ArrayList<Anime> rows = new ArrayList<>();
            App app = App.app();
            if (app != null) {
                try (InputStream input = app.getAssets().open(SEED_ASSET);
                     BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                    StringBuilder json = new StringBuilder();
                    char[] buffer = new char[8192];
                    int count;
                    while ((count = reader.read(buffer)) >= 0) json.append(buffer, 0, count);
                    rows.addAll(parseSiteSeed(json.toString()));
                } catch (Exception ignored) {}
            }
            ensureGameOfThrones(rows);
            siteSeedCache = rows;
            return new ArrayList<>(rows);
        }
    }

    private static void ensureGameOfThrones(Collection<Anime> rows) {
        for (Anime anime : rows) if (anime != null && anime.kpId == 464963) return;
        Anime anime = new Anime();
        anime.source = SOURCE;
        anime.id = "464963";
        anime.kpId = 464963;
        anime.title = "Игра престолов";
        anime.original = "Game of Thrones";
        anime.year = 2011;
        anime.type = "Сериал";
        anime.status = "released";
        rows.add(anime);
    }

    static boolean matchesQuery(Anime anime, String query) {
        if (anime == null || query == null || query.trim().isEmpty()) return true;
        String normalized = normalize(query);
        String candidate = normalize(anime.title + " " + anime.original + " " + anime.alias);
        return candidate.contains(normalized) || SearchEngine.matchScore(anime, query) > 0;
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
        anime.imdbId = normalizeImdbId(item.optString("imdb_id", ""));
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
        if (anime == null || filter == null) return true;
        if (filter.year != null && !filter.year.trim().isEmpty() && anime.year != parseInt(filter.year)) return false;
        if (filter.genre != null && !filter.genre.trim().isEmpty()) {
            String wanted = normalize(genreName(filter.genre));
            if (!wanted.isEmpty()) {
                boolean match = false;
                for (String genre : anime.genres) {
                    String candidate = normalize(genre);
                    if (!candidate.isEmpty() && (candidate.contains(wanted) || wanted.contains(candidate))) match = true;
                }
                if (!match) return false;
            }
        }
        if ("ongoing".equals(filter.status) && !anime.ongoing()) return false;
        if ("released".equals(filter.status) && anime.ongoing()) return false;
        if ("anons".equals(filter.status) && !(anime.status.toLowerCase(Locale.ROOT).contains("anons")
                || anime.status.toLowerCase(Locale.ROOT).contains("announcement"))) return false;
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
        String imdb = normalizeImdbId(item.optString("imdb_id", ""));
        if (!imdb.isEmpty()) return "imdb:" + imdb.toLowerCase(Locale.ROOT);
        return normalize(anime.title) + ":" + anime.year;
    }

    private static String fallbackId(JSONObject item, String title) {
        String imdb = item.optString("imdb_id", "").trim();
        if (!imdb.isEmpty()) return "imdb-" + imdb.replaceAll("[^A-Za-z0-9_-]", "");
        String value = normalize(title) + ":" + item.optInt("year", 0);
        return "title-" + Integer.toUnsignedString(value.hashCode(), 36);
    }

    static int categoryOfAnime(Anime anime) {
        if (anime == null) return ANIME;
        String type = anime.type == null ? "" : anime.type.trim().toLowerCase(Locale.ROOT);
        if (type.equals("дорама") || type.equals("dorama")) return DORAMAS;
        if (type.equals("сериал") || type.equals("series") || type.equals("serial")) return SERIES;
        if (type.equals("фильм") || type.equals("film") || type.equals("movie")) return FILMS;
        return ANIME;
    }

    static String normalizeImdbId(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.matches("\\d+")) value = "tt" + value;
        return value.matches("(?i)tt\\d+") ? value.toLowerCase(Locale.ROOT) : "";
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

    private static final class KodikPage {
        final ArrayList<Anime> items;
        final long total;
        final boolean more;
        KodikPage(ArrayList<Anime> items, long total, boolean more) {
            this.items = items;
            this.total = total;
            this.more = more;
        }
    }

    private static final class ProviderRows {
        final String name;
        final ArrayList<Anime> items = new ArrayList<>();
        final KodikPage kodikPage;
        ProviderRows(String name, List<Anime> items) {
            this.name = name;
            this.kodikPage = null;
            if (items != null) this.items.addAll(items);
        }
        ProviderRows(String name, KodikPage page) {
            this.name = name;
            this.kodikPage = page;
            if (page != null) this.items.addAll(page.items);
        }
    }

    private static final class DetailsPart {
        final String name;
        final Object value;
        DetailsPart(String name, Object value) { this.name = name; this.value = value; }
    }

    private static final class ProviderDetails {
        JSONArray kodikRows;
        Anime collapsMetadata;
        Anime kinoboxMetadata;
        JSONObject alloha;
        final ArrayList<LiveActionProviders.PlayerOption> players = new ArrayList<>();
        final ArrayList<LiveActionProviders.EpisodeInfo> tvmazeEpisodes = new ArrayList<>();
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
