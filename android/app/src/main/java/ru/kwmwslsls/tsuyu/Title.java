package ru.kwmwslsls.tsuyu;

import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Small JSON-friendly model shared by the site's API, catalogue and player screens. */
public final class Title {
    private static final int MAX_COMPACT_EPISODES = 40;
    private static final int HANDOFF_CAPACITY = 24;
    private static final Map<String, Title> HANDOFF = new LinkedHashMap<String, Title>(32, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Title> eldest) {
            return size() > HANDOFF_CAPACITY;
        }
    };

    public String id = "";
    public String kpId = "";
    public String imdbId = "";
    public int collapsId;
    public String title = "Без названия";
    public String originalTitle = "";
    public String category = "series";
    public String quality = "";
    public String age = "";
    public String description = "";
    public String poster = "";
    public String backdrop = "";
    public String iframeUrl = "";
    public String backend = "kodik";
    public int year;
    public int seasonsCount;
    public int episodesTotal;
    public double rating;
    public double imdbRating;
    public boolean favorited;
    public boolean liked;
    public int likesCount;
    public final List<String> countries = new ArrayList<>();
    public final List<String> genres = new ArrayList<>();
    public final List<String> voices = new ArrayList<>();
    public final List<String> subtitles = new ArrayList<>();
    public final List<Season> seasons = new ArrayList<>();
    public final List<Variant> variants = new ArrayList<>();

    public static void putExtra(Intent intent, String key, Title title) {
        if (intent == null || key == null) return;
        if (title == null) {
            intent.putExtra(key, "{}");
            return;
        }
        String token = UUID.randomUUID().toString();
        synchronized (HANDOFF) {
            HANDOFF.put(token, title);
        }
        intent.putExtra(key + "_ref", token);
        intent.putExtra(key, title.toCompactJson().toString());
    }

    public static Title fromIntent(Intent intent, String key) {
        if (intent == null || key == null) return new Title();
        String token = intent.getStringExtra(key + "_ref");
        if (token != null && !token.isEmpty()) {
            synchronized (HANDOFF) {
                Title cached = HANDOFF.get(token);
                if (cached != null) return cached;
            }
        }
        String encoded = intent.getStringExtra(key);
        if (encoded == null || encoded.trim().isEmpty()) return new Title();
        try {
            return fromJson(new JSONObject(encoded));
        } catch (Exception ignored) {
            return new Title();
        }
    }

    public boolean isSeries() {
        String c = category == null ? "" : category.toLowerCase(Locale.ROOT);
        return "series".equals(c) || "dorama".equals(c) || "serial".equals(c)
                || c.contains("series") || c.contains("tv")
                || ("anime".equals(c) && (episodesTotal > 0 || seasonsCount > 0 || !seasons.isEmpty()));
    }

    public int totalLoadedEpisodes() {
        int sum = 0;
        for (Season s : seasons) sum += s.episodes.size();
        return sum;
    }

    public String stableKey() {
        if (hasValue(kpId) && isDigits(kpId)) return "kp:" + kpId.trim();
        if (collapsId > 0) return "collaps:" + collapsId;
        if (hasValue(imdbId)) return "imdb:" + imdbId.trim();
        if (hasValue(id)) return backend + ":" + id.trim();
        return (title == null ? "title" : title.trim().toLowerCase(Locale.ROOT)) + ":" + year;
    }

    public String displayCategory() {
        if ("dorama".equalsIgnoreCase(category)) return "Дорама";
        if ("film".equalsIgnoreCase(category) || "movie".equalsIgnoreCase(category)) return "Фильм";
        if ("anime".equalsIgnoreCase(category)) return "Аниме";
        return "Сериал";
    }

    public String metadataLine() {
        List<String> parts = new ArrayList<>();
        if (year > 0) parts.add(String.valueOf(year));
        if (rating > 0) parts.add(String.format(Locale.US, "★ %.1f", rating));
        if (seasonsCount > 0) parts.add(seasonsCount + (seasonsCount == 1 ? " сезон" : " сез."));
        else if (episodesTotal > 0) parts.add(episodesTotal + " сер.");
        if (!countries.isEmpty()) parts.add(countries.get(0));
        StringBuilder joined = new StringBuilder();
        for (String part : parts) {
            if (joined.length() > 0) joined.append("  ·  ");
            joined.append(part);
        }
        return joined.toString();
    }

    public JSONObject toCompactJson() {
        return toJson(totalLoadedEpisodes() <= MAX_COMPACT_EPISODES, variants.size() <= 12);
    }

    public JSONObject toJson() {
        return toJson(true, true);
    }

    private JSONObject toJson(boolean includeSeasons, boolean includeVariants) {
        JSONObject out = new JSONObject();
        try {
            out.put("id", safe(id));
            out.put("kpId", safe(kpId));
            out.put("imdbId", safe(imdbId));
            out.put("collapsId", collapsId);
            out.put("title", safe(title));
            out.put("origTitle", safe(originalTitle));
            out.put("category", safe(category));
            out.put("quality", safe(quality));
            out.put("age", safe(age));
            out.put("description", safe(description));
            out.put("poster", safe(poster));
            out.put("backdrop", safe(backdrop));
            out.put("iframeUrl", safe(iframeUrl));
            out.put("backend", safe(backend));
            out.put("year", year);
            out.put("seasonsCount", seasonsCount);
            out.put("episodesTotal", episodesTotal);
            out.put("rating", rating);
            out.put("imdbRating", imdbRating);
            out.put("favorited", favorited);
            out.put("liked", liked);
            out.put("likesCount", likesCount);
            out.put("countries", new JSONArray(countries));
            out.put("genres", new JSONArray(genres));
            out.put("voices", new JSONArray(voices));
            out.put("subtitles", new JSONArray(subtitles));
            JSONArray seasonArray = new JSONArray();
            if (includeSeasons) {
                for (Season season : seasons) seasonArray.put(season.toJson());
            }
            out.put("seasons", seasonArray);
            JSONArray variantArray = new JSONArray();
            if (includeVariants) {
                for (Variant variant : variants) variantArray.put(variant.toJson());
            }
            out.put("variants", variantArray);
        } catch (JSONException ignored) {
        }
        return out;
    }

    public static Title fromJson(JSONObject in) {
        Title t = new Title();
        if (in == null) return t;
        t.id = clean(in, "id", "collapsId", "collaps_id");
        t.kpId = clean(in, "kpId", "kinopoiskId", "kinopoisk_id", "kp_id");
        t.imdbId = clean(in, "imdbId", "imdb_id");
        t.collapsId = in.optInt("collapsId", in.optInt("collaps_id", 0));
        t.title = clean(in, "title", "titleRu", "title_ru", "name", "title_orig");
        if (t.title.isEmpty()) t.title = "Без названия";
        t.originalTitle = clean(in, "origTitle", "originalTitle", "original_title", "titleOrig", "title_orig", "name_eng");
        t.backend = clean(in, "backend");
        if (t.backend.isEmpty()) t.backend = "kodik";
        t.category = normalizeCategory(clean(in, "category", "type", "mediaType", "media_type"));
        if ("kodik".equals(t.backend) && !"dorama".equals(t.category)) {
            String type = clean(in, "type").toLowerCase(Locale.ROOT);
            if (type.contains("anime")) t.category = "anime";
            else if (type.contains("movie") || type.contains("film")) t.category = "film";
            else if (type.contains("serial")) t.category = "series";
        }
        t.quality = clean(in, "quality");
        t.age = clean(in, "age", "ageRating", "age_rating");
        t.description = clean(in, "description", "synopsis");
        t.poster = clean(in, "poster", "posterUrl", "poster_url");
        t.backdrop = clean(in, "backdrop", "backdropUrl", "backdrop_url", "coverUrl", "cover_url");
        if (t.backdrop.isEmpty()) t.backdrop = t.poster;
        t.iframeUrl = clean(in, "iframeUrl", "iframe_url");
        t.year = in.optInt("year", 0);
        t.seasonsCount = in.optInt("seasonsCount", in.optInt("seasons_count", 0));
        t.episodesTotal = in.optInt("episodesTotal", in.optInt("episodes_total", 0));
        t.rating = number(in, "rating", "kpRating", "ratingKp", "kp_rating");
        t.imdbRating = number(in, "imdbRating", "ratingImdb", "imdb_rating");
        t.favorited = in.optBoolean("favorited", in.optBoolean("isFavorite", false));
        t.liked = in.optBoolean("liked", in.optBoolean("isLiked", false));
        t.likesCount = in.optInt("likesCount", in.optInt("likes_count", 0));
        readStrings(in.optJSONArray("countries"), t.countries);
        readStrings(in.optJSONArray("genres"), t.genres);
        readStrings(in.optJSONArray("voices"), t.voices);
        if (t.voices.isEmpty()) readStrings(in.optJSONArray("voiceActing"), t.voices);
        if (t.voices.isEmpty()) readStrings(in.optJSONArray("voice_acting"), t.voices);
        readStrings(in.optJSONArray("subtitles"), t.subtitles);
        if (t.subtitles.isEmpty()) readStrings(in.optJSONArray("subtitle"), t.subtitles);
        JSONArray seasons = in.optJSONArray("seasons");
        if (seasons == null) seasons = in.optJSONArray("seasonsData");
        if (seasons == null) seasons = in.optJSONArray("seasons_data");
        if (seasons != null) {
            for (int i = 0; i < seasons.length(); i++) {
                JSONObject s = seasons.optJSONObject(i);
                if (s != null) t.seasons.add(Season.fromJson(s));
            }
        }
        JSONArray variants = in.optJSONArray("variants");
        if (variants != null) {
            for (int i = 0; i < variants.length(); i++) {
                JSONObject v = variants.optJSONObject(i);
                if (v != null) t.variants.add(Variant.fromJson(v));
            }
        }
        if (t.collapsId <= 0) t.collapsId = inferCollapsId(t.iframeUrl, t.id, t.backend);
        if (t.backdrop.trim().isEmpty()) t.backdrop = t.poster;
        if (t.seasonsCount == 0) t.seasonsCount = t.seasons.size();
        return t;
    }

    public static int inferCollapsId(String iframeUrl, String id, String backend) {
        if (iframeUrl != null && iframeUrl.contains("/embed/movie/")) {
            int idx = iframeUrl.indexOf("/embed/movie/") + "/embed/movie/".length();
            int end = idx;
            while (end < iframeUrl.length() && Character.isDigit(iframeUrl.charAt(end))) end++;
            if (end > idx) {
                try { return Integer.parseInt(iframeUrl.substring(idx, end)); } catch (NumberFormatException ignored) { }
            }
        }
        if (("demo".equals(backend) || "collaps".equals(backend)) && isDigits(id)) {
            try { return Integer.parseInt(id.trim()); } catch (NumberFormatException ignored) { }
        }
        return 0;
    }

    public static boolean hasValue(String value) {
        if (value == null) return false;
        String t = value.trim();
        return !t.isEmpty() && !"null".equalsIgnoreCase(t) && !"undefined".equalsIgnoreCase(t);
    }

    public static boolean isDigits(String value) {
        if (!hasValue(value)) return false;
        String t = value.trim();
        for (int i = 0; i < t.length(); i++) if (!Character.isDigit(t.charAt(i))) return false;
        return true;
    }

    private static String clean(JSONObject object, String... keys) {
        if (object == null) return "";
        for (String key : keys) {
            if (!object.has(key) || object.isNull(key)) continue;
            String val = object.optString(key, "").trim();
            if (!val.isEmpty() && !"null".equalsIgnoreCase(val)) return val;
        }
        return "";
    }

    private static double number(JSONObject object, String... keys) {
        for (String key : keys) {
            if (!object.has(key) || object.isNull(key)) continue;
            Object value = object.opt(key);
            if (value instanceof Number) {
                double d = ((Number) value).doubleValue();
                if (!Double.isNaN(d) && !Double.isInfinite(d)) return d;
            } else if (value != null) {
                try {
                    double d = Double.parseDouble(String.valueOf(value).trim());
                    if (!Double.isNaN(d) && !Double.isInfinite(d)) return d;
                } catch (NumberFormatException ignored) { }
            }
        }
        return 0;
    }

    private static String normalizeCategory(String value) {
        String v = value == null || value.isEmpty() ? "series" : value.toLowerCase(Locale.ROOT);
        if (v.contains("dorama") || v.contains("дорам")) return "dorama";
        if (v.contains("anime") || v.contains("аниме")) return "anime";
        if (v.contains("movie") || v.contains("film") || v.contains("фильм") || v.contains("мультфильм")) return "film";
        return "series";
    }

    private static void readStrings(JSONArray array, List<String> target) {
        if (array == null) return;
        for (int i = 0; i < array.length(); i++) {
            if (array.isNull(i)) continue;
            String item = array.optString(i, "").trim();
            if (!item.isEmpty() && !"null".equalsIgnoreCase(item) && !target.contains(item)) target.add(item);
        }
    }

    private static String safe(String value) { return hasValue(value) ? value.trim() : ""; }

    public static final class Season {
        public int number;
        public String title = "";
        public final List<Episode> episodes = new ArrayList<>();

        public JSONObject toJson() {
            JSONObject out = new JSONObject();
            try {
                out.put("season", number);
                out.put("name", safe(title));
                JSONArray arr = new JSONArray();
                for (Episode episode : episodes) arr.put(episode.toJson());
                out.put("episodes", arr);
            } catch (JSONException ignored) { }
            return out;
        }

        public static Season fromJson(JSONObject in) {
            Season s = new Season();
            s.number = in.optInt("season", in.optInt("num", 1));
            s.title = clean(in, "name", "title");
            JSONArray array = in.optJSONArray("episodes");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    JSONObject e = array.optJSONObject(i);
                    if (e != null) {
                        Episode episode = Episode.fromJson(e);
                        if (!e.has("season")) episode.season = s.number;
                        s.episodes.add(episode);
                    }
                }
            }
            return s;
        }
    }

    public static final class Episode {
        public int number;
        public String title = "";
        public String url = "";
        public String still = "";
        public int season;

        public JSONObject toJson() {
            JSONObject out = new JSONObject();
            try {
                out.put("episode", number);
                out.put("name", safe(title));
                out.put("iframeUrl", safe(url));
                out.put("shot", safe(still));
                out.put("season", season);
            } catch (JSONException ignored) { }
            return out;
        }

        public static Episode fromJson(JSONObject in) {
            Episode e = new Episode();
            e.number = in.optInt("episode", in.optInt("num", 1));
            e.season = in.optInt("season", 1);
            e.title = clean(in, "name", "title");
            e.url = clean(in, "iframeUrl", "iframe_url", "link");
            e.still = clean(in, "shot", "stillUrl", "still_url");
            return e;
        }
    }

    public static final class Variant {
        public int id;
        public String source = "";
        public String title = "";
        public String type = "voice";
        public String quality = "";
        public String url = "";
        public String regionHint = "";

        public JSONObject toJson() {
            JSONObject out = new JSONObject();
            try {
                out.put("id", id);
                out.put("source", safe(source));
                out.put("title", safe(title));
                out.put("type", safe(type));
                out.put("quality", safe(quality));
                out.put("link", safe(url));
                out.put("regionHint", safe(regionHint));
            } catch (JSONException ignored) { }
            return out;
        }

        public static Variant fromJson(JSONObject in) {
            Variant v = new Variant();
            v.id = in.optInt("id", 0);
            v.source = clean(in, "source");
            v.title = clean(in, "title", "name");
            if (v.title.isEmpty()) v.title = "Оригинал";
            v.type = clean(in, "type");
            if (v.type.isEmpty()) v.type = "voice";
            v.quality = clean(in, "quality");
            v.url = clean(in, "link", "url", "iframeUrl", "iframe_url");
            v.regionHint = clean(in, "regionHint");
            return v;
        }
    }
}
