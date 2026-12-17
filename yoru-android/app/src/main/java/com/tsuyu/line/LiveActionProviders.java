package com.tsuyu.line;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Adapters for the catalog and player APIs used by the supplied TSUYU sites. */
final class LiveActionProviders {
    static final String COLLAPS_API = "https://api.bhcesh.me";
    static final String COLLAPS_EMBED = "https://api.datavex.ws";
    static final String ALLOHA_API = "https://api.alloha.tv";
    static final String KODIK_LOADER = "https://kodik-add.com/add-players.min.js";
    static final String KODIK_PLAYER_API = "https://v1.kod-api.com/get-player";
    static final String[] AGGREGATOR_HOSTS = {"https://playcdnfb.top", "https://fbphdplay.top"};

    private static final String COLLAPS_TOKEN = "4c250f7ac0a8c8a658c789186b9a58a5";
    private static final String ALLOHA_TOKEN = "04941a9a3ca3ac16e2b4327347bbc1";
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final Set<String> ALLOWED_PLAYER_HOSTS = new LinkedHashSet<>(Arrays.asList(
            "api.datavex.ws", "api.kinogram.best", "api.nextembed.ws", "kurolesya.link",
            "theatre.stravers.live", "obrut.show", "kodikplayer.com", "kodik.info",
            "kodik.biz", "kodik.cc", "aniqit.com", "lumex.space", "p.lumex.space",
            "vibix.org", "newplayjj.com", "kinobot.top", "alloha.tv"
    ));
    private static final String[] ASIAN_COUNTRIES = {
            "korea", "коре", "japan", "япон", "china", "кита", "taiwan", "тайван",
            "thailand", "тайланд", "таиланд", "hong kong", "гонкон", "vietnam", "вьетнам",
            "philippines", "филипп", "indonesia", "индонез", "singapore", "сингапур",
            "malaysia", "малайз", "азиат", "asia"
    };

    private LiveActionProviders() {}

    static final class PlayerOption {
        final String name;
        final String player;
        final String quality;
        final String url;

        PlayerOption(String name, String player, String quality, String url) {
            this.name = clean(name, "Оригинал");
            this.player = clean(player, "Плеер");
            this.quality = quality == null ? "" : quality.trim();
            this.url = url == null ? "" : url.trim();
        }
    }

    static final class EpisodeInfo {
        final int season;
        final int episode;
        final String title;
        final String airDate;
        final int duration;
        final String still;

        EpisodeInfo(int season, int episode, String title, String airDate, int duration, String still) {
            this.season = season;
            this.episode = episode;
            this.title = title == null ? "" : title.trim();
            this.airDate = airDate == null ? "" : airDate.trim();
            this.duration = Math.max(0, duration);
            this.still = still == null ? "" : still.trim();
        }
    }

    static List<Anime> searchCollaps(ApiRepository repo, String query) throws Exception {
        String q = query == null ? "" : query.trim();
        if (q.length() < 2) return new ArrayList<>();
        LinkedHashMap<String, String> params = ApiRepository.params(
                "token", COLLAPS_TOKEN,
                "name", q,
                "limit", "30"
        );
        JSONObject root = getJson(repo, ApiRepository.query(COLLAPS_API + "/list", params), false);
        JSONArray rows = root.optJSONArray("results");
        ArrayList<Anime> out = new ArrayList<>();
        for (int i = 0; rows != null && i < rows.length(); i++) {
            Anime item = fromCollaps(rows.optJSONObject(i));
            if (Anime.valid(item)) out.add(item);
        }
        return out;
    }

    static List<Anime> searchKinobox(ApiRepository repo, String query) throws Exception {
        String q = query == null ? "" : query.trim();
        if (q.length() < 2) return new ArrayList<>();
        for (String host : AGGREGATOR_HOSTS) {
            try {
                JSONObject root = getJson(repo, host + "/api/movies/search?query=" + enc(q), false);
                JSONObject data = root.optJSONObject("data");
                JSONArray rows = data == null ? null : data.optJSONArray("items");
                if (rows == null || rows.length() == 0) continue;
                ArrayList<Anime> out = new ArrayList<>();
                for (int i = 0; i < rows.length(); i++) {
                    Anime item = fromKinobox(rows.optJSONObject(i));
                    if (Anime.valid(item)) out.add(item);
                }
                if (!out.isEmpty()) return out;
            } catch (Exception ignored) {
                // Try the next host, matching the source site's balancer order.
            }
        }
        return new ArrayList<>();
    }

    static Anime fetchKinoboxDetails(ApiRepository repo, int kpId) throws Exception {
        if (kpId <= 0) return null;
        for (String host : AGGREGATOR_HOSTS) {
            try {
                JSONObject root = getJson(repo, host + "/api/movies/" + kpId, true);
                JSONObject data = root.optJSONObject("data");
                JSONObject movie = data == null ? null : data.optJSONObject("movie");
                Anime item = fromKinobox(movie);
                if (Anime.valid(item)) return item;
            } catch (Exception ignored) {
                // Fail over to the second API host.
            }
        }
        return null;
    }

    static JSONObject fetchCollapsDetails(ApiRepository repo, int collapsId) throws Exception {
        if (collapsId <= 0) return null;
        JSONObject root = getJson(repo, ApiRepository.query(
                COLLAPS_API + "/franchise/details",
                ApiRepository.params("token", COLLAPS_TOKEN, "id", String.valueOf(collapsId))
        ), true);
        return root.length() == 0 ? null : root;
    }

    static List<PlayerOption> fetchKinoboxPlayers(ApiRepository repo, int kpId) throws Exception {
        ArrayList<PlayerOption> out = new ArrayList<>();
        if (kpId <= 0) return out;
        for (String host : AGGREGATOR_HOSTS) {
            try {
                JSONObject root = getJson(repo, host + "/api/players?kinopoisk=" + kpId, true);
                JSONArray rows = root.optJSONArray("data");
                if (rows == null || rows.length() == 0) continue;
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.optJSONObject(i);
                    if (row == null) continue;
                    String source = clean(row.optString("type", ""), "Плеер");
                    String baseUrl = safePlayerUrl(row.optString("iframeUrl", ""));
                    if (baseUrl.isEmpty()) continue;
                    JSONArray translations = row.optJSONArray("translations");
                    int before = out.size();
                    for (int j = 0; translations != null && j < translations.length(); j++) {
                        JSONObject translation = translations.optJSONObject(j);
                        if (translation == null) continue;
                        String url = safePlayerUrl(translation.optString("iframeUrl", ""));
                        if (url.isEmpty()) url = baseUrl;
                        addPlayer(out, new PlayerOption(
                                translation.optString("name", "Оригинал"),
                                source,
                                translation.optString("quality", ""),
                                url
                        ));
                    }
                    if (out.size() == before) {
                        addPlayer(out, new PlayerOption("Оригинал", source, "", baseUrl));
                    }
                }
                if (!out.isEmpty()) return out;
            } catch (Exception ignored) {
                // Try the fallback aggregator.
            }
        }
        return out;
    }

    static JSONObject fetchAlloha(ApiRepository repo, int kpId) throws Exception {
        if (kpId <= 0) return null;
        JSONObject root = getJson(repo, ApiRepository.query(
                ALLOHA_API + "/",
                ApiRepository.params("token", ALLOHA_TOKEN, "kp", String.valueOf(kpId))
        ), true);
        if (!"success".equalsIgnoreCase(root.optString("status", ""))) return null;
        JSONObject data = root.optJSONObject("data");
        return data == null ? null : data;
    }

    static List<PlayerOption> fetchKodikPlayer(ApiRepository repo, Anime anime) throws Exception {
        ArrayList<PlayerOption> out = new ArrayList<>();
        if (anime == null || anime.kpId <= 0) return out;
        String token = getKodikPublicToken(repo);
        if (token.isEmpty()) return out;
        LinkedHashMap<String, String> params = ApiRepository.params(
                "token", token,
                "kinopoiskID", String.valueOf(anime.kpId)
        );
        if (anime.imdbId != null && anime.imdbId.matches("tt\\d+")) params.put("imdbID", anime.imdbId);
        JSONObject root = getJson(repo, ApiRepository.query(KODIK_PLAYER_API, params), true);
        if (!root.optBoolean("found", false)) return out;
        String url = safePlayerUrl(root.optString("link", ""));
        if (url.isEmpty()) return out;
        out.add(new PlayerOption(
                root.optString("translation", "Русская озвучка / Субтитры"),
                "Kodik",
                root.optString("quality", "HD 720p"),
                url
        ));
        return out;
    }

    static List<EpisodeInfo> fetchTvMazeEpisodes(ApiRepository repo, Anime anime) throws Exception {
        ArrayList<EpisodeInfo> out = new ArrayList<>();
        if (anime == null) return out;
        String imdb = LiveActionCatalog.normalizeImdbId(anime.imdbId);
        String title = first(anime.original, anime.title);
        if (imdb.isEmpty() && !title.isEmpty()) imdb = lookupImdbId(repo, title, anime.year);

        JSONObject show = null;
        if (!imdb.isEmpty()) {
            try {
                show = getJson(repo, "https://api.tvmaze.com/lookup/shows?imdb=" + enc(imdb), false);
            } catch (Exception ignored) {}
        }
        if (show == null || show.optInt("id", 0) <= 0) {
            String search = title.isEmpty() ? anime.title : title;
            if (!search.isEmpty()) {
                try {
                    JSONArray rows = new JSONArray(getText(repo,
                            "https://api.tvmaze.com/search/shows?q=" + enc(search), false));
                    show = chooseTvMazeShow(rows, anime.year);
                } catch (Exception ignored) {}
            }
        }
        int showId = show == null ? 0 : show.optInt("id", 0);
        if (showId <= 0) return out;

        JSONArray rows = new JSONArray(getText(repo,
                "https://api.tvmaze.com/shows/" + showId + "/episodes", false));
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            int season = row.optInt("season", 0);
            int episode = row.optInt("number", 0);
            if (season <= 0 || episode <= 0) continue;
            JSONObject image = row.optJSONObject("image");
            String still = image == null ? "" : safeImageUrl(first(image.optString("medium", ""), image.optString("original", "")));
            out.add(new EpisodeInfo(
                    season,
                    episode,
                    row.optString("name", ""),
                    row.optString("airdate", ""),
                    row.optInt("runtime", 0),
                    still
            ));
        }
        return out;
    }

    static Anime fromCollaps(JSONObject raw) {
        if (raw == null) return null;
        int collapsId = raw.optInt("id", 0);
        if (collapsId <= 0) collapsId = raw.optInt("collaps_id", 0);
        int kpId = parseInt(first(raw.optString("kinopoisk_id", ""), raw.optString("kpId", "")));
        if (kpId <= 0) kpId = raw.optInt("kp_id", 0);
        String title = first(raw.optString("name", ""), raw.optString("title", ""), raw.optString("titleRu", ""));
        if (title.isEmpty() || (collapsId <= 0 && kpId <= 0)) return null;

        ArrayList<String> countries = stringArray(raw.opt("country"));
        if (countries.isEmpty()) countries = stringArray(raw.opt("countries"));
        ArrayList<String> genres = stringArray(raw.opt("genre"));
        if (genres.isEmpty()) genres = stringArray(raw.opt("genres"));
        String rawType = first(raw.optString("type", ""), raw.optString("mediaType", ""));
        int category = explicitCategory(raw.optString("category", ""));
        if (category == LiveActionCatalog.ANIME) category = classify(rawType, countries, genres);

        Anime anime = new Anime();
        anime.source = LiveActionCatalog.SOURCE;
        anime.kpId = kpId;
        anime.imdbId = LiveActionCatalog.normalizeImdbId(first(raw.optString("imdb_id", ""), raw.optString("imdbId", "")));
        anime.id = kpId > 0 ? String.valueOf(kpId) : "collaps-" + collapsId;
        anime.title = title;
        anime.original = first(raw.optString("name_eng", ""), raw.optString("origin_name", ""), raw.optString("original_title", ""));
        anime.alias = collapsId > 0 ? "collaps:" + collapsId : "";
        anime.type = categoryName(category);
        anime.year = raw.optInt("year", 0);
        anime.poster = safeImageUrl(first(raw.optString("poster", ""), raw.optString("poster_url", "")));
        anime.description = plain(first(raw.optString("description", ""), raw.optString("synopsis", "")));
        anime.score = number(raw, "kinopoisk", "kp_rating", "kinopoisk_rating");
        anime.countries = String.join(", ", countries);
        anime.genres.addAll(genres);
        anime.age = first(raw.optString("age", ""), raw.optString("minimal_age", ""));
        anime.durationMinutes = durationMinutes(first(raw.optString("time", ""), raw.optString("duration", "")));
        anime.status = normalizeStatus(first(raw.optString("all_status", ""), raw.optString("status", ""), raw.optString("serial_status", "")));
        anime.episodes = raw.optInt("episodes_total", raw.optInt("episodes_count", 0));
        anime.episodesAired = raw.optInt("episodes_aired", anime.episodes);
        anime.translationsCount = stringArray(raw.opt("voiceActing")).size();
        JSONArray shots = raw.optJSONArray("screenshots");
        for (int i = 0; shots != null && i < shots.length() && anime.screenshots.size() < 12; i++) {
            String shot = safeImageUrl(shots.optString(i, ""));
            if (!shot.isEmpty()) anime.screenshots.add(shot);
        }
        addCollapsEpisodes(anime, raw, collapsId);
        if (anime.episodes == 0 && !anime.episodeList.isEmpty()) anime.episodes = anime.episodeList.size();
        if (anime.episodesAired == 0 && !anime.episodeList.isEmpty()) anime.episodesAired = anime.episodeList.size();
        return anime;
    }

    static Anime fromKinobox(JSONObject raw) {
        if (raw == null) return null;
        int kpId = raw.optInt("id", 0);
        JSONObject titles = raw.optJSONObject("title");
        String title = titles == null ? "" : first(titles.optString("russian", ""), titles.optString("original", ""));
        title = first(title, raw.optString("titleRu", ""), raw.optString("title", ""), raw.optString("name", ""));
        if (kpId <= 0 || title.isEmpty()) return null;
        String original = titles == null ? "" : titles.optString("original", "");
        JSONArray rawCountries = raw.optJSONArray("countries");
        JSONArray rawGenres = raw.optJSONArray("genres");
        ArrayList<String> countries = objectNames(rawCountries);
        ArrayList<String> genres = objectNames(rawGenres);
        String rawType = raw.optString("type", "Film");
        int category = classify(rawType, countries, genres);

        Anime anime = new Anime();
        anime.source = LiveActionCatalog.SOURCE;
        anime.id = String.valueOf(kpId);
        anime.kpId = kpId;
        anime.imdbId = LiveActionCatalog.normalizeImdbId(first(raw.optString("imdbId", ""), raw.optString("imdb_id", "")));
        JSONObject external = raw.optJSONObject("externalIds");
        if (anime.imdbId.isEmpty() && external != null) anime.imdbId = LiveActionCatalog.normalizeImdbId(external.optString("imdb", ""));
        anime.title = title;
        anime.original = clean(original, "");
        anime.alias = anime.imdbId.isEmpty() ? "" : "imdb:" + anime.imdbId;
        anime.type = categoryName(category);
        anime.year = raw.optInt("year", 0);
        anime.durationMinutes = raw.optInt("duration", 0);
        JSONObject rating = raw.optJSONObject("rating");
        JSONObject kp = rating == null ? null : rating.optJSONObject("kinopoisk");
        JSONObject imdb = rating == null ? null : rating.optJSONObject("imdb");
        anime.score = kp == null ? 0 : kp.optDouble("value", 0);
        anime.age = raw.optJSONObject("restriction") == null ? "" : raw.optJSONObject("restriction").optString("age", "");
        JSONObject gallery = raw.optJSONObject("gallery");
        anime.poster = safeImageUrl(gallery == null ? "" : gallery.optString("posterUrl", ""));
        anime.description = plain(raw.optString("description", ""));
        anime.countries = String.join(", ", countries);
        anime.genres.addAll(genres);
        anime.status = normalizeStatus(raw.optString("status", "released"));
        anime.episodes = raw.optInt("episodes", raw.optInt("episodesCount", 0));
        anime.episodesAired = raw.optInt("episodesAired", anime.episodes);
        if (gallery != null) {
            String cover = safeImageUrl(gallery.optString("coverUrl", ""));
            if (!cover.isEmpty() && !anime.screenshots.contains(cover)) anime.screenshots.add(cover);
        }
        if (imdb != null && anime.imdbId.isEmpty()) anime.imdbId = LiveActionCatalog.normalizeImdbId(imdb.optString("id", ""));
        return anime;
    }

    static int classify(String rawType, List<String> countries, List<String> genres) {
        String type = rawType == null ? "" : rawType.toLowerCase(Locale.ROOT);
        boolean anime = false;
        if (genres != null) {
            for (String genre : genres) {
                String g = genre == null ? "" : genre.toLowerCase(Locale.ROOT);
                if (g.equals("аниме") || g.equals("мультфильм") || g.equals("anime") || g.equals("animation")) anime = true;
            }
        }
        boolean series = type.contains("series") || type.contains("serial") || type.contains("tv") || type.contains("show");
        boolean film = type.contains("film") || type.contains("movie") || type.equals("cinema");
        if (!series && !film) series = type.contains("ser");
        if (series && !anime && isAsianCountries(countries, genres)) return LiveActionCatalog.DORAMAS;
        if (series) return LiveActionCatalog.SERIES;
        if (film) return LiveActionCatalog.FILMS;
        return LiveActionCatalog.FILMS;
    }

    static boolean isAsianCountries(List<String> countries, List<String> genres) {
        if (countries != null) {
            for (String value : countries) {
                String country = value == null ? "" : value.toLowerCase(Locale.ROOT).trim();
                if (country.equals("kr") || country.equals("jp") || country.equals("cn") || country.equals("tw") || country.equals("th") || country.equals("hk")) return true;
                for (String term : ASIAN_COUNTRIES) if (country.contains(term)) return true;
            }
        }
        if (genres != null) {
            for (String value : genres) if (value != null && value.toLowerCase(Locale.ROOT).contains("дорам")) return true;
        }
        return false;
    }

    static ArrayList<PlayerOption> allohaEpisodePlayers(JSONObject data, int season, int episode) {
        ArrayList<PlayerOption> out = new ArrayList<>();
        if (data == null) return out;
        String base = safePlayerUrl(data.optString("iframe", ""));
        JSONObject episodeObj = null;
        JSONObject seasonObj = null;
        if (season > 0 && episode > 0) {
            JSONObject seasons = data.optJSONObject("seasons");
            seasonObj = seasons == null ? null : seasons.optJSONObject(String.valueOf(season));
            JSONObject episodes = seasonObj == null ? null : seasonObj.optJSONObject("episodes");
            episodeObj = episodes == null ? null : episodes.optJSONObject(String.valueOf(episode));
            JSONObject translations = episodeObj == null ? null : episodeObj.optJSONObject("translation");
            addAllohaTranslations(out, translations, true);
            if (out.isEmpty() && seasonObj != null) {
                String seasonIframe = safePlayerUrl(seasonObj.optString("iframe", ""));
                if (!seasonIframe.isEmpty()) addPlayer(out, new PlayerOption("Оригинал", "Alloha", "HD", episodeUrl(seasonIframe, season, episode)));
            }
        } else {
            addAllohaTranslations(out, data.optJSONObject("translation_iframe"), false);
        }
        if (out.isEmpty() && !base.isEmpty()) {
            String url = season > 0 && episode > 0 ? episodeUrl(base, season, episode) : base;
            addPlayer(out, new PlayerOption("Оригинал", "Alloha", "HD", url));
        }
        return out;
    }

    static String episodeUrl(String raw, int season, int episode) {
        String safe = safePlayerUrl(raw);
        if (safe.isEmpty() || season <= 0 || episode <= 0) return safe;
        try {
            URI uri = new URI(safe);
            String query = uri.getRawQuery();
            ArrayList<String> retained = new ArrayList<>();
            if (query != null && !query.isEmpty()) {
                for (String pair : query.split("&")) {
                    String key = pair.contains("=") ? pair.substring(0, pair.indexOf('=')) : pair;
                    String decoded = URLDecoder.decode(key, StandardCharsets.UTF_8.name());
                    if (!"season".equalsIgnoreCase(decoded) && !"episode".equalsIgnoreCase(decoded)) retained.add(pair);
                }
            }
            retained.add("season=" + season);
            retained.add("episode=" + episode);
            String nextQuery = String.join("&", retained);
            return new URI(uri.getScheme(), uri.getRawAuthority(), uri.getRawPath(), nextQuery, uri.getRawFragment()).toASCIIString();
        } catch (Exception ignored) {
            String delimiter = safe.contains("?") ? "&" : "?";
            return safe + delimiter + "season=" + season + "&episode=" + episode;
        }
    }

    static String safePlayerUrl(String value) {
        String normalized = normalizeUrl(value);
        if (normalized.isEmpty()) return "";
        try {
            String host = new URI(normalized).getHost();
            if (host == null) return "";
            host = host.toLowerCase(Locale.ROOT);
            for (String allowed : ALLOWED_PLAYER_HOSTS) {
                if (host.equals(allowed) || host.endsWith("." + allowed)) return normalized;
            }
        } catch (Exception ignored) {}
        return "";
    }

    static String safeImageUrl(String value) {
        return normalizeUrl(value);
    }

    private static String normalizeUrl(String value) {
        if (value == null) return "";
        String raw = value.trim().replace("&amp;", "&").replace("\\/", "/").replace(" ", "%20");
        if (raw.isEmpty()) return "";
        if (raw.startsWith("//")) raw = "https:" + raw;
        try {
            URI uri = new URI(raw);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (host == null || uri.getUserInfo() != null || isPrivateHost(host)) return "";
            if ("http".equalsIgnoreCase(scheme)) {
                uri = new URI("https", uri.getRawAuthority(), uri.getRawPath(), uri.getRawQuery(), uri.getRawFragment());
            } else if (!"https".equalsIgnoreCase(scheme)) {
                return "";
            }
            return uri.toASCIIString();
        } catch (Exception ignored) {
            return "";
        }
    }

    private static boolean isPrivateHost(String host) {
        String h = host == null ? "" : host.toLowerCase(Locale.ROOT);
        return h.equals("localhost") || h.endsWith(".local") || h.equals("::1")
                || h.startsWith("127.") || h.startsWith("10.") || h.startsWith("192.168.")
                || h.startsWith("169.254.") || h.matches("172\\.(1[6-9]|2[0-9]|3[01])\\..*");
    }

    private static void addCollapsEpisodes(Anime anime, JSONObject raw, int collapsId) {
        JSONArray seasons = raw.optJSONArray("seasons");
        int sequence = 0;
        for (int i = 0; seasons != null && i < seasons.length(); i++) {
            JSONObject season = seasons.optJSONObject(i);
            if (season == null) continue;
            int seasonNumber = season.optInt("season", i + 1);
            JSONArray episodes = season.optJSONArray("episodes");
            for (int j = 0; episodes != null && j < episodes.length(); j++) {
                JSONObject epRaw = episodes.optJSONObject(j);
                if (epRaw == null) continue;
                int episodeNumber = epRaw.optInt("episode", j + 1);
                String url = safePlayerUrl(epRaw.optString("iframe_url", ""));
                if (url.isEmpty() && collapsId > 0) url = episodeUrl(COLLAPS_EMBED + "/embed/movie/" + collapsId, seasonNumber, episodeNumber);
                if (url.isEmpty()) continue;
                Anime.Episode episode = new Anime.Episode();
                episode.id = anime.id + "-" + seasonNumber + "-" + episodeNumber;
                episode.number = ++sequence;
                episode.name = epRaw.optString("name", "").trim();
                episode.airDate = epRaw.optString("release", "").trim();
                Anime.Variant variant = new Anime.Variant("Выбрать озвучку", "Collaps", url);
                variant.displayName = "Collaps · меню озвучек";
                episode.variants.add(variant);
                anime.episodeList.add(episode);
            }
        }
        if (anime.episodeList.isEmpty() && LiveActionCatalog.FILMS == categoryOf(anime.type)) {
            String url = safePlayerUrl(raw.optString("iframe_url", ""));
            if (url.isEmpty() && collapsId > 0) url = COLLAPS_EMBED + "/embed/movie/" + collapsId;
            if (!url.isEmpty()) {
                Anime.Episode movie = new Anime.Episode();
                movie.id = anime.id + "-0-1";
                movie.number = 1;
                movie.name = "Фильм";
                Anime.Variant variant = new Anime.Variant("Выбрать озвучку", "Collaps", url);
                variant.displayName = "Collaps · меню озвучек";
                movie.variants.add(variant);
                anime.episodeList.add(movie);
            }
        }
    }

    private static int categoryOf(String type) {
        return "Фильм".equalsIgnoreCase(type) ? LiveActionCatalog.FILMS : LiveActionCatalog.SERIES;
    }

    private static int explicitCategory(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (value.equals("film") || value.equals("movie") || value.equals("фильм")) return LiveActionCatalog.FILMS;
        if (value.equals("dorama") || value.equals("дорама")) return LiveActionCatalog.DORAMAS;
        if (value.equals("series") || value.equals("serial") || value.equals("сериал")) return LiveActionCatalog.SERIES;
        return LiveActionCatalog.ANIME;
    }

    private static String categoryName(int category) {
        if (category == LiveActionCatalog.DORAMAS) return "Дорама";
        if (category == LiveActionCatalog.SERIES) return "Сериал";
        return "Фильм";
    }

    private static ArrayList<String> objectNames(JSONArray rows) {
        ArrayList<String> out = new ArrayList<>();
        for (int i = 0; rows != null && i < rows.length(); i++) {
            Object value = rows.opt(i);
            String name = value instanceof JSONObject
                    ? first(((JSONObject) value).optString("name", ""), ((JSONObject) value).optString("title", ""))
                    : value == null ? "" : String.valueOf(value).trim();
            if (!name.isEmpty() && !out.contains(name)) out.add(name);
        }
        return out;
    }

    private static ArrayList<String> stringArray(Object raw) {
        ArrayList<String> out = new ArrayList<>();
        if (raw instanceof JSONArray) {
            JSONArray array = (JSONArray) raw;
            for (int i = 0; i < array.length(); i++) {
                Object value = array.opt(i);
                String text = value instanceof JSONObject
                        ? first(((JSONObject) value).optString("name", ""), ((JSONObject) value).optString("title", ""))
                        : value == null ? "" : String.valueOf(value).trim();
                if (!text.isEmpty() && !out.contains(text)) out.add(text);
            }
        } else if (raw instanceof JSONObject) {
            JSONObject object = (JSONObject) raw;
            java.util.Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                String text = object.optString(key, "").trim();
                if (!text.isEmpty() && !out.contains(text)) out.add(text);
            }
        }
        return out;
    }

    private static double number(JSONObject raw, String... keys) {
        for (String key : keys) {
            Object value = raw.opt(key);
            if (value instanceof JSONObject) value = ((JSONObject) value).opt("value");
            if (value == null || value == JSONObject.NULL) continue;
            try {
                double number = Double.parseDouble(String.valueOf(value));
                if (Double.isFinite(number) && number > 0) return number;
            } catch (Exception ignored) {}
        }
        return 0;
    }

    private static int durationMinutes(String value) {
        if (value == null || value.trim().isEmpty()) return 0;
        Matcher matcher = Pattern.compile("\\d+").matcher(value);
        if (!matcher.find()) return 0;
        try { return Integer.parseInt(matcher.group()); } catch (Exception ignored) { return 0; }
    }

    private static String normalizeStatus(String value) {
        String status = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (status.contains("ongoing") || status.contains("releasing") || status.contains("онго") || status.contains("выходит")) return "ongoing";
        if (status.contains("released") || status.contains("finished") || status.contains("complete") || status.contains("заверш")) return "released";
        return "released";
    }

    private static void addAllohaTranslations(List<PlayerOption> out, JSONObject translations, boolean episode) {
        if (translations == null) return;
        java.util.Iterator<String> keys = translations.keys();
        while (keys.hasNext()) {
            JSONObject row = translations.optJSONObject(keys.next());
            if (row == null) continue;
            String url = safePlayerUrl(row.optString("iframe", ""));
            if (url.isEmpty()) continue;
            String name = first(row.optString("translation", ""), row.optString("name", ""), "Озвучка");
            addPlayer(out, new PlayerOption(name, "Alloha", row.optString("quality", "HD"), url));
        }
    }

    private static void addPlayer(List<PlayerOption> out, PlayerOption candidate) {
        if (candidate == null || candidate.url.isEmpty()) return;
        for (PlayerOption old : out) {
            if (old.url.equals(candidate.url) && old.player.equalsIgnoreCase(candidate.player)
                    && old.name.equalsIgnoreCase(candidate.name)) return;
        }
        out.add(candidate);
    }

    private static String lookupImdbId(ApiRepository repo, String query, int year) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) return "";
        try {
            JSONObject root = getJson(repo,
                    "https://v3.sg.media-imdb.com/suggestion/x/" + enc(q) + ".json", false);
            JSONArray rows = root.optJSONArray("d");
            String first = "";
            for (int i = 0; rows != null && i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null) continue;
                String id = row.optString("id", "");
                if (!id.matches("tt\\d+")) continue;
                if (first.isEmpty()) first = id;
                int foundYear = row.optInt("y", 0);
                if (year <= 0 || foundYear <= 0 || Math.abs(foundYear - year) <= 1) return id;
            }
            return first;
        } catch (Exception ignored) {
            return "";
        }
    }

    private static JSONObject chooseTvMazeShow(JSONArray rows, int year) {
        JSONObject first = null;
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            JSONObject show = row == null ? null : row.optJSONObject("show");
            if (show == null || show.optInt("id", 0) <= 0) continue;
            if (first == null) first = show;
            String premiered = show.optString("premiered", "");
            if (year > 0 && premiered.length() >= 4) {
                try {
                    if (Math.abs(Integer.parseInt(premiered.substring(0, 4)) - year) <= 1) return show;
                } catch (Exception ignored) {}
            } else if (year <= 0) {
                return show;
            }
        }
        return first;
    }

    private static JSONObject getJson(ApiRepository repo, String url, boolean patient) throws Exception {
        JSONObject object = new JSONObject(getText(repo, url, patient));
        String error = object.optString("error", "").trim();
        if (!error.isEmpty() && !"null".equalsIgnoreCase(error)) throw new java.io.IOException(error);
        return object;
    }

    private static String getText(ApiRepository repo, String url, boolean patient) throws Exception {
        LinkedHashMap<String, String> headers = new LinkedHashMap<>();
        headers.put("User-Agent", USER_AGENT);
        headers.put("Accept", "application/json, text/javascript, */*; q=0.9");
        return patient
                ? repo.requestPatient(url, "GET", null, false, headers)
                : repo.request(url, "GET", null, false, headers);
    }

    private static String getKodikPublicToken(ApiRepository repo) {
        try {
            LinkedHashMap<String, String> headers = new LinkedHashMap<>();
            headers.put("User-Agent", USER_AGENT);
            headers.put("Accept", "application/javascript, text/javascript, */*; q=0.8");
            String script = repo.request(KODIK_LOADER, "GET", null, false, headers);
            Matcher matcher = Pattern.compile("\\\"([a-z0-9]{32})\\\"").matcher(script);
            if (matcher.find()) return matcher.group(1);
        } catch (Exception ignored) {}
        try {
            String token = SourceResolver.token(repo);
            if (token != null && token.matches("[a-z0-9]{32}")) return token;
        } catch (Exception ignored) {}
        return "";
    }

    private static String plain(String value) {
        if (value == null || value.trim().isEmpty()) return "";
        try {
            String result = ApiRepository.plain(value);
            return result == null ? value.trim() : result;
        } catch (Exception ignored) {
            return value.trim();
        }
    }

    private static String first(String... values) {
        if (values == null) return "";
        for (String value : values) {
            if (value != null && !value.trim().isEmpty() && !"null".equalsIgnoreCase(value.trim())) return value.trim();
        }
        return "";
    }

    private static String clean(String value, String fallback) {
        String result = value == null ? "" : value.trim();
        return result.isEmpty() || "null".equalsIgnoreCase(result) ? fallback : result;
    }

    private static int parseInt(String value) {
        try { return Integer.parseInt(value == null ? "" : value.replaceAll("[^0-9]", "")); }
        catch (Exception ignored) { return 0; }
    }

    private static String enc(String value) {
        try { return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8.name()); }
        catch (Exception ignored) { return ""; }
    }
}
