package com.tsuyu.line;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Helpers for showing season and local-episode coordinates stored in live-action episode IDs. */
final class SeasonEpisodes {
    static final int ALL_SEASONS = 0;
    private static final Pattern COORDINATES = Pattern.compile("-(\\d+)-(\\d+)$");

    private SeasonEpisodes() {}

    static int seasonOf(Anime.Episode episode) {
        return coordinates(episode)[0];
    }

    static int episodeOf(Anime.Episode episode) {
        return coordinates(episode)[1];
    }

    static List<Integer> seasons(Collection<Anime.Episode> episodes) {
        TreeSet<Integer> sorted = new TreeSet<>();
        if (episodes != null) {
            for (Anime.Episode episode : episodes) {
                int season = seasonOf(episode);
                if (season > 0) sorted.add(season);
            }
        }
        return new ArrayList<>(sorted);
    }

    static List<Anime.Episode> inSeason(Collection<Anime.Episode> episodes, int season) {
        ArrayList<Anime.Episode> result = new ArrayList<>();
        if (episodes == null) return result;
        for (Anime.Episode episode : episodes) {
            if (episode == null) continue;
            if (season == ALL_SEASONS || seasonOf(episode) == season) result.add(episode);
        }
        return result;
    }

    static String episodeLabel(Anime.Episode episode, boolean hideSpoilers) {
        if (episode == null) return "";
        int season = seasonOf(episode);
        int localEpisode = episodeOf(episode);
        if (season <= 0 || localEpisode <= 0) return episode.label();

        String label = "Сезон " + season + " · серия " + localEpisode;
        if (episode.future && !episode.hasContent()) {
            String date = episode.airDate == null ? "" : episode.airDate.trim();
            if (!date.isEmpty()) label += " · " + date;
        } else if (!hideSpoilers) {
            String title = episode.name == null ? "" : episode.name.trim();
            if (!title.isEmpty() && !title.startsWith("Сезон ")) label += " · " + title;
        }
        return label;
    }

    /** A short season-aware caption for episode cards and player pills. */
    static String compactLabel(Anime.Episode episode, boolean includeSeason) {
        if (episode == null) return "";
        int season = seasonOf(episode);
        int localEpisode = episodeOf(episode);
        if (season <= 0 || localEpisode <= 0) return "Серия " + number(episode.number);
        return includeSeason ? "С" + season + " · " + localEpisode : "Серия " + localEpisode;
    }

    static String seasonLabel(int season) {
        return season == ALL_SEASONS ? "Все сезоны" : "Сезон " + season;
    }

    private static int[] coordinates(Anime.Episode episode) {
        if (episode == null || episode.id == null) return new int[]{0, 0};
        Matcher matcher = COORDINATES.matcher(episode.id);
        if (!matcher.find()) return new int[]{0, 0};
        try {
            int season = Integer.parseInt(matcher.group(1));
            int number = Integer.parseInt(matcher.group(2));
            return season > 0 && number > 0 ? new int[]{season, number} : new int[]{0, 0};
        } catch (NumberFormatException ignored) {
            return new int[]{0, 0};
        }
    }

    private static String number(double value) {
        if (Double.isFinite(value) && value == Math.floor(value)) return String.valueOf((long) value);
        return Double.isFinite(value) ? String.valueOf(value) : "1";
    }
}
