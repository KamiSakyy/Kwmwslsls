package ru.kwmwslsls.tsuyu;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.inputmethod.InputMethodManager;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

public final class DetailActivity extends AppCompatActivity {
    public static final String EXTRA_TITLE = "title_json";
    public static final String EXTRA_TRANSITION = "poster_transition";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(3);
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
    private TextView likeButton;
    private EditText commentInput;
    private LinearLayout commentsList;
    private JSONArray comments = new JSONArray();
    private int selectedEpisode = 1;
    private int detailGeneration;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        title = Title.fromIntent(getIntent(), EXTRA_TITLE);
        selectedSeason = UserStore.progressSeason(this, title);
        selectedEpisode = UserStore.progressEpisode(this, title);
        setContentView(R.layout.activity_detail);
        Ui.edgeToEdge(this, findViewById(R.id.detail_root));
        String transition = getIntent().getStringExtra(EXTRA_TRANSITION);
        if (transition != null && !transition.isEmpty()) {
            findViewById(R.id.detail_backdrop).setTransitionName(transition);
            postponeEnterTransition();
            main.postDelayed(this::startPostponedEnterTransition, 700);
        }
        bindViews();
        buildBottomNavigation();
        renderDetail();
        loadDetails();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        super.onDestroy();
    }

    private boolean alive() { return !isFinishing() && !isDestroyed(); }

    private void runIo(Runnable task) {
        if (io.isShutdown() || isDestroyed()) return;
        try { io.execute(task); } catch (RejectedExecutionException ignored) { }
    }

    private void bindViews() {
        ImageButton back = findViewById(R.id.detail_back);
        back.setOnClickListener(v -> { Ui.tap(v); finishAfterTransition(); });
        ImageButton favorite = findViewById(R.id.detail_favorite);
        favorite.setOnClickListener(v -> toggleFavorite(favorite));
        bookmarkButton = findViewById(R.id.detail_bookmark);
        bookmarkButton.setOnClickListener(v -> toggleFavorite(favorite));
        playButton = findViewById(R.id.detail_play);
        playButton.setOnClickListener(v -> startPlayback(null));
        likeButton = findViewById(R.id.detail_like);
        likeButton.setOnClickListener(v -> toggleLike());
        findViewById(R.id.detail_room).setOnClickListener(v -> {
            Intent intent = new Intent(this, RoomActivity.class);
            Title.putExtra(intent, RoomActivity.EXTRA_TITLE, title);
            startActivity(intent);
        });
        commentInput = findViewById(R.id.detail_comment_input);
        commentsList = findViewById(R.id.detail_comments_list);
        findViewById(R.id.detail_comment_send).setOnClickListener(v -> postComment());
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
                "Загружаем источники: Collaps · Veoveo · Kodik · Alloha · Kinobox…");
        ImageView backdrop = findViewById(R.id.detail_backdrop);
        backdrop.setBackgroundResource(R.drawable.bg_poster_placeholder);
        ArtworkLoader.load(backdrop, title.backdrop.trim().isEmpty() ? title.poster : title.backdrop, this::startPostponedEnterTransition);
        updateFavorite(favorite);
        likeButton.setVisibility("siteA".equals(title.backend) ? View.VISIBLE : View.GONE);
        updateLike();
    }

    private void buildBottomNavigation() {
        LinearLayout nav = findViewById(R.id.detail_bottom_navigation);
        nav.removeAllViews();
        String[] labels = {getString(R.string.nav_home), getString(R.string.nav_catalog), getString(R.string.nav_clips),
                getString(R.string.nav_collection), getString(R.string.nav_downloads), getString(R.string.nav_profile)};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_search, R.drawable.ic_clip,
                R.drawable.ic_heart, R.drawable.ic_download, R.drawable.ic_profile};
        for (int i = 0; i < labels.length; i++) {
            final int tab = i;
            View item = android.view.LayoutInflater.from(this).inflate(R.layout.item_nav, nav, false);
            ImageView icon = item.findViewById(R.id.nav_icon);
            TextView label = item.findViewById(R.id.nav_label);
            icon.setImageResource(icons[i]);
            label.setText(labels[i]);
            boolean active = tab == MainActivity.TAB_HOME;
            int color = active ? Ui.BLUE : Ui.MUTED;
            icon.setImageTintList(android.content.res.ColorStateList.valueOf(color));
            label.setTextColor(active ? Ui.WHITE : Ui.MUTED);
            item.findViewById(R.id.nav_indicator).setVisibility(active ? View.VISIBLE : View.INVISIBLE);
            item.setContentDescription(labels[i]);
            Ui.interactive(item);
            item.setOnClickListener(v -> {
                Ui.tap(v);
                Intent intent = new Intent(this, MainActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                intent.putExtra(MainActivity.EXTRA_START_TAB, tab);
                startActivity(intent);
                finish();
            });
            nav.addView(item);
        }
    }

    private void renderDetail() {
        if (title == null) return;
        Ui.change(seasonChips);
        Ui.change(episodeList);
        seasonChips.removeAllViews();
        episodeList.removeAllViews();
        List<Title.Season> seasons = activeSeasons();
        if (!title.isSeries() && seasons.isEmpty()) {
            findViewById(R.id.detail_episodes_title).setVisibility(View.GONE);
            findViewById(R.id.seasons_scroll).setVisibility(View.GONE);
            findViewById(R.id.episode_rail).setVisibility(View.GONE);
            episodeList.setVisibility(View.GONE);
        } else {
            findViewById(R.id.detail_episodes_title).setVisibility(View.VISIBLE);
            findViewById(R.id.episode_rail).setVisibility(View.VISIBLE);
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
                        selectedEpisode = 1;
                        renderDetail();
                        reloadPlayerVariants();
                    });
                    seasonChips.addView(chip, lp);
                }
            } else {
                findViewById(R.id.seasons_scroll).setVisibility(View.GONE);
            }
            List<Title.Episode> episodes = episodesForSelectedSeason(seasons);
            int count = Math.min(episodes.size(), 150);
            for (int i = 0; i < count; i++) {
                Title.Episode episode = episodes.get(i);
                FrameLayout card = new FrameLayout(this);
                card.setBackground(Ui.strokeShape(Ui.SURFACE, 13, episode.number == selectedEpisode
                        && episode.season == selectedSeason ? Ui.BLUE : Ui.LINE, this));
                card.setClipToOutline(true);
                ImageView still = new ImageView(this);
                still.setScaleType(ImageView.ScaleType.CENTER_CROP);
                still.setBackgroundResource(R.drawable.bg_poster_placeholder);
                card.addView(still, new FrameLayout.LayoutParams(-1, -1));
                ArtworkLoader.load(still, episode.still.trim().isEmpty()
                        ? (title.backdrop.trim().isEmpty() ? title.poster : title.backdrop) : episode.still);
                View shade = new View(this);
                shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{0x00000000, 0x88000000}));
                card.addView(shade, new FrameLayout.LayoutParams(-1, -1));
                TextView number = Ui.text(this, String.valueOf(episode.number), 14, Ui.WHITE, true);
                FrameLayout.LayoutParams numberLp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
                numberLp.setMargins(0, 0, Ui.dp(this, 9), Ui.dp(this, 6));
                card.addView(number, numberLp);
                if (episode.number == selectedEpisode && episode.season == selectedSeason) {
                    View activeLine = new View(this);
                    activeLine.setBackground(Ui.shape(Ui.BLUE, 3, this));
                    FrameLayout.LayoutParams lineLp = new FrameLayout.LayoutParams(-1, Ui.dp(this, 3), Gravity.BOTTOM);
                    card.addView(activeLine, lineLp);
                }
                card.setOnClickListener(v -> {
                    Ui.tap(v);
                    selectedSeason = episode.season > 0 ? episode.season : selectedSeason;
                    selectedEpisode = episode.number;
                    reloadPlayerVariants();
                    startPlayback(episode);
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dimen(this, R.dimen.episode_card_width), Ui.dimen(this, R.dimen.episode_card_height));
                lp.rightMargin = Ui.dp(this, 9);
                episodeList.addView(card, lp);
            }
        }
        renderVariants();
        renderComments();
        if (playButton != null) playButton.setText(title.isSeries() ? "▶   Начать просмотр" : "▶   Смотреть");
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
        Ui.change(variantList);
        variantList.removeAllViews();
        if (!siteVariants.isEmpty()) {
            Set<String> shownSources = new LinkedHashSet<>();
            int shown = 0;
            // First show the best chip per distinct balancer, then remaining voice variants up to 14
            for (Title.Variant variant : siteVariants) {
                String src = DirectApis.sourceIdFromUrl(variant.url, variant.source);
                if (!shownSources.add(src)) continue;
                addVariantChip(variant, shown == 0);
                shown++;
            }
            for (Title.Variant variant : siteVariants) {
                if (shown >= 14) break;
                String src = DirectApis.sourceIdFromUrl(variant.url, variant.source);
                boolean isFirstOfSource = false;
                for (Title.Variant candidate : siteVariants) {
                    if (DirectApis.sourceIdFromUrl(candidate.url, candidate.source).equals(src)) {
                        isFirstOfSource = candidate == variant;
                        break;
                    }
                }
                if (isFirstOfSource) continue;
                addVariantChip(variant, false);
                shown++;
            }
            return;
        }
        if (!cuts.isEmpty()) {
            for (KodikApi.Cut cut : cuts) {
                String label = "Kodik · " + cut.title;
                if (!cut.quality.trim().isEmpty()) label += " · " + cut.quality;
                TextView chip = Ui.chip(this, label, selectedCut != null && selectedCut.id == cut.id && selectedCut.url.equals(cut.url));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = Ui.dp(this, 8);
                chip.setOnClickListener(v -> {
                    Ui.tap(v);
                    selectedCut = cut;
                    if (!cut.seasons.isEmpty()) selectedSeason = cut.seasons.get(0).number;
                    String url = DirectApis.kodikEpisodeUrl(cut, title.isSeries(), selectedSeason, selectedEpisode);
                    startPlaybackWithUrl(url, "Kodik · " + cut.title, selectedSeason, selectedEpisode, true);
                });
                variantList.addView(chip, lp);
            }
            return;
        }
        if (!title.variants.isEmpty()) {
            for (Title.Variant variant : title.variants) addVariantChip(variant, false);
            return;
        }
        TextView hint = Ui.text(this, "Источник подберётся при запуске", 12, Ui.SECONDARY, false);
        hint.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8));
        variantList.addView(hint);
    }

    private void addVariantChip(Title.Variant variant, boolean active) {
        String label = variant.title + (variant.quality.trim().isEmpty() ? "" : " · " + variant.quality);
        TextView chip = Ui.chip(this, label, active);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.dp(this, 8);
        chip.setOnClickListener(v -> {
            Ui.tap(v);
            String url = DirectApis.buildEmbedUrl(variant.url, variant.source, title.isSeries(), selectedSeason, selectedEpisode);
            startPlaybackWithUrl(url, variant.title, selectedSeason, selectedEpisode, true);
        });
        variantList.addView(chip, lp);
    }

    private void reloadPlayerVariants() {
        final int season = selectedSeason;
        final int episode = selectedEpisode;
        final String pref = UserStore.preferredBalancer(this);
        runIo(() -> {
            DirectApis.PlayerBundle direct = DirectApis.resolveAllPlayers(title, season, episode, pref);
            List<Title.Variant> result = new ArrayList<>(direct.variants);
            if (!UserStore.apiBase(this).trim().isEmpty()) {
                try {
                    for (Title.Variant v : SiteApiClient.playerVariants(this, title, season, episode)) {
                        if (!containsUrl(result, v.url)) result.add(v);
                    }
                } catch (Exception ignored) { }
            }
            List<Title.Variant> variants = result;
            List<KodikApi.Cut> foundCuts = direct.kodikCuts;
            main.post(() -> {
                if (!alive() || selectedSeason != season || selectedEpisode != episode) return;
                if (!variants.isEmpty()) siteVariants = variants;
                if (!foundCuts.isEmpty()) cuts = foundCuts;
                updateSourceHint();
                renderVariants();
            });
        });
    }

    private static boolean containsUrl(List<Title.Variant> list, String url) {
        if (url == null) return false;
        for (Title.Variant v : list) if (url.equals(v.url)) return true;
        return false;
    }

    private void updateSourceHint() {
        TextView hint = findViewById(R.id.detail_source_hint);
        if (hint == null) return;
        Set<String> names = new LinkedHashSet<>();
        for (Title.Variant v : siteVariants) {
            names.add(DirectApis.balancerLabel(DirectApis.sourceIdFromUrl(v.url, v.source)));
        }
        if (names.isEmpty() && !cuts.isEmpty()) names.add("Kodik");
        if (names.isEmpty()) {
            hint.setText("Встроенный плеер · нажмите «Смотреть», чтобы подобрать источник.");
        } else {
            StringBuilder sb = new StringBuilder("Источники (");
            sb.append(names.size()).append("): ");
            boolean first = true;
            for (String n : names) {
                if (!first) sb.append(" · ");
                first = false;
                sb.append(n);
            }
            hint.setText(sb.toString());
        }
    }

    private void renderComments() {
        if (commentsList == null) return;
        Ui.change(commentsList);
        commentsList.removeAllViews();
        if (comments.length() == 0) {
            TextView empty = Ui.text(this, UserStore.apiBase(this).isEmpty()
                    ? "Подключите API сайта, чтобы читать и отправлять комментарии."
                    : "Пока нет комментариев. Начните обсуждение.", 12, Ui.SECONDARY, false);
            empty.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 14));
            commentsList.addView(empty);
            return;
        }
        int count = Math.min(comments.length(), 12);
        for (int i = 0; i < count; i++) {
            JSONObject comment = comments.optJSONObject(i);
            if (comment == null) continue;
            LinearLayout card = Ui.column(this);
            card.setPadding(Ui.dp(this, 11), Ui.dp(this, 10), Ui.dp(this, 11), Ui.dp(this, 10));
            card.setBackground(Ui.strokeShape(Ui.SURFACE, 11, Ui.LINE, this));
            LinearLayout authorRow = Ui.row(this);
            String authorName = comment.optString("authorName", "Зритель");
            TextView author = Ui.text(this, authorName, 12, Ui.BLUE, true);
            authorRow.addView(author, new LinearLayout.LayoutParams(0, -2, 1));
            String when = comment.optString("createdAt", "");
            if (when.length() > 16) when = when.substring(0, 10);
            TextView date = Ui.text(this, when, 10, Ui.MUTED, false);
            authorRow.addView(date);
            card.addView(authorRow);
            String body = comment.optString("body", "");
            if (comment.optBoolean("isSpoiler", false)) body = "Спойлер · " + body;
            TextView text = Ui.text(this, body, 12, Ui.WHITE, false);
            text.setLineSpacing(Ui.dp(this, 2), 1f);
            text.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 6));
            card.addView(text);
            JSONObject reactions = comment.optJSONObject("reactions");
            LinearLayout reactionRow = Ui.row(this);
            for (String emoji : new String[]{"🔥", "❤️", "😂"}) {
                int reactionCount = reactions == null ? 0 : reactions.optInt(emoji, 0);
                TextView reaction = Ui.chip(this, emoji + (reactionCount > 0 ? " " + reactionCount : ""), false);
                LinearLayout.LayoutParams reactionLp = new LinearLayout.LayoutParams(-2, -2);
                reactionLp.rightMargin = Ui.dp(this, 6);
                reaction.setOnClickListener(v -> reactToComment(comment.optInt("id", 0), emoji));
                reactionRow.addView(reaction, reactionLp);
            }
            LinearLayout.LayoutParams reactionTop = new LinearLayout.LayoutParams(-1, -2);
            reactionTop.topMargin = Ui.dp(this, 3);
            card.addView(reactionRow, reactionTop);
            LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(-1, -2);
            itemLp.bottomMargin = Ui.dp(this, 8);
            commentsList.addView(card, itemLp);
        }
    }

    private void postComment() {
        String text = commentInput.getText().toString().trim();
        if (text.length() < 2) { Ui.toast(this, "Комментарий должен содержать не менее 2 символов"); return; }
        if (UserStore.apiBase(this).isEmpty() || !title.backend.startsWith("site")) {
            Ui.toast(this, "Подключите совместимый API сайта в профиле");
            return;
        }
        commentInput.setEnabled(false);
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(commentInput.getWindowToken(), 0);
        runIo(() -> {
            JSONArray result = new JSONArray();
            String error = "";
            try {
                SiteApiClient.postComment(this, title, text, UserStore.apiDisplayName(this), selectedSeason, selectedEpisode, false);
                result = SiteApiClient.comments(this, title);
            } catch (Exception e) { if (e.getMessage() != null) error = e.getMessage(); }
            JSONArray loaded = result;
            String message = error;
            main.post(() -> {
                if (!alive()) return;
                commentInput.setEnabled(true);
                if (!message.isEmpty()) { Ui.toast(this, message); return; }
                commentInput.setText("");
                comments = loaded;
                renderComments();
                Ui.toast(this, "Комментарий отправлен");
            });
        });
    }

    private void reactToComment(int commentId, String emoji) {
        if (commentId <= 0) return;
        runIo(() -> {
            JSONArray updated = new JSONArray();
            try {
                SiteApiClient.reactComment(this, title, commentId, emoji);
                updated = SiteApiClient.comments(this, title);
            } catch (Exception ignored) { }
            JSONArray result = updated;
            main.post(() -> { if (!alive()) return; comments = result; renderComments(); });
        });
    }

    private void toggleLike() {
        if (!"siteA".equals(title.backend) || UserStore.apiBase(this).isEmpty()) {
            Ui.toast(this, "Лайки доступны на API сайта A");
            return;
        }
        likeButton.setEnabled(false);
        runIo(() -> {
            JSONObject response = null;
            try { response = SiteApiClient.toggleLike(this, title); } catch (Exception ignored) { }
            JSONObject result = response;
            main.post(() -> {
                if (!alive()) return;
                likeButton.setEnabled(true);
                if (result == null) { Ui.toast(this, "Не удалось обновить лайк"); return; }
                title.liked = result.optBoolean("liked", !title.liked);
                title.likesCount = result.optInt("likesCount", title.likesCount);
                Ui.pop(likeButton);
                updateLike();
            });
        });
    }

    private void updateLike() {
        if (likeButton == null) return;
        String count = title.likesCount > 0 ? " · " + title.likesCount : "";
        likeButton.setText((title.liked ? "♥" : "♡") + "   Нравится" + count);
        likeButton.setTextColor(title.liked ? Ui.BLUE : Ui.WHITE);
    }

    private void loadDetails() {
        final int generation = ++detailGeneration;
        final String pref = UserStore.preferredBalancer(this);
        final Title snapshot = title;
        runIo(() -> {
            int season = selectedSeason;
            int episode = selectedEpisode;
            DirectApis.DetailBundle direct = DirectApis.enrichDetails(snapshot, season, episode, pref);
            Title expanded = direct.title != null ? direct.title : snapshot;
            List<KodikApi.Cut> foundCuts = new ArrayList<>(direct.kodikCuts);
            List<Title.Variant> foundVariants = new ArrayList<>(direct.variants);
            JSONArray foundComments = new JSONArray();
            if (!UserStore.apiBase(this).trim().isEmpty()) {
                try {
                    Title fromSite = "kodik".equals(expanded.backend)
                            ? SiteApiClient.resolveTitle(this, expanded)
                            : SiteApiClient.detail(this, expanded);
                    if (fromSite != null) {
                        if (expanded.description.isEmpty() && !fromSite.description.isEmpty()) expanded.description = fromSite.description;
                        if (expanded.seasons.isEmpty() && !fromSite.seasons.isEmpty()) expanded.seasons.addAll(fromSite.seasons);
                        expanded.liked = fromSite.liked;
                        expanded.likesCount = Math.max(expanded.likesCount, fromSite.likesCount);
                        if (fromSite.backend.startsWith("site")) expanded.backend = fromSite.backend;
                    }
                    for (Title.Variant v : SiteApiClient.playerVariants(this, expanded, season, episode)) {
                        if (!containsUrl(foundVariants, v.url)) foundVariants.add(v);
                    }
                    foundComments = SiteApiClient.comments(this, expanded);
                } catch (Exception ignored) { }
            }
            Title finalExpanded = expanded;
            List<KodikApi.Cut> finalCuts = foundCuts;
            List<Title.Variant> finalVariants = foundVariants;
            JSONArray finalComments = foundComments;
            main.post(() -> {
                if (!alive() || generation != detailGeneration) return;
                title = finalExpanded;
                cuts = finalCuts;
                siteVariants = finalVariants;
                comments = finalComments;
                if (selectedCut == null && !cuts.isEmpty()) selectedCut = cuts.get(0);
                List<Title.Season> seasons = activeSeasons();
                if (!seasons.isEmpty()) {
                    boolean seasonFound = false;
                    for (Title.Season candidate : seasons) {
                        if (candidate.number == selectedSeason) { seasonFound = true; break; }
                    }
                    if (!seasonFound) selectedSeason = seasons.get(0).number;
                    List<Title.Episode> available = episodesForSelectedSeason(seasons);
                    boolean episodeFound = false;
                    for (Title.Episode candidate : available) {
                        if (candidate.number == selectedEpisode) { episodeFound = true; break; }
                    }
                    if (!episodeFound && !available.isEmpty()) selectedEpisode = available.get(0).number;
                }
                ((TextView) findViewById(R.id.detail_title)).setText(title.title);
                ((TextView) findViewById(R.id.detail_description)).setText(title.description.trim().isEmpty() ? "Описание пока не добавлено." : title.description);
                String meta = title.year > 0 ? String.valueOf(title.year) : "";
                if (!title.countries.isEmpty()) meta += (meta.isEmpty() ? "" : "  ·  ") + title.countries.get(0);
                if (!title.genres.isEmpty()) meta += (meta.isEmpty() ? "" : "  ·  ") + title.genres.get(0);
                if (title.rating > 0) meta += (meta.isEmpty() ? "" : "  ·  ") + String.format(java.util.Locale.US, "★ %.1f", title.rating);
                if (title.episodesTotal > 0) meta += (meta.isEmpty() ? "" : "  ·  ") + title.episodesTotal + " сер.";
                if (!meta.trim().isEmpty()) ((TextView) findViewById(R.id.detail_meta)).setText(meta);
                if (!title.backdrop.trim().isEmpty()) ArtworkLoader.load((ImageView) findViewById(R.id.detail_backdrop), title.backdrop);
                ImageButton favorite = findViewById(R.id.detail_favorite);
                updateFavorite(favorite);
                likeButton.setVisibility("siteA".equals(title.backend) ? View.VISIBLE : View.GONE);
                updateLike();
                updateSourceHint();
                renderDetail();
            });
        });
    }

    private void toggleFavorite(ImageButton imageButton) {
        boolean added = UserStore.toggleFavorite(this, title);
        title.favorited = added;
        Ui.pop(imageButton);
        updateFavorite(imageButton);
        Ui.toast(this, added ? "Добавлено в коллекцию" : "Удалено из коллекции");
        if (UserStore.apiBase(this).isEmpty() || !title.backend.startsWith("site")) return;
        runIo(() -> {
            Boolean state = null;
            try { state = SiteApiClient.toggleFavorite(this, title, !added); } catch (Exception ignored) { }
            Boolean serverState = state;
            main.post(() -> {
                if (!alive() || serverState == null) return;
                title.favorited = serverState;
                if (serverState) UserStore.addFavorite(this, title);
                else UserStore.removeFavorite(this, title);
                updateFavorite(imageButton);
            });
        });
    }

    private void updateFavorite(ImageButton imageButton) {
        boolean favorite = UserStore.isFavorite(this, title);
        imageButton.setImageTintList(android.content.res.ColorStateList.valueOf(favorite ? Ui.BLUE : Ui.WHITE));
        if (bookmarkButton != null) bookmarkButton.setText(favorite ? "✓   В коллекции" : "♡   В коллекцию");
    }

    private void startPlayback(Title.Episode pickedEpisode) {
        String episodeTitle = title.title;
        int season = selectedSeason;
        int episode = this.selectedEpisode;
        if (pickedEpisode != null) {
            season = pickedEpisode.season > 0 ? pickedEpisode.season : selectedSeason;
            episode = pickedEpisode.number;
            episodeTitle = pickedEpisode.title == null || pickedEpisode.title.trim().isEmpty()
                    ? "Серия " + episode : pickedEpisode.title;
        } else if (title.isSeries()) {
            List<Title.Episode> episodes = episodesForSelectedSeason(activeSeasons());
            for (Title.Episode candidate : episodes) {
                if (candidate.number == this.selectedEpisode) {
                    season = candidate.season > 0 ? candidate.season : selectedSeason;
                    episode = candidate.number;
                    episodeTitle = candidate.title == null || candidate.title.trim().isEmpty()
                            ? "Серия " + episode : candidate.title;
                    break;
                }
            }
        }
        String url = "";
        if (!siteVariants.isEmpty()) {
            Title.Variant best = siteVariants.get(0);
            url = DirectApis.buildEmbedUrl(best.url, best.source, title.isSeries(), season, episode);
        } else if (pickedEpisode != null && Title.hasValue(pickedEpisode.url)) {
            url = pickedEpisode.url;
        } else if (selectedCut != null) {
            url = DirectApis.kodikEpisodeUrl(selectedCut, title.isSeries(), season, episode);
        } else if (Title.hasValue(title.iframeUrl)) {
            url = DirectApis.buildEmbedUrl(title.iframeUrl, DirectApis.sourceIdFromUrl(title.iframeUrl, "collaps"),
                    title.isSeries(), season, episode);
        }
        if (url == null || url.trim().isEmpty()) {
            resolvePlayback(season, episode, episodeTitle);
            return;
        }
        startPlaybackWithUrl(url, episodeTitle, season, episode, false);
    }

    private void resolvePlayback(int season, int episode, String label) {
        playButton.setEnabled(false);
        final String pref = UserStore.preferredBalancer(this);
        runIo(() -> {
            DirectApis.PlayerBundle direct = DirectApis.resolveAllPlayers(title, season, episode, pref);
            List<Title.Variant> sources = new ArrayList<>(direct.variants);
            if (!UserStore.apiBase(this).trim().isEmpty()) {
                try {
                    for (Title.Variant v : SiteApiClient.playerVariants(this, title, season, episode)) {
                        if (!containsUrl(sources, v.url)) sources.add(v);
                    }
                } catch (Exception ignored) { }
            }
            List<Title.Variant> result = sources;
            main.post(() -> {
                if (!alive()) return;
                playButton.setEnabled(true);
                if (result.isEmpty()) {
                    new MaterialAlertDialogBuilder(this).setTitle("Источник не найден")
                            .setMessage("Ни один из балансеров (Collaps, Veoveo, Kodik, Alloha) не вернул ссылку для этого тайтла.")
                            .setPositiveButton("Понятно", null).show();
                    return;
                }
                siteVariants = result;
                updateSourceHint();
                renderVariants();
                Title.Variant source = result.get(0);
                startPlaybackWithUrl(source.url, label + " · " + source.title, season, episode, false);
            });
        });
    }

    private void startPlaybackWithUrl(String url, String label, int season, int episodeNo, boolean explicitSource) {
        if (url == null || url.trim().isEmpty()) {
            resolvePlayback(season, episodeNo, label == null ? title.title : label);
            return;
        }
        UserStore.saveProgress(this, title, season, episodeNo, url);
        Intent intent = new Intent(this, PlayerActivity.class);
        Title.putExtra(intent, PlayerActivity.EXTRA_TITLE, title);
        intent.putExtra(PlayerActivity.EXTRA_URL, url);
        intent.putExtra(PlayerActivity.EXTRA_SEASON, season);
        intent.putExtra(PlayerActivity.EXTRA_EPISODE, episodeNo);
        intent.putExtra(PlayerActivity.EXTRA_EPISODE_TITLE, label == null ? "" : label);
        intent.putExtra(PlayerActivity.EXTRA_CUT_ID, selectedCut == null ? -1 : selectedCut.id);
        intent.putExtra(PlayerActivity.EXTRA_EXPLICIT_SOURCE, explicitSource);
        startActivity(intent);
    }

    private String episodeUrl(String base, int season, int episode) {
        return DirectApis.buildEmbedUrl(base, DirectApis.sourceIdFromUrl(base, "collaps"), title.isSeries(), season, episode);
    }
}
