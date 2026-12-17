package com.tsuyu.line;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class SeasonEpisodesTest {
    private static Anime.Episode episode(String id, double number, String title) {
        Anime.Episode episode = new Anime.Episode();
        episode.id = id;
        episode.number = number;
        episode.name = title;
        return episode;
    }

    @Test public void extractsSortedSeasonsAndLocalEpisodeNumbersFromHyphenatedIds() {
        List<Anime.Episode> episodes = Arrays.asList(
                episode("tsuyu_liveaction:show-id-3-2", 5, "Episode 2"),
                episode("tsuyu_liveaction:show-id-1-10", 2, "Episode 10"),
                episode("tsuyu_liveaction:show-id-1-1", 1, "Episode 1"),
                episode("tsuyu_liveaction:show-id-3-1", 4, "Episode 1"));

        assertEquals(Arrays.asList(1, 3), SeasonEpisodes.seasons(episodes));
        assertEquals(3, SeasonEpisodes.seasonOf(episodes.get(0)));
        assertEquals(2, SeasonEpisodes.episodeOf(episodes.get(0)));
    }

    @Test public void filtersOneSeasonWithoutLosingAllSeasonOrder() {
        List<Anime.Episode> episodes = new ArrayList<>(Arrays.asList(
                episode("show-1-1", 1, "S1 E1"),
                episode("show-2-1", 2, "S2 E1"),
                episode("show-2-2", 3, "S2 E2")));

        assertEquals(3, SeasonEpisodes.inSeason(episodes, SeasonEpisodes.ALL_SEASONS).size());
        List<Anime.Episode> seasonTwo = SeasonEpisodes.inSeason(episodes, 2);
        assertEquals(2, seasonTwo.size());
        assertEquals("show-2-1", seasonTwo.get(0).id);
        assertEquals("show-2-2", seasonTwo.get(1).id);
        assertTrue(SeasonEpisodes.inSeason(episodes, 9).isEmpty());
    }

    @Test public void buildsSeasonAwareLabelsAndHonorsSpoilerSetting() {
        Anime.Episode episode = episode("show-4-7", 32, "The Long Night");

        assertEquals("Сезон 4 · серия 7 · The Long Night", SeasonEpisodes.episodeLabel(episode, false));
        assertEquals("Сезон 4 · серия 7", SeasonEpisodes.episodeLabel(episode, true));
        assertEquals("С4 · 7", SeasonEpisodes.compactLabel(episode, true));
        assertEquals("Серия 7", SeasonEpisodes.compactLabel(episode, false));
    }

    @Test public void ignoresMovieAndNonSeasonEpisodes() {
        Anime.Episode movie = episode("movie-id-0-1", 1, "Фильм");
        Anime.Episode ordinary = episode("anime-id-12", 12, "Серия 12");

        assertTrue(SeasonEpisodes.seasons(Arrays.asList(movie, ordinary)).isEmpty());
        assertEquals("Серия 12", SeasonEpisodes.compactLabel(ordinary, true));
        assertEquals("Фильм", SeasonEpisodes.episodeLabel(movie, false));
    }
}
