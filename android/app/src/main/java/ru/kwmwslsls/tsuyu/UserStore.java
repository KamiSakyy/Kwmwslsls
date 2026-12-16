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
                map.put(key, title.toJson());
                added = true;
            }
            prefs(context).edit().putString("favorites", map.toString()).apply();
            return added;
        } catch (Exception ignored) { return false; }
    }

    public static void saveProgress(Context context, Title title, int season, int episode, String url) {
        try {
            JSONObject map = new JSONObject(prefs(context).getString("history", "{}"));
            JSONObject entry = title.toJson();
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
        prefs(context).edit().putString("site_api_base", value == null ? "" : value.trim()).apply();
    }

    public static void clearHistory(Context context) {
        prefs(context).edit().putString("history", "{}").apply();
    }
}
