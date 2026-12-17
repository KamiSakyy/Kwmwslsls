package ru.kwmwslsls.tsuyu;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Shared category, text, genre and sort rules for local and live catalog responses. */
public final class CatalogFilter {
    private CatalogFilter() { }

    public static boolean matchesCategory(Title title, String category) {
        if (title == null) return false;
        String wanted = normalizeCategory(category);
        if (wanted.isEmpty() || "all".equals(wanted)) return true;
        return wanted.equals(normalizeCategory(title.category));
    }

    public static List<Title> filter(List<Title> source, String category, String genre,
                                     String query, String sort) {
        List<Title> result = new ArrayList<>();
        if (source == null) return result;
        String wantedGenre = normalize(genre);
        String wantedQuery = normalize(query);
        for (Title title : source) {
            if (title == null || !matchesCategory(title, category)) continue;
            if (!wantedGenre.isEmpty() && !hasGenre(title, wantedGenre)) continue;
            if (!wantedQuery.isEmpty() && !matchesQuery(title, wantedQuery)) continue;
            result.add(title);
        }
        Comparator<Title> comparator;
        if ("year".equalsIgnoreCase(sort)) {
            comparator = (a, b) -> {
                int year = Integer.compare(b.year, a.year);
                return year != 0 ? year : Double.compare(b.rating, a.rating);
            };
        } else if ("popular".equalsIgnoreCase(sort)) {
            comparator = (a, b) -> {
                int likes = Integer.compare(b.likesCount, a.likesCount);
                return likes != 0 ? likes : Double.compare(b.rating, a.rating);
            };
        } else {
            comparator = (a, b) -> {
                int rating = Double.compare(b.rating, a.rating);
                return rating != 0 ? rating : Integer.compare(b.year, a.year);
            };
        }
        result.sort(comparator);
        return result;
    }

    public static List<String> genres(List<Title> source, String category) {
        Map<String, String> unique = new LinkedHashMap<>();
        if (source != null) {
            for (Title title : source) {
                if (title == null || !matchesCategory(title, category)) continue;
                for (String genre : title.genres) {
                    if (genre == null || genre.trim().isEmpty()) continue;
                    String key = normalize(genre);
                    unique.putIfAbsent(key, genre.trim());
                }
            }
        }
        List<String> result = new ArrayList<>(unique.values());
        Collator collator = Collator.getInstance(Locale.forLanguageTag("ru"));
        result.sort(collator);
        return result;
    }

    private static boolean matchesQuery(Title title, String query) {
        return normalize(title.title).contains(query) || normalize(title.originalTitle).contains(query);
    }

    private static boolean hasGenre(Title title, String genre) {
        for (String value : title.genres) {
            if (normalize(value).contains(genre)) return true;
        }
        return false;
    }

    private static String normalizeCategory(String value) {
        String category = normalize(value);
        if (category.isEmpty() || "all".equals(category) || "все".equals(category)) return "all";
        if (category.contains("dorama") || category.contains("дорам")) return "dorama";
        if (category.contains("anime") || category.contains("аниме")) return "anime";
        if (category.contains("film") || category.contains("movie") || category.contains("фильм")) return "film";
        if (category.contains("series") || category.contains("serial") || category.contains("сериал")
                || category.equals("tv") || category.contains("tv-")) return "series";
        return category;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
