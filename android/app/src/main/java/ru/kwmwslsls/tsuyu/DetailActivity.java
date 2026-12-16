package ru.kwmwslsls.tsuyu;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class DetailActivity extends Activity {
    public static final String EXTRA_TITLE = "title_json";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private Title title;
    private List<KodikApi.Cut> cuts = new ArrayList<>();
    private List<Title.Variant> siteVariants = new ArrayList<>();
    private KodikApi.Cut selectedCut;
    private int selectedSeason = 1;
    private LinearLayout seasonChips;
    private LinearLayout episodeList;
    private LinearLayout variantList;
    private TextView playButton;
    private TextView bookmarkButton;
    private int detailGeneration;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        if (android.os.Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(true);
        String encoded = getIntent().getStringExtra(EXTRA_TITLE);
        try { title = Title.fromJson(new JSONObject(encoded == null ? "{}" : encoded)); }
        catch (Exception ignored) { title = new Title(); }
        setContentView(R.layout.activity_detail);
        bindViews();
        renderDetail();
        loadDetails();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }

    private void bindViews() {
        ImageButton back = findViewById(R.id.detail_back);
        back.setOnClickListener(v -> finish());
        ImageButton favorite = findViewById(R.id.detail_favorite);
        favorite.setOnClickListener(v -> toggleFavorite(favorite));
        bookmarkButton = findViewById(R.id.detail_bookmark);
        bookmarkButton.setOnClickListener(v -> toggleFavorite(favorite));
        playButton = findViewById(R.id.detail_play);
        playButton.setOnClickListener(v -> startPlayback(null));
        seasonChips = findViewById(R.id.season_chips);
        episodeList = findViewById(R.id.episode_list);
        variantList = findViewById(R.id.detail_variants);
        TextView titleText = findViewById(R.id.detail_title);
        titleText.setText(title.title);
        String meta = title.year > 0 ? String.valueOf(title.year) : "";
        if (!title.countries.isEmpty()) meta += (meta.isEmpty() ? "" : "  ·  ") + title.countries.get(0);
        if (!title.genres.isEmpty()) meta += (meta.isEmpty() ? "" : "  ·  ") + title.genres.get(0);
        if (title.rating > 0) meta += (meta.isEmpty() ? "" : "  ·  ") + String.format(java.util.Locale.US, "★ %.1f", title.rating);
        if (title.episodesTotal > 0) meta += (meta.isEmpty() ? "" : "  ·  ") + title.episodesTotal + " сер.";
        ((TextView) findViewById(R.id.detail_meta)).setText(meta.trim().isEmpty() ? title.displayCategory() : meta);
        ((TextView) findViewById(R.id.detail_description)).setText(title.description.trim().isEmpty() ? "Описание пока не добавлено." : title.description);
        ((TextView) findViewById(R.id.detail_source_hint)).setText(
                title.backend.startsWith("site") || "demo".equals(title.backend)
                        ? "Источники и выбор дорожек зависят от API сайта."
                        : "Встроенный источник · плеер откроется внутри TSUYU.");
        ImageView backdrop = findViewById(R.id.detail_backdrop);
        backdrop.setBackgroundResource(R.drawable.bg_poster_placeholder);
        ArtworkLoader.load(backdrop, title.backdrop.trim().isEmpty() ? title.poster : title.backdrop);
        updateFavorite(favorite);
    }

    private void renderDetail() {
        if (title == null) return;
        seasonChips.removeAllViews();
        episodeList.removeAllViews();
        List<Title.Season> seasons = activeSeasons();
        if (!title.isSeries() && seasons.isEmpty()) {
            findViewById(R.id.detail_episodes_title).setVisibility(View.GONE);
            findViewById(R.id.seasons_scroll).setVisibility(View.GONE);
            episodeList.setVisibility(View.GONE);
        } else {
            findViewById(R.id.detail_episodes_title).setVisibility(View.VISIBLE);
            episodeList.setVisibility(View.VISIBLE);
            if (seasons.size() > 1) {
                findViewById(R.id.seasons_scroll).setVisibility(View.VISIBLE);
                for (Title.Season season : seasons) {
                    TextView chip = Ui.chip(this, "Сезон " + season.number, selectedSeason == season.number);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                    lp.rightMargin = Ui.dp(this, 8);
                    chip.setOnClickListener(v -> {
                        Ui.tap(v);
                        selectedSeason = season.number;
                        renderDetail();
                    });
                    seasonChips.addView(chip, lp);
                }
            } else {
                findViewById(R.id.seasons_scroll).setVisibility(View.GONE);
            }
            List<Title.Episode> episodes = episodesForSelectedSeason(seasons);
            int count = Math.min(episodes.size(), 48);
            for (int i = 0; i < count; i++) {
                Title.Episode episode = episodes.get(i);
                View row = android.view.LayoutInflater.from(this).inflate(R.layout.item_episode, episodeList, false);
                ImageView still = row.findViewById(R.id.episode_image);
                still.setBackgroundResource(R.drawable.bg_poster_placeholder);
                ArtworkLoader.load(still, episode.still.trim().isEmpty() ? title.backdrop : episode.still);
                ((TextView) row.findViewById(R.id.episode_name)).setText(
                        episode.title == null || episode.title.trim().isEmpty() ? "Серия " + episode.number : episode.title);
                String episodeMeta = "Серия " + episode.number;
                if (episode.season > 0) episodeMeta = "Сезон " + episode.season + " · " + episodeMeta;
                ((TextView) row.findViewById(R.id.episode_meta)).setText(episodeMeta);
                row.setOnClickListener(v -> { Ui.tap(v); startPlayback(episode); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.bottomMargin = Ui.dp(this, 7);
                episodeList.addView(row, lp);
            }
        }
        renderVariants();
        if (playButton != null) playButton.setText(title.isSeries() ? "▶   Смотреть серию" : "▶   Смотреть");
    }

    private List<Title.Season> activeSeasons() {
        if (selectedCut != null && !selectedCut.seasons.isEmpty()) return selectedCut.seasons;
        return title.seasons;
    }

    private List<Title.Episode> episodesForSelectedSeason(List<Title.Season> seasons) {
        for (Title.Season season : seasons) {
            if (season.number == selectedSeason) return season.episodes;
        }
        if (!seasons.isEmpty()) {
            selectedSeason = seasons.get(0).number;
            return seasons.get(0).episodes;
        }
        if (title.isSeries() && title.episodesTotal > 0) {
            Title.Season fallback = new Title.Season();
            fallback.number = Math.max(1, selectedSeason);
            int num = Math.min(title.episodesTotal, 24);
            for (int i = 1; i <= num; i++) {
                Title.Episode episode = new Title.Episode();
                episode.number = i;
                episode.season = fallback.number;
                episode.url = episodeUrl(title.iframeUrl, fallback.number, i);
                fallback.episodes.add(episode);
            }
            return fallback.episodes;
        }
        return new ArrayList<>();
    }

    private void renderVariants() {
        variantList.removeAllViews();
        if (!cuts.isEmpty()) {
            for (KodikApi.Cut cut : cuts) {
                String label = cut.title;
                if (!cut.quality.trim().isEmpty()) label += " · " + cut.quality;
                TextView chip = Ui.chip(this, label, selectedCut != null && selectedCut.id == cut.id && selectedCut.url.equals(cut.url));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = Ui.dp(this, 8);
                chip.setOnClickListener(v -> {
                    Ui.tap(v);
                    selectedCut = cut;
                    if (!cut.seasons.isEmpty()) selectedSeason = cut.seasons.get(0).number;
                    renderDetail();
                });
                variantList.addView(chip, lp);
            }
            return;
        }
        if (!siteVariants.isEmpty()) {
            for (Title.Variant variant : siteVariants) {
                String label = variant.title + (variant.quality.trim().isEmpty() ? "" : " · " + variant.quality);
                TextView chip = Ui.chip(this, label, false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = Ui.dp(this, 8);
                chip.setOnClickListener(v -> startPlaybackWithUrl(variant.url, null, variant.title));
                variantList.addView(chip, lp);
            }
            return;
        }
        if (!title.variants.isEmpty()) {
            for (Title.Variant variant : title.variants) {
                String label = variant.title + (variant.quality.trim().isEmpty() ? "" : " · " + variant.quality);
                TextView chip = Ui.chip(this, label, false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = Ui.dp(this, 8);
                chip.setOnClickListener(v -> startPlaybackWithUrl(variant.url, null, variant.title));
                variantList.addView(chip, lp);
            }
            return;
        }
        if (!title.voices.isEmpty()) {
            TextView hint = Ui.text(this, "Озвучки доступны в меню источника", 12, Ui.SECONDARY, false);
            hint.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8));
            variantList.addView(hint);
        } else {
            TextView hint = Ui.text(this, "Источник выберется при запуске", 12, Ui.SECONDARY, false);
            hint.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8));
            variantList.addView(hint);
        }
    }

    private void loadDetails() {
        final int generation = ++detailGeneration;
        io.execute(() -> {
            List<KodikApi.Cut> foundCuts = new ArrayList<>();
            List<Title.Variant> foundVariants = new ArrayList<>();
            Title expanded = title;
            try {
                if ("kodik".equals(title.backend)) {
                    foundCuts = KodikApi.fetchCuts(title);
                } else if (!UserStore.apiBase(this).trim().isEmpty()) {
                    expanded = SiteApiClient.detail(this, title);
                    foundVariants = SiteApiClient.playerVariants(this, expanded, 1, 1);
                }
            } catch (Exception ignored) { }
            Title finalExpanded = expanded;
            List<KodikApi.Cut> finalCuts = foundCuts;
            List<Title.Variant> finalVariants = foundVariants;
            main.post(() -> {
                if (isFinishing() || generation != detailGeneration) return;
                title = finalExpanded;
                cuts = finalCuts;
                siteVariants = finalVariants;
                if (selectedCut == null && !cuts.isEmpty()) selectedCut = cuts.get(0);
                if (selectedCut != null && !selectedCut.seasons.isEmpty()) selectedSeason = selectedCut.seasons.get(0).number;
                ((TextView) findViewById(R.id.detail_title)).setText(title.title);
                ((TextView) findViewById(R.id.detail_description)).setText(title.description.trim().isEmpty() ? "Описание пока не добавлено." : title.description);
                if (!title.backdrop.trim().isEmpty()) ArtworkLoader.load((ImageView) findViewById(R.id.detail_backdrop), title.backdrop);
                renderDetail();
            });
        });
    }

    private void toggleFavorite(ImageButton imageButton) {
        boolean added = UserStore.toggleFavorite(this, title);
        updateFavorite(imageButton);
        Ui.toast(this, added ? "Добавлено в коллекцию" : "Удалено из коллекции");
    }

    private void updateFavorite(ImageButton imageButton) {
        boolean favorite = UserStore.isFavorite(this, title);
        imageButton.setImageTintList(android.content.res.ColorStateList.valueOf(favorite ? Ui.BLUE : Ui.WHITE));
        if (bookmarkButton != null) bookmarkButton.setText(favorite ? "✓   В коллекции" : "♡   В коллекцию");
    }

    private void startPlayback(Title.Episode selectedEpisode) {
        String url = "";
        String episodeTitle = title.title;
        int season = selectedSeason;
        int episode = 1;
        if (selectedEpisode != null) {
            url = selectedEpisode.url;
            season = selectedEpisode.season > 0 ? selectedEpisode.season : selectedSeason;
            episode = selectedEpisode.number;
            episodeTitle = selectedEpisode.title == null || selectedEpisode.title.trim().isEmpty()
                    ? "Серия " + episode : selectedEpisode.title;
        } else if (selectedCut != null) {
            url = selectedCut.url;
            if (selectedCut.serial && !selectedCut.seasons.isEmpty()) {
                Title.Season chosen = selectedCut.seasons.get(0);
                for (Title.Season candidate : selectedCut.seasons) if (candidate.number == selectedSeason) chosen = candidate;
                season = chosen.number;
                if (!chosen.episodes.isEmpty()) {
                    Title.Episode first = chosen.episodes.get(0);
                    url = first.url;
                    episode = first.number;
                    episodeTitle = first.title == null || first.title.trim().isEmpty() ? "Серия " + episode : first.title;
                } else url = episodeUrl(url, season, 1);
            }
        } else {
            List<Title.Season> seasons = activeSeasons();
            List<Title.Episode> episodes = episodesForSelectedSeason(seasons);
            if (!episodes.isEmpty()) {
                Title.Episode first = episodes.get(0);
                url = first.url;
                season = first.season > 0 ? first.season : selectedSeason;
                episode = first.number;
                episodeTitle = "Серия " + episode;
            } else url = title.iframeUrl;
        }
        startPlaybackWithUrl(url, selectedEpisode, episodeTitle, season, episode);
    }

    private void startPlaybackWithUrl(String url, Title.Episode episode, String label) {
        startPlaybackWithUrl(url, episode, label, selectedSeason, episode == null ? 1 : episode.number);
    }

    private void startPlaybackWithUrl(String url, Title.Episode episode, String label, int season, int episodeNo) {
        if (url == null || url.trim().isEmpty()) {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("Источник не найден")
                    .setMessage("В данных каталога нет адреса для воспроизведения.")
                    .setPositiveButton("Понятно", null).show();
            return;
        }
        UserStore.saveProgress(this, title, season, episodeNo, url);
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_TITLE, title.toJson().toString());
        intent.putExtra(PlayerActivity.EXTRA_URL, url);
        intent.putExtra(PlayerActivity.EXTRA_SEASON, season);
        intent.putExtra(PlayerActivity.EXTRA_EPISODE, episodeNo);
        intent.putExtra(PlayerActivity.EXTRA_EPISODE_TITLE, label == null ? "" : label);
        intent.putExtra(PlayerActivity.EXTRA_CUT_ID, selectedCut == null ? -1 : selectedCut.id);
        startActivity(intent);
    }

    private String episodeUrl(String base, int season, int episode) {
        if (base == null || base.trim().isEmpty()) return "";
        String join = base.contains("?") ? "&" : "?";
        return base + join + "season=" + season + "&episode=" + episode;
    }
}
