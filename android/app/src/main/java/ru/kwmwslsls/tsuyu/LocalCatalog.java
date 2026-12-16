package ru.kwmwslsls.tsuyu;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class LocalCatalog {
    private LocalCatalog() { }

    public static List<Title> load(Context context) {
        List<Title> titles = new ArrayList<>();
        try (InputStream input = context.getAssets().open("catalog.json");
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = input.read(buffer)) != -1) output.write(buffer, 0, n);
            JSONArray array = new JSONArray(output.toString(StandardCharsets.UTF_8.name()));
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item != null) titles.add(Title.fromJson(item));
            }
        } catch (Exception ignored) {
        }
        return titles;
    }
}
