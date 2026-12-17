package ru.kwmwslsls.tsuyu;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class CatalogFilterTest {
    @Test public void normalizesMovieSeriesDoramaAndAnimeAliases() {
        Title film = title("Фильм", "movie", 2022, 8.2, "Драма");
        Title series = title("Сериал", "tv-series", 2020, 8.5, "Детектив");
        Title dorama = title("Дорама", "dorama", 2024, 8.9, "Романтика");
        Title anime = title("Аниме", "anime", 2023, 9.0, "Фэнтези");

        assertTrue(CatalogFilter.matchesCategory(film, "film"));
        assertTrue(CatalogFilter.matchesCategory(series, "series"));
        assertTrue(CatalogFilter.matchesCategory(dorama, "dorama"));
        assertTrue(CatalogFilter.matchesCategory(anime, "anime"));
        assertFalse(CatalogFilter.matchesCategory(anime, "film"));
        assertTrue(CatalogFilter.matchesCategory(film, "all"));
        assertFalse(CatalogFilter.matchesCategory(null, "all"));
    }

    @Test public void filtersBySearchAndGenreThenSortsByRatingOrYear() {
        Title first = title("Ночной город", "Night City", 2021, 7.2, "Фэнтези");
        Title second = title("Город теней", "City of Shadows", 2024, 9.1, "Фэнтези");
        Title unrelated = title("Другая история", "Another Story", 2025, 9.8, "Комедия");
        first.likesCount = 60;
        second.likesCount = 10;
        unrelated.likesCount = 80;
        List<Title> source = new ArrayList<>(Arrays.asList(first, second, unrelated));

        List<Title> byRating = CatalogFilter.filter(source, "all", "фэнтези", "город", "rating");
        assertEquals(Arrays.asList(second, first), byRating);
        List<Title> byYear = CatalogFilter.filter(source, "all", "", "", "year");
        assertEquals(unrelated, byYear.get(0));
        assertEquals(second, byYear.get(1));
        List<Title> byPopularity = CatalogFilter.filter(source, "all", "", "", "popular");
        assertEquals(unrelated, byPopularity.get(0));
        assertEquals(first, byPopularity.get(1));
    }

    @Test public void genresAreUniqueAndSortedForSelectedCategory() {
        Title a = title("A", "series", 2024, 8.0, "Драма", "Триллер");
        Title b = title("B", "series", 2023, 8.0, "драма", "Комедия");
        List<String> genres = CatalogFilter.genres(Arrays.asList(a, b), "series");
        assertEquals(3, genres.size());
        assertTrue(genres.contains("Драма"));
        assertTrue(genres.contains("Триллер"));
        assertTrue(genres.contains("Комедия"));
    }

    private static Title title(String name, String category, int year, double rating, String... genres) {
        Title title = new Title();
        title.title = name;
        title.originalTitle = name;
        title.category = category;
        title.year = year;
        title.rating = rating;
        title.genres.addAll(Arrays.asList(genres));
        return title;
    }
}
