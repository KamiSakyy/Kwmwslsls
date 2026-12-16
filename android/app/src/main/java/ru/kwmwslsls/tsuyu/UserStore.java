package ru.kwmwslsls.tsuyu;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

public final class UserStore {
    private static final String PREFS = "tsuyu.local.v1";
    private UserStore() { }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static List<Title> favorites(Context context) {
        List<Title> out = new ArrayList<>();
        try {
            JSONObject map = new JSONObject(prefs(context).getString("favorites", "{}"));
            Iterator<String> keys = map.keys();
            while (keys.hasNext()) {
                JSONObject item = map.optJSONObject(keys.next());
                if (item != null) out.add(Title.fromJson(item));
            }
        } catch (Exception ignored) { }
        return out;
    }

    public static boolean isFavorite(Context context, Title title) {
        try {
            JSONObject map = new JSONObject(prefs(context).getString("favorites", "{}"));
            return map.has(title.stableKey());
        } catch (Exception ignored) { return false; }
    }

    public static boolean toggleFavorite(Context context, Title title) {
        boolean added;
        try {
            JSONObject map = new JSONObject(prefs(context).getString("favorites", "{}"));
            String key = title.stableKey();
            if (map.has(key)) {
                map.remove(key);
                added = false;
            } else {
                map.put(key, title.toCompactJson());
                added = true;
            }
            prefs(context).edit().putString("favorites", map.toString()).apply();
            title.favorited = added;
            return added;
        } catch (Exception ignored) { return false; }
    }

    public static void addFavorite(Context context, Title title) {
        if (title == null) return;
        try {
            JSONObject map = new JSONObject(prefs(context).getString("favorites", "{}"));
            map.put(title.stableKey(), title.toCompactJson());
            title.favorited = true;
            prefs(context).edit().putString("favorites", map.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static void removeFavorite(Context context, Title title) {
        if (title == null) return;
        try {
            JSONObject map = new JSONObject(prefs(context).getString("favorites", "{}"));
            map.remove(title.stableKey());
            title.favorited = false;
            prefs(context).edit().putString("favorites", map.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static void mergeFavorites(Context context, List<Title> remote) {
        if (remote == null || remote.isEmpty()) return;
        try {
            JSONObject map = new JSONObject(prefs(context).getString("favorites", "{}"));
            for (Title title : remote) if (title != null) {
                title.favorited = true;
                map.put(title.stableKey(), title.toCompactJson());
            }
            prefs(context).edit().putString("favorites", map.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static void mergeHistoryEntry(Context context, Title title, int season, int episode,
                                         int progressSec, int durationSec, int progressPercent,
                                         boolean watched, String url) {
        if (title == null) return;
        try {
            JSONObject map = new JSONObject(prefs(context).getString("history", "{}"));
            JSONObject entry = title.toCompactJson();
            entry.put("progressSeason", Math.max(1, season));
            entry.put("progressEpisode", Math.max(1, episode));
            entry.put("progressSec", Math.max(0, progressSec));
            entry.put("durationSec", Math.max(0, durationSec));
            entry.put("progressPercent", Math.max(0, Math.min(100, progressPercent)));
            entry.put("watched", watched);
            entry.put("progressUrl", url == null ? "" : url);
            entry.put("playedAt", System.currentTimeMillis());
            map.put(title.stableKey(), entry);
            prefs(context).edit().putString("history", map.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static void saveProgress(Context context, Title title, int season, int episode, String url) {
        try {
            JSONObject map = new JSONObject(prefs(context).getString("history", "{}"));
            JSONObject previous = map.optJSONObject(title.stableKey());
            JSONObject entry = title.toCompactJson();
            if (previous != null && previous.optInt("progressSeason", 1) == season && previous.optInt("progressEpisode", 1) == episode) {
                for (String field : new String[]{"progressSec", "durationSec", "progressPercent", "watched"}) {
                    if (previous.has(field)) entry.put(field, previous.get(field));
                }
            }
            entry.put("progressSeason", season);
            entry.put("progressEpisode", episode);
            entry.put("progressUrl", url == null ? "" : url);
            entry.put("playedAt", System.currentTimeMillis());
            map.put(title.stableKey(), entry);
            prefs(context).edit().putString("history", map.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static List<Title> history(Context context) {
        List<Title> out = new ArrayList<>();
        List<Long> timestamps = new ArrayList<>();
        try {
            JSONObject map = new JSONObject(prefs(context).getString("history", "{}"));
            Iterator<String> keys = map.keys();
            while (keys.hasNext()) {
                JSONObject item = map.optJSONObject(keys.next());
                if (item != null) {
                    out.add(Title.fromJson(item));
                    timestamps.add(item.optLong("playedAt", 0));
                }
            }
            for (int i = 0; i < out.size(); i++) {
                for (int j = i + 1; j < out.size(); j++) {
                    if (timestamps.get(j) > timestamps.get(i)) {
                        Title t = out.get(i); out.set(i, out.get(j)); out.set(j, t);
                        Long n = timestamps.get(i); timestamps.set(i, timestamps.get(j)); timestamps.set(j, n);
                    }
                }
            }
        } catch (Exception ignored) { }
        return out;
    }

    public static int progressSeason(Context context, Title title) {
        return progressField(context, title, "progressSeason", 1);
    }

    public static int progressEpisode(Context context, Title title) {
        return progressField(context, title, "progressEpisode", 1);
    }

    public static int progressSeconds(Context context, Title title, int season, int episode) {
        try {
            JSONObject map = new JSONObject(prefs(context).getString("history", "{}"));
            JSONObject item = map.optJSONObject(title.stableKey());
            if (item == null || item.optInt("progressSeason", 1) != season || item.optInt("progressEpisode", 1) != episode) return 0;
            return Math.max(0, item.optInt("progressSec", 0));
        } catch (Exception ignored) { return 0; }
    }

    private static int progressField(Context context, Title title, String field, int fallback) {
        try {
            JSONObject map = new JSONObject(prefs(context).getString("history", "{}"));
            JSONObject item = map.optJSONObject(title.stableKey());
            return item == null ? fallback : item.optInt(field, fallback);
        } catch (Exception ignored) { return fallback; }
    }

    public static String apiBase(Context context) {
        return prefs(context).getString("site_api_base", "").trim();
    }

    public static void setApiBase(Context context, String value) {
        String next = value == null ? "" : value.trim();
        String previous = apiBase(context);
        prefs(context).edit().putString("site_api_base", next).apply();
        if (!previous.equals(next)) SiteApiClient.clearConnectionState(context);
    }

    public static String apiDisplayName(Context context) {
        return prefs(context).getString("api_display_name", "").trim();
    }

    public static String apiUsername(Context context) {
        return prefs(context).getString("api_username", "").trim();
    }

    public static void setApiUser(Context context, String displayName, String username) {
        prefs(context).edit()
                .putString("api_display_name", displayName == null ? "" : displayName.trim())
                .putString("api_username", username == null ? "" : username.trim())
                .apply();
    }

    public static void clearApiUser(Context context) {
        prefs(context).edit().remove("api_display_name").remove("api_username").apply();
    }

    public static void clearHistory(Context context) {
        prefs(context).edit().putString("history", "{}").apply();
    }

    public static String preferredBalancer(Context context) {
        String value = prefs(context).getString("preferred_balancer", "auto").trim().toLowerCase(java.util.Locale.ROOT);
        return value.isEmpty() ? "auto" : value;
    }

    public static void setPreferredBalancer(Context context, String value) {
        String clean = value == null || value.trim().isEmpty() ? "auto" : value.trim().toLowerCase(java.util.Locale.ROOT);
        prefs(context).edit().putString("preferred_balancer", clean).apply();
    }
}
