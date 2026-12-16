package ru.kwmwslsls.tsuyu;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Small JSON-friendly model shared by the site's API, catalogue and player screens. */
public final class Title {
    public String id = "";
    public String kpId = "";
    public String imdbId = "";
    public String mediaType = "";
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

    public boolean isSeries() {
        if ("series".equalsIgnoreCase(mediaType) || "serial".equalsIgnoreCase(mediaType) || "tv".equalsIgnoreCase(mediaType)) return true;
        if ("film".equalsIgnoreCase(mediaType) || "movie".equalsIgnoreCase(mediaType)) return false;
        return "series".equalsIgnoreCase(category) || "dorama".equalsIgnoreCase(category)
                || "serial".equalsIgnoreCase(category)
                || ("anime".equalsIgnoreCase(category)
                && (episodesTotal > 0 || seasonsCount > 0 || !seasons.isEmpty()));
    }

    public String stableKey() {
        if (kpId != null && !kpId.trim().isEmpty()) return "kp:" + kpId;
        if (id != null && !id.trim().isEmpty()) return backend + ":" + id;
        return (title == null ? "title" : title.trim().toLowerCase()) + ":" + year;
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
        if (rating > 0) parts.add(String.format(java.util.Locale.US, "★ %.1f", rating));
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

    public JSONObject toJson() {
        JSONObject out = new JSONObject();
        try {
            out.put("id", safe(id));
            out.put("kpId", safe(kpId));
            out.put("imdbId", safe(imdbId));
            out.put("mediaType", safe(mediaType));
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
            for (Season season : seasons) seasonArray.put(season.toJson());
            out.put("seasons", seasonArray);
            JSONArray variantArray = new JSONArray();
            for (Variant variant : variants) variantArray.put(variant.toJson());
            out.put("variants", variantArray);
        } catch (JSONException ignored) {
        }
        return out;
    }

    public static Title fromJson(JSONObject in) {
        Title t = new Title();
        if (in == null) return t;
        t.id = in.optString("id", "");
        t.kpId = in.optString("kpId", "");
        t.imdbId = in.optString("imdbId", "");
        t.mediaType = in.optString("mediaType", "");
        t.title = in.optString("title", "Без названия");
        t.originalTitle = in.optString("origTitle", in.optString("originalTitle", ""));
        t.backend = in.optString("backend", "kodik");
        t.category = normalizeCategory(in.optString("category", in.optString("type", "series")));
        if ("kodik".equals(t.backend) && !"dorama".equals(t.category)) {
            String type = in.optString("type", "").toLowerCase();
            if (type.contains("anime")) t.category = "anime";
            else if (type.contains("movie") || type.contains("film")) t.category = "film";
            else if (type.contains("serial")) t.category = "series";
        }
        t.quality = in.optString("quality", "");
        t.age = in.optString("age", "");
        t.description = in.optString("description", in.optString("synopsis", ""));
        t.poster = in.optString("poster", in.optString("posterUrl", ""));
        t.backdrop = in.optString("backdrop", in.optString("coverUrl", t.poster));
        t.iframeUrl = in.optString("iframeUrl", in.optString("iframe_url", ""));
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
        if (t.backdrop.trim().isEmpty()) t.backdrop = t.poster;
        if (t.seasonsCount == 0) t.seasonsCount = t.seasons.size();
        return t;
    }

    private static double number(JSONObject object, String... keys) {
        for (String key : keys) {
            Object value = object.opt(key);
            if (value instanceof Number) return ((Number) value).doubleValue();
            if (value != null) {
                try { return Double.parseDouble(String.valueOf(value)); } catch (NumberFormatException ignored) { }
            }
        }
        return 0;
    }

    private static String normalizeCategory(String value) {
        String v = value == null ? "series" : value.toLowerCase(java.util.Locale.ROOT);
        if (v.contains("dorama") || v.contains("дорам")) return "dorama";
        if (v.contains("anime") || v.contains("аниме")) return "anime";
        if (v.contains("movie") || v.contains("film") || v.contains("фильм") || v.contains("мультфильм")) return "film";
        return "series";
    }

    private static void readStrings(JSONArray array, List<String> target) {
        if (array == null) return;
        for (int i = 0; i < array.length(); i++) {
            String item = array.optString(i, "").trim();
            if (!item.isEmpty() && !target.contains(item)) target.add(item);
        }
    }

    private static String safe(String value) { return value == null ? "" : value; }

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
            s.title = in.optString("name", in.optString("title", ""));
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
            e.title = in.optString("name", in.optString("title", ""));
            e.url = in.optString("iframeUrl", in.optString("iframe_url", in.optString("link", "")));
            e.still = in.optString("shot", in.optString("stillUrl", in.optString("still_url", "")));
            return e;
        }
    }

    public static final class Variant {
        public int id;
        public String title = "";
        public String type = "voice";
        public String quality = "";
        public String url = "";

        public JSONObject toJson() {
            JSONObject out = new JSONObject();
            try {
                out.put("id", id);
                out.put("title", safe(title));
                out.put("type", safe(type));
                out.put("quality", safe(quality));
                out.put("link", safe(url));
            } catch (JSONException ignored) { }
            return out;
        }

        public static Variant fromJson(JSONObject in) {
            Variant v = new Variant();
            v.id = in.optInt("id", 0);
            v.title = in.optString("title", in.optString("name", "Оригинал"));
            v.type = in.optString("type", "voice");
            v.quality = in.optString("quality", "");
            v.url = in.optString("link", in.optString("url", in.optString("iframeUrl", "")));
            return v;
        }
    }
}
