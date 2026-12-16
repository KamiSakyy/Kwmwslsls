package ru.kwmwslsls.tsuyu;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    public static final String EXTRA_START_TAB = "start_tab";
    public static final int TAB_HOME = 0;
    public static final int TAB_CATALOG = 1;
    public static final int TAB_CLIPS = 2;
    public static final int TAB_COLLECTION = 3;
    public static final int TAB_DOWNLOADS = 4;
    public static final int TAB_PROFILE = 5;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final List<Title> local = new ArrayList<>();
    private List<Title> catalog = new ArrayList<>();
    private LinearLayout bottomNav;
    private FrameLayout screenContainer;
    private View topBar;
    private ImageButton searchButton;
    private ImageButton settingsButton;
    private int selectedTab = TAB_HOME;
    private String categoryFilter = "all";
    private String catalogSort = "rating";
    private String genreFilter = "";
    private String homeFeedFilter = "all";
    private int selectedClipIndex;
    private long catalogueGeneration;
    private long searchGeneration;
    private EditText searchInput;
    private Runnable pendingSearch;
    private boolean catalogLoading;
    private RecyclerView catalogGrid;
    private CatalogAdapter catalogAdapter;
    private TextView catalogStatus;
    private TextView catalogEmpty;
    private String catalogSearchQuery = "";
    private int catalogCardWidth;
    private int catalogColumns = 2;
    private boolean downloadListenerRegistered;
    private final DownloadManager.Listener downloadListener = new DownloadManager.Listener() {
        @Override public void onDownloadChanged(DownloadManager manager, Download download, Exception error) {
            refreshDownloadsIfVisible();
        }
        @Override public void onDownloadRemoved(DownloadManager manager, Download download) {
            refreshDownloadsIfVisible();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), true);
        setContentView(R.layout.activity_main);
        screenContainer = findViewById(R.id.screen_container);
        topBar = findViewById(R.id.top_bar);
        bottomNav = findViewById(R.id.bottom_navigation);
        selectedTab = Math.max(TAB_HOME, Math.min(TAB_PROFILE, getIntent().getIntExtra(EXTRA_START_TAB, TAB_HOME)));
        searchButton = findViewById(R.id.action_search);
        settingsButton = findViewById(R.id.action_settings);
        local.addAll(LocalCatalog.load(this));
        catalog.addAll(local);
        buildNavigation();
        updateAppChrome();
        searchButton.setOnClickListener(v -> {
            Ui.tap(v);
            setTab(TAB_CATALOG);
            if (searchInput != null) {
                searchInput.requestFocus();
                searchInput.postDelayed(() -> ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                        .showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT), 120);
            }
        });
        settingsButton.setOnClickListener(v -> { Ui.tap(v); showApiSettings(); });
        renderCurrentTab();
        refreshCatalogue("all", false);
        refreshRemoteLibrary();
        refreshApiProfile(false);
    }

    @Override
    protected void onStart() {
        super.onStart();
        DownloadCenter.manager(this).addListener(downloadListener);
        downloadListenerRegistered = true;
    }

    @Override
    protected void onStop() {
        if (downloadListenerRegistered) {
            DownloadCenter.manager(this).removeListener(downloadListener);
            downloadListenerRegistered = false;
        }
        main.removeCallbacks(downloadUiRefresh);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateAppChrome();
    }

    private final Runnable downloadUiRefresh = () -> {
        if (!isFinishing() && selectedTab == TAB_DOWNLOADS) renderDownloads();
    };

    private void refreshDownloadsIfVisible() {
        main.removeCallbacks(downloadUiRefresh);
        main.postDelayed(downloadUiRefresh, 220);
    }

    private void updateAppChrome() {
        boolean immersive = selectedTab == TAB_CLIPS;
        if (topBar != null) topBar.setVisibility(immersive ? View.GONE : View.VISIBLE);
        if (bottomNav != null) bottomNav.setVisibility(immersive ? View.GONE : View.VISIBLE);
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(
                getWindow(), getWindow().getDecorView());
        if (immersive) {
            controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            controller.hide(WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.navigationBars());
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.navigationBars());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.hasExtra(EXTRA_START_TAB)) {
            int tab = Math.max(TAB_HOME, Math.min(TAB_PROFILE, intent.getIntExtra(EXTRA_START_TAB, TAB_HOME)));
            setTab(tab);
        }
    }

    private void refreshRemoteLibrary() {
        if (UserStore.apiBase(this).isEmpty()) return;
        io.execute(() -> {
            List<Title> favorites = new ArrayList<>();
            List<SiteApiClient.HistoryEntry> history = new ArrayList<>();
            try { favorites = SiteApiClient.favorites(this); } catch (Exception ignored) { }
            try { history = SiteApiClient.history(this); } catch (Exception ignored) { }
            List<Title> remoteFavorites = favorites;
            List<SiteApiClient.HistoryEntry> remoteHistory = history;
            main.post(() -> {
                if (isFinishing()) return;
                UserStore.mergeFavorites(this, remoteFavorites);
                for (SiteApiClient.HistoryEntry entry : remoteHistory) {
                    UserStore.mergeHistoryEntry(this, entry.title, entry.season, entry.episode,
                            entry.progressSec, entry.durationSec, entry.progressPercent,
                            entry.watched, "");
                }
                if (selectedTab == TAB_HOME || selectedTab == TAB_COLLECTION || selectedTab == TAB_PROFILE) renderCurrentTab();
            });
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
        if (pendingSearch != null) main.removeCallbacks(pendingSearch);
        main.removeCallbacks(downloadUiRefresh);
    }

    private void buildNavigation() {
        bottomNav.removeAllViews();
        boolean rail = getResources().getConfiguration().screenWidthDp >= 600;
        bottomNav.setOrientation(rail ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        String[] labels = {"Главная", "Поиск", "Клипы", "Коллекция", "Загрузки", "Профиль"};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_search, R.drawable.ic_clip,
                R.drawable.ic_heart, R.drawable.ic_download, R.drawable.ic_profile};
        for (int i = 0; i < labels.length; i++) {
            final int tab = i;
            View item = LayoutInflater.from(this).inflate(R.layout.item_nav, bottomNav, false);
            ImageView icon = item.findViewById(R.id.nav_icon);
            TextView label = item.findViewById(R.id.nav_label);
            icon.setImageResource(icons[i]);
            label.setText(labels[i]);
            if (rail) {
                item.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
                item.setPadding(Ui.dp(this, 5), Ui.dp(this, 8), Ui.dp(this, 5), Ui.dp(this, 8));
            }
            item.setOnClickListener(v -> { Ui.tap(v); setTab(tab); });
            bottomNav.addView(item);
        }
        updateNavigationColors();
    }

    private void updateNavigationColors() {
        for (int i = 0; i < bottomNav.getChildCount(); i++) {
            View item = bottomNav.getChildAt(i);
            boolean active = i == selectedTab;
            ImageView icon = item.findViewById(R.id.nav_icon);
            TextView label = item.findViewById(R.id.nav_label);
            int color = active ? Ui.BLUE : Ui.MUTED;
            icon.setImageTintList(ColorStateList.valueOf(color));
            label.setTextColor(active ? Ui.WHITE : Ui.MUTED);
            item.setSelected(active);
            item.setBackground(Ui.rippleBackground(
                    Ui.shape(active ? 0x22147FFB : Color.TRANSPARENT, 12, this), 12, this));
            item.animate().cancel();
            item.animate().alpha(active ? 1f : 0.74f)
                    .scaleX(active ? 1.025f : 1f).scaleY(active ? 1.025f : 1f)
                    .setDuration(180).start();
        }
    }

    private void setTab(int tab) {
        if (tab < TAB_HOME || tab > TAB_PROFILE || tab == selectedTab) return;
        selectedTab = tab;
        updateNavigationColors();
        updateAppChrome();
        if (screenContainer.getChildCount() > 0) {
            AutoTransition transition = new AutoTransition();
            transition.setDuration(210);
            TransitionManager.beginDelayedTransition(screenContainer, transition);
        }
        renderCurrentTab();
    }

    private void renderCurrentTab() {
        searchInput = null;
        if (selectedTab != TAB_CATALOG) {
            catalogGrid = null;
            catalogAdapter = null;
            catalogStatus = null;
            catalogEmpty = null;
        }
        if (selectedTab == TAB_HOME) renderHome();
        else if (selectedTab == TAB_CATALOG) renderCatalog();
        else if (selectedTab == TAB_CLIPS) renderClips();
        else if (selectedTab == TAB_COLLECTION) renderCollection();
        else if (selectedTab == TAB_DOWNLOADS) renderDownloads();
        else renderProfile();
    }

    private void refreshCatalogue(String category, boolean showMessage) {
        long generation = ++catalogueGeneration;
        catalogLoading = true;
        io.execute(() -> {
            List<Title> remote = new ArrayList<>();
            try {
                String base = UserStore.apiBase(this);
                if (!base.trim().isEmpty()) remote = SiteApiClient.catalog(this, category, null, catalogSort, genreFilter);
                if (remote.isEmpty()) {
                    if ("all".equals(category)) remote = KodikApi.latestDramas();
                    else remote = KodikApi.category(category);
                }
            } catch (Exception ignored) {
            }
            boolean receivedRemote = !remote.isEmpty();
            List<Title> merged = merge(remote, local);
            main.post(() -> {
                if (isFinishing() || generation != catalogueGeneration) return;
                catalogLoading = false;
                if (!merged.isEmpty()) catalog = merged;
                if (selectedTab == TAB_HOME) renderHome();
                else if (selectedTab == TAB_CATALOG && catalogGrid != null) populateCatalog(catalogSearchQuery);
                if (showMessage) Ui.toast(this, receivedRemote ? "Каталог обновлён" : "Оставили локальный каталог");
            });
        });
    }

    private void searchRemote(String query, String category) {
        long generation = ++searchGeneration;
        catalogSearchQuery = query;
        catalogLoading = true;
        if (selectedTab == TAB_CATALOG) populateCatalog(query);
        io.execute(() -> {
            List<Title> result = new ArrayList<>();
            try {
                if (!UserStore.apiBase(this).trim().isEmpty()) result = SiteApiClient.catalog(this, category, query, catalogSort, genreFilter);
                if (result.isEmpty()) result = KodikApi.search(query);
            } catch (Exception ignored) {
            }
            List<Title> localMatches = new ArrayList<>();
            String q = query.toLowerCase(Locale.ROOT);
            for (Title item : local) {
                if (item.title.toLowerCase(Locale.ROOT).contains(q)
                        || item.originalTitle.toLowerCase(Locale.ROOT).contains(q)) localMatches.add(item);
            }
            List<Title> merged = merge(result, localMatches);
            main.post(() -> {
                if (isFinishing() || generation != searchGeneration || selectedTab != TAB_CATALOG) return;
                catalogLoading = false;
                catalog = merge(merged, local);
                if (catalogGrid != null) populateCatalog(query);
            });
        });
    }

    private List<Title> merge(List<Title> first, List<Title> second) {
        LinkedHashMap<String, Title> map = new LinkedHashMap<>();
        if (first != null) for (Title item : first) if (item != null) map.put(normalizedKey(item), item);
        if (second != null) for (Title item : second) if (item != null) map.putIfAbsent(normalizedKey(item), item);
        return new ArrayList<>(map.values());
    }

    private String normalizedKey(Title title) {
        if (title.kpId != null && !title.kpId.trim().isEmpty()) return "kp:" + title.kpId;
        return title.title.trim().toLowerCase(Locale.ROOT) + "|" + title.year;
    }

    private void renderHome() {
        LinearLayout body = Ui.column(this);
        int pageMargin = getResources().getDimensionPixelSize(R.dimen.page_horizontal_margin);
        body.setPadding(pageMargin, Ui.dp(this, 4), pageMargin, Ui.dp(this, 24));
        ScrollView scroll = createResponsiveScroll(body);

        LinearLayout heading = Ui.row(this);
        LinearLayout headingText = Ui.column(this);
        TextView eyebrow = Ui.text(this, "TSUYU  ·  ВИДЕО ДЛЯ ВАС", 10, Ui.MUTED, true);
        eyebrow.setLetterSpacing(0.08f);
        headingText.addView(eyebrow);
        TextView forYouTitle = Ui.text(this, "Для вас", 25, Ui.WHITE, true);
        LinearLayout.LayoutParams hTitleLp = new LinearLayout.LayoutParams(-1, -2);
        hTitleLp.topMargin = Ui.dp(this, 5);
        headingText.addView(forYouTitle, hTitleLp);
        heading.addView(headingText, new LinearLayout.LayoutParams(0, -2, 1));
        TextView refresh = Ui.text(this, "↻", 25, Ui.BLUE, true);
        refresh.setGravity(Gravity.CENTER);
        refresh.setBackground(Ui.rippleBackground(Ui.strokeShape(Ui.SURFACE, 12, Ui.LINE, this), 12, this));
        LinearLayout.LayoutParams refreshLp = new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42));
        refresh.setOnClickListener(v -> { Ui.tap(v); refreshCatalogue("all", true); });
        heading.addView(refresh, refreshLp);
        body.addView(heading);

        HorizontalScrollView filterScroll = new HorizontalScrollView(this);
        filterScroll.setHorizontalScrollBarEnabled(false);
        filterScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout filters = Ui.row(this);
        String[][] homeFilters = {{"all", "Для вас"}, {"ongoing", "Онгоинги"}, {"film", "Фильмы"}, {"top", "Топ-100"}};
        for (String[] filter : homeFilters) {
            TextView chip = Ui.chip(this, filter[1], homeFeedFilter.equals(filter[0]));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(this, 8);
            chip.setOnClickListener(v -> {
                homeFeedFilter = filter[0];
                renderHome();
            });
            filters.addView(chip, lp);
        }
        filterScroll.addView(filters, new HorizontalScrollView.LayoutParams(-2, -2));
        LinearLayout.LayoutParams filtersLp = new LinearLayout.LayoutParams(-1, -2);
        filtersLp.topMargin = Ui.dp(this, 14);
        body.addView(filterScroll, filtersLp);

        List<Title> visible = sortForHome(catalog);
        if ("ongoing".equals(homeFeedFilter)) {
            List<Title> ongoing = new ArrayList<>();
            for (Title item : visible) if (item.isSeries() && item.episodesTotal > 0) ongoing.add(item);
            visible = ongoing;
        } else if ("film".equals(homeFeedFilter)) {
            visible = filterTitles(visible, "film");
        }

        List<Title> history = UserStore.history(this);
        if ("all".equals(homeFeedFilter) && !history.isEmpty()) addSection(body, "Продолжить просмотр", "История", history, true);
        if (visible.isEmpty()) {
            TextView loading = Ui.text(this, catalogLoading ? "Синхронизируем каталог…" : "Пока нет тайтлов. Проверьте API в профиле.", 14, Ui.SECONDARY, false);
            loading.setGravity(Gravity.CENTER);
            loading.setPadding(Ui.dp(this, 12), Ui.dp(this, 36), Ui.dp(this, 12), Ui.dp(this, 36));
            body.addView(loading);
        } else {
            if ("top".equals(homeFeedFilter)) visible.sort((a, b) -> Double.compare(b.rating, a.rating));
            int count = Math.min(16, visible.size());
            int gapDp = 12;
            int sidePaddingDp = Math.round(pageMargin / getResources().getDisplayMetrics().density);
            int availableWidthDp = Math.max(280, responsiveContentWidthDp() - sidePaddingDp * 2);
            int columns = Math.max(1, Math.min(3, availableWidthDp / 320));
            int cardWidthDp = Math.max(220, (availableWidthDp - gapDp * (columns - 1)) / columns);
            GridLayout feedGrid = new GridLayout(this);
            feedGrid.setColumnCount(columns);
            LinearLayout.LayoutParams feedLp = new LinearLayout.LayoutParams(-1, -2);
            feedLp.topMargin = Ui.dp(this, 12);
            body.addView(feedGrid, feedLp);
            for (int i = 0; i < count; i++) {
                View card = createFeedCard(visible.get(i), cardWidthDp);
                GridLayout.LayoutParams cardLp = new GridLayout.LayoutParams();
                cardLp.width = 0;
                cardLp.height = -2;
                cardLp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
                int column = i % columns;
                cardLp.setMargins(0, 0, Ui.dp(this, column == columns - 1 ? 0 : gapDp), Ui.dp(this, gapDp));
                feedGrid.addView(card, cardLp);
                Ui.animateEntrance(card, Math.min(i * 28L, 224L));
            }
        }
        if (catalogLoading) {
            TextView status = Ui.text(this, "Обновляем каталог…", 11, Ui.MUTED, false);
            status.setGravity(Gravity.CENTER);
            status.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 14));
            body.addView(status);
        }
        setMainContent(scroll, true);
    }

    private int rawResponsiveContentWidthDp() {
        float density = getResources().getDisplayMetrics().density;
        int measuredWidth = screenContainer == null ? 0 : screenContainer.getWidth();
        if (measuredWidth > 0 && density > 0f) return Math.round(measuredWidth / density);
        int screenWidthDp = getResources().getConfiguration().screenWidthDp;
        if (screenWidthDp <= 0 && density > 0f) {
            screenWidthDp = Math.round(getResources().getDisplayMetrics().widthPixels / density);
        }
        return screenWidthDp >= 600 ? Math.max(320, screenWidthDp - 82) : Math.max(320, screenWidthDp);
    }

    private int maxContentWidthDp() {
        float density = getResources().getDisplayMetrics().density;
        return Math.max(320, Math.round(getResources().getDimension(R.dimen.tablet_page_max_width) / density));
    }

    private int responsiveContentWidthDp() {
        return Math.min(rawResponsiveContentWidthDp(), maxContentWidthDp());
    }

    private void setMainContent(View content, boolean constrainWidth) {
        screenContainer.removeAllViews();
        int widthDp = rawResponsiveContentWidthDp();
        if (constrainWidth && widthDp > maxContentWidthDp()) {
            FrameLayout centered = new FrameLayout(this);
            centered.addView(content, new FrameLayout.LayoutParams(
                    Ui.dp(this, maxContentWidthDp()), -1, Gravity.CENTER));
            screenContainer.addView(centered, new FrameLayout.LayoutParams(-1, -1));
        } else {
            screenContainer.addView(content, new FrameLayout.LayoutParams(-1, -1));
        }
    }

    private ScrollView createResponsiveScroll(View child) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(child, new ScrollView.LayoutParams(-1, -2));
        return scroll;
    }

    private View createFeedCard(Title title, int cardWidthDp) {
        View card = LayoutInflater.from(this).inflate(R.layout.item_feed, null, false);
        card.setClipToOutline(true);

        FrameLayout media = card.findViewById(R.id.feed_media);
        ViewGroup.LayoutParams mediaLp = media.getLayoutParams();
        mediaLp.height = Ui.dp(this, Math.max(168, cardWidthDp * 9 / 16));
        media.setLayoutParams(mediaLp);
        ImageView backdrop = card.findViewById(R.id.feed_backdrop);
        ArtworkLoader.load(backdrop, title.backdrop.trim().isEmpty() ? title.poster : title.backdrop);

        TextView quality = card.findViewById(R.id.feed_quality);
        quality.setText(title.quality.trim().isEmpty() ? "TSUYU" : title.quality.toUpperCase(Locale.ROOT));
        TextView duration = card.findViewById(R.id.feed_duration);
        duration.setText(title.isSeries() && title.episodesTotal > 0
                ? title.episodesTotal + " сер."
                : title.year > 0 ? String.valueOf(title.year) : "▶ Смотреть");

        ImageView poster = card.findViewById(R.id.feed_poster);
        ArtworkLoader.load(poster, title.poster.trim().isEmpty() ? title.backdrop : title.poster);
        TextView name = card.findViewById(R.id.feed_title);
        name.setText(title.title);
        TextView details = card.findViewById(R.id.feed_details);
        details.setText(title.displayCategory() + (title.year > 0 ? "  ·  " + title.year : "")
                + (title.rating > 0 ? String.format(Locale.US, "  ·  ★ %.1f", title.rating) : ""));

        TextView more = card.findViewById(R.id.feed_more);
        more.setOnClickListener(v -> {
            Ui.tap(v);
            new AlertDialog.Builder(this)
                    .setTitle(title.title)
                    .setItems(new String[]{UserStore.isFavorite(this, title) ? "Удалить из коллекции" : "В коллекцию", "Открыть тайтл"}, (dialog, which) -> {
                        if (which == 0) {
                            boolean added = UserStore.toggleFavorite(this, title);
                            syncFavorite(title, added);
                            Ui.toast(this, added ? "Добавлено в коллекцию" : "Удалено из коллекции");
                        } else openTitle(title);
                    }).show();
        });
        card.setOnClickListener(v -> { Ui.tap(v); openTitle(title); });
        return card;
    }

    private List<Title> sortForHome(List<Title> source) {
        List<Title> out = new ArrayList<>(source == null ? Collections.emptyList() : source);
        out.sort((a, b) -> Double.compare(b.rating, a.rating));
        return out;
    }

    private List<Title> filterTitles(List<Title> source, String category) {
        List<Title> out = new ArrayList<>();
        for (Title item : source) if (categoryMatches(item, category)) out.add(item);
        return out;
    }

    private boolean categoryMatches(Title item, String category) {
        if (item == null || "all".equals(category)) return true;
        if ("series".equals(category)) return "series".equals(item.category);
        if ("film".equals(category)) return "film".equals(item.category);
        if ("anime".equals(category)) return "anime".equals(item.category);
        if ("dorama".equals(category)) return "dorama".equals(item.category);
        return true;
    }

    private View buildHero(Title title) {
        FrameLayout hero = new FrameLayout(this);
        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 238));
        heroLp.topMargin = Ui.dp(this, 10);
        hero.setLayoutParams(heroLp);
        hero.setBackground(Ui.shape(Ui.SURFACE, 14, this));
        hero.setClipToOutline(true);
        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackgroundResource(R.drawable.bg_poster_placeholder);
        hero.addView(image, new FrameLayout.LayoutParams(-1, -1));
        ArtworkLoader.load(image, title.backdrop.trim().isEmpty() ? title.poster : title.backdrop);
        View scrim = new View(this);
        GradientDrawable gradient = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00080A0D, 0x33080A0D, 0xF0080A0D});
        scrim.setBackground(gradient);
        hero.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout content = Ui.column(this);
        content.setGravity(Gravity.BOTTOM);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 15));
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-1, -1);
        hero.addView(content, cp);
        TextView badge = Ui.text(this, "✦   ВЫБОР TSUYU", 10, Ui.WHITE, true);
        badge.setPadding(Ui.dp(this, 9), Ui.dp(this, 6), Ui.dp(this, 9), Ui.dp(this, 6));
        badge.setBackground(Ui.shape(0xB8147FFB, 5, this));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
        bp.bottomMargin = Ui.dp(this, 10);
        content.addView(badge, bp);
        TextView heading = Ui.text(this, title.title, 24, Ui.WHITE, true);
        heading.setMaxLines(2);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        content.addView(heading);
        TextView meta = Ui.text(this, title.metadataLine() + "  ·  " + title.displayCategory(), 12, 0xFFE0E4E9, false);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
        mp.topMargin = Ui.dp(this, 6);
        content.addView(meta, mp);
        TextView action = Ui.button(this, "▶    Смотреть", true);
        action.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, -2);
        ap.topMargin = Ui.dp(this, 12);
        content.addView(action, ap);
        View.OnClickListener open = v -> openTitle(title);
        hero.setOnClickListener(open);
        action.setOnClickListener(open);
        return hero;
    }

    private void addSection(LinearLayout body, String title, String action, List<Title> items, boolean continueWatching) {
        if (items == null || items.isEmpty()) return;
        LinearLayout header = Ui.row(this);
        TextView section = Ui.sectionTitle(this, title);
        header.addView(section);
        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        TextView seeAll = Ui.text(this, action + "  ›", 11, Ui.BLUE, true);
        seeAll.setPadding(Ui.dp(this, 6), Ui.dp(this, 14), 0, Ui.dp(this, 10));
        seeAll.setOnClickListener(v -> setTab(TAB_CATALOG));
        header.addView(seeAll);
        body.addView(header);

        HorizontalScrollView horizontal = new HorizontalScrollView(this);
        horizontal.setHorizontalScrollBarEnabled(false);
        horizontal.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout row = Ui.row(this);
        int shelfCardWidthDp = shelfCardWidthDp();
        for (int i = 0; i < Math.min(items.size(), 12); i++) {
            Title item = items.get(i);
            View card = createTitleCard(item, continueWatching, shelfCardWidthDp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, shelfCardWidthDp), -2);
            lp.rightMargin = Ui.dp(this, 9);
            row.addView(card, lp);
        }
        horizontal.addView(row, new HorizontalScrollView.LayoutParams(-2, -2));
        body.addView(horizontal);
    }

    private int shelfCardWidthDp() {
        int contentWidth = responsiveContentWidthDp();
        float visibleCards = contentWidth >= 900 ? 5f : contentWidth >= 600 ? 4.2f : 2.2f;
        return Math.max(142, Math.min(220, Math.round(contentWidth / visibleCards)));
    }

    private View createTitleCard(Title title, boolean continueWatching, int widthDp) {
        View card = LayoutInflater.from(this).inflate(R.layout.item_title, null, false);
        bindTitleCard(card, title, continueWatching, widthDp);
        return card;
    }

    private void bindTitleCard(View card, Title title, boolean continueWatching, int widthDp) {
        FrameLayout media = card.findViewById(R.id.card_media);
        if (media != null) {
            ViewGroup.LayoutParams mediaLp = media.getLayoutParams();
            mediaLp.height = Ui.dp(this, Math.max(168, Math.round(widthDp * 1.40f)));
            media.setLayoutParams(mediaLp);
        }
        ImageView poster = card.findViewById(R.id.card_poster);
        poster.setBackgroundResource(R.drawable.bg_poster_placeholder);
        ArtworkLoader.load(poster, title.poster);
        TextView rating = card.findViewById(R.id.card_rating);
        if (title.rating > 0) {
            rating.setVisibility(View.VISIBLE);
            rating.setText(String.format(Locale.US, "★ %.1f", title.rating));
        } else rating.setVisibility(View.GONE);
        TextView type = card.findViewById(R.id.card_type);
        type.setText(continueWatching ? "▶   ПРОДОЛЖИТЬ" : title.displayCategory().toUpperCase(Locale.ROOT));
        TextView label = card.findViewById(R.id.card_title);
        label.setText(title.title);
        TextView meta = card.findViewById(R.id.card_meta);
        if (continueWatching) {
            int season = UserStore.progressSeason(this, title);
            int episode = UserStore.progressEpisode(this, title);
            meta.setText(title.isSeries() ? "Сезон " + season + " · Серия " + episode : "Продолжить просмотр");
        } else meta.setText(title.year > 0 ? String.valueOf(title.year) + (title.quality.trim().isEmpty() ? "" : " · " + title.quality) : title.quality);
        card.setOnClickListener(v -> { Ui.tap(v); openTitle(title); });
    }

    private final class CatalogAdapter extends RecyclerView.Adapter<CatalogAdapter.CardHolder> {
        private final List<Title> items = new ArrayList<>();

        @Override public CardHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View card = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_title, parent, false);
            return new CardHolder(card);
        }

        @Override public void onBindViewHolder(CardHolder holder, int position) {
            bindTitleCard(holder.itemView, items.get(position), false, catalogCardWidth);
        }

        @Override public int getItemCount() { return items.size(); }

        void setItems(List<Title> titles) {
            items.clear();
            if (titles != null) items.addAll(titles);
            notifyDataSetChanged();
        }

        final class CardHolder extends RecyclerView.ViewHolder {
            CardHolder(View itemView) { super(itemView); }
        }
    }

    private void renderCatalog() {
        renderCatalog("");
        if (selectedTab == TAB_CATALOG) refreshCatalogue(categoryFilter, false);
    }

    private void renderCatalog(String initialQuery) {
        catalogSearchQuery = initialQuery == null ? "" : initialQuery;
        int sidePadding = getResources().getDimensionPixelSize(R.dimen.page_horizontal_margin);
        LinearLayout root = Ui.column(this);

        ScrollView headerScroll = new ScrollView(this);
        headerScroll.setFillViewport(false);
        headerScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout header = Ui.column(this);
        header.setPadding(sidePadding, Ui.dp(this, 8), sidePadding, 0);
        headerScroll.addView(header, new ScrollView.LayoutParams(-1, -2));
        root.addView(headerScroll, new LinearLayout.LayoutParams(-1, -2));

        TextView heading = Ui.text(this, "Каталог", 24, Ui.WHITE, true);
        header.addView(heading);
        EditText input = new EditText(this);
        searchInput = input;
        input.setSingleLine(true);
        input.setTextSize(14);
        input.setTextColor(Ui.WHITE);
        input.setHintTextColor(Ui.MUTED);
        input.setHint("Название, сериал или дорама");
        input.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0);
        input.setCompoundDrawableTintList(ColorStateList.valueOf(Ui.MUTED));
        input.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        input.setBackground(Ui.strokeShape(Ui.RAISED, 10, Ui.LINE, this));
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setText(catalogSearchQuery);
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 48));
        inputLp.topMargin = Ui.dp(this, 12);
        header.addView(input, inputLp);

        LinearLayout chips = Ui.row(this);
        String[][] filters = {{"all", "Все"}, {"dorama", "Дорамы"}, {"anime", "Аниме"}, {"series", "Сериалы"}, {"film", "Фильмы"}};
        HorizontalScrollView chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        for (String[] filter : filters) {
            TextView chip = Ui.chip(this, filter[1], categoryFilter.equals(filter[0]));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.rightMargin = Ui.dp(this, 8);
            chip.setOnClickListener(v -> {
                Ui.tap(v);
                categoryFilter = filter[0];
                String q = input.getText().toString().trim();
                renderCatalog(q);
                if (q.isEmpty()) refreshCatalogue(categoryFilter, false);
                else searchRemote(q, categoryFilter);
            });
            chips.addView(chip, cp);
        }
        chipScroll.addView(chips, new HorizontalScrollView.LayoutParams(-2, -2));
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(-1, -2);
        chipLp.topMargin = Ui.dp(this, 10);
        header.addView(chipScroll, chipLp);

        LinearLayout sortRow = Ui.row(this);
        String[][] sorts = {{"popular", "Популярное"}, {"rating", "Рейтинг"}, {"year", "Новинки"}};
        for (String[] sort : sorts) {
            TextView chip = Ui.chip(this, sort[1], catalogSort.equals(sort[0]));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(this, 7);
            chip.setOnClickListener(v -> {
                Ui.tap(v);
                catalogSort = sort[0];
                String q = input.getText().toString().trim();
                renderCatalog(q);
                if (q.isEmpty()) refreshCatalogue(categoryFilter, false);
                else searchRemote(q, categoryFilter);
            });
            sortRow.addView(chip, lp);
        }
        LinearLayout.LayoutParams sortLp = new LinearLayout.LayoutParams(-1, -2);
        sortLp.topMargin = Ui.dp(this, 8);
        header.addView(sortRow, sortLp);

        catalogStatus = Ui.text(this, "", 11, Ui.MUTED, false);
        catalogStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(-1, -2);
        statusLp.topMargin = Ui.dp(this, 10);
        statusLp.bottomMargin = Ui.dp(this, 4);
        header.addView(catalogStatus, statusLp);

        FrameLayout results = new FrameLayout(this);
        root.addView(results, new LinearLayout.LayoutParams(-1, 0, 1f));
        int sidePaddingDp = Math.round(sidePadding / getResources().getDisplayMetrics().density);
        int availableWidthDp = Math.max(280, responsiveContentWidthDp() - sidePaddingDp * 2);
        catalogColumns = Math.max(2, Math.min(6, availableWidthDp / 168));
        catalogCardWidth = Math.max(132,
                (availableWidthDp - 8 * (catalogColumns - 1)) / catalogColumns);
        catalogGrid = new RecyclerView(this);
        catalogGrid.setClipToPadding(false);
        catalogGrid.setPadding(sidePadding, Ui.dp(this, 2), sidePadding, Ui.dp(this, 16));
        catalogGrid.setOverScrollMode(View.OVER_SCROLL_NEVER);
        catalogGrid.setLayoutManager(new GridLayoutManager(this, catalogColumns));
        catalogGrid.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override public void getItemOffsets(android.graphics.Rect outRect, View view,
                                                 RecyclerView parent, RecyclerView.State state) {
                int position = parent.getChildAdapterPosition(view);
                if (position == RecyclerView.NO_POSITION) return;
                int column = position % catalogColumns;
                int spacingPx = Ui.dp(MainActivity.this, 8);
                outRect.left = column * spacingPx / catalogColumns;
                outRect.right = spacingPx - (column + 1) * spacingPx / catalogColumns;
                outRect.bottom = Ui.dp(MainActivity.this, 11);
            }
        });
        DefaultItemAnimator itemAnimator = new DefaultItemAnimator();
        itemAnimator.setSupportsChangeAnimations(false);
        catalogGrid.setItemAnimator(itemAnimator);
        catalogGrid.setItemViewCacheSize(8);
        catalogAdapter = new CatalogAdapter();
        catalogGrid.setAdapter(catalogAdapter);
        results.addView(catalogGrid, new FrameLayout.LayoutParams(-1, -1));

        catalogEmpty = Ui.text(this, "", 13, Ui.SECONDARY, false);
        catalogEmpty.setGravity(Gravity.CENTER);
        catalogEmpty.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24));
        catalogEmpty.setVisibility(View.GONE);
        results.addView(catalogEmpty, new FrameLayout.LayoutParams(-1, -1));
        populateCatalog(catalogSearchQuery);

        input.setOnEditorActionListener((v, actionId, event) -> {
            String query = input.getText().toString().trim();
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(), 0);
                if (query.length() >= 2) searchRemote(query, categoryFilter);
                return true;
            }
            return false;
        });
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (pendingSearch != null) main.removeCallbacks(pendingSearch);
                String query = s.toString().trim();
                catalogSearchQuery = query;
                if (query.length() < 2) {
                    searchGeneration++;
                    catalogLoading = false;
                    populateCatalog(query);
                    return;
                }
                catalogLoading = true;
                populateCatalog(query);
                pendingSearch = () -> searchRemote(query, categoryFilter);
                main.postDelayed(pendingSearch, 520);
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        setMainContent(root, true);
    }

    private void populateCatalog(String query) {
        if (catalogGrid == null || catalogAdapter == null || catalogEmpty == null || catalogStatus == null) return;
        List<Title> filtered = filterAndSearch(catalog, categoryFilter, query);
        catalogAdapter.setItems(filtered);
        catalogStatus.setText(catalogLoading ? "Ищем в каталоге…" : resultLabel(query));
        catalogGrid.setVisibility(filtered.isEmpty() ? View.GONE : View.VISIBLE);
        catalogEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
        catalogEmpty.setText(catalogLoading ? "Ищем в каталоге…"
                : "Пока пусто. Измените запрос или подключите API каталога в профиле.");
    }

    private String resultLabel(String query) {
        if (query != null && !query.trim().isEmpty()) return "Найдено в локальном каталоге и источниках";
        return "Подборка · " + countFiltered(catalog, categoryFilter) + " тайтлов";
    }

    private int countFiltered(List<Title> list, String category) {
        int count = 0;
        for (Title item : list) if (categoryMatches(item, category)) count++;
        return count;
    }

    private List<Title> filterAndSearch(List<Title> source, String category, String query) {
        List<Title> out = new ArrayList<>();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        for (Title item : source) {
            if (!categoryMatches(item, category)) continue;
            if (!q.isEmpty() && !item.title.toLowerCase(Locale.ROOT).contains(q)
                    && !item.originalTitle.toLowerCase(Locale.ROOT).contains(q)) continue;
            out.add(item);
        }
        return out;
    }

    private void renderClips() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        if (catalog.isEmpty()) {
            TextView empty = Ui.text(this, "Кадры появятся после загрузки каталога", 14, Ui.SECONDARY, false);
            empty.setGravity(Gravity.CENTER);
            root.addView(empty, new FrameLayout.LayoutParams(-1, -1));
            showClipRoot(root);
            return;
        }
        List<Title> items = sortForHome(catalog);
        selectedClipIndex = Math.floorMod(selectedClipIndex, items.size());
        Title title = items.get(selectedClipIndex);
        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackgroundResource(R.drawable.bg_poster_placeholder);
        root.addView(image, new FrameLayout.LayoutParams(-1, -1));
        ArtworkLoader.load(image, title.backdrop.trim().isEmpty() ? title.poster : title.backdrop);
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x55000000, 0x00000000, 0x22000000, 0xF0000000}));
        root.addView(shade, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = Ui.row(this);
        top.setPadding(Ui.dp(this, 18), Ui.dp(this, 14), Ui.dp(this, 18), Ui.dp(this, 8));
        TextView back = Ui.text(this, "‹", 31, Ui.WHITE, false);
        back.setGravity(Gravity.CENTER);
        top.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 44)));
        back.setOnClickListener(v -> setTab(TAB_HOME));
        TextView forYou = Ui.text(this, "Для вас", 15, Ui.WHITE, true);
        forYou.setGravity(Gravity.CENTER);
        top.addView(forYou, new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1));
        TextView following = Ui.text(this, "Подписки", 14, 0xFFCFD2D8, false);
        following.setGravity(Gravity.CENTER);
        top.addView(following, new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1));
        TextView search = Ui.text(this, "⌕", 29, Ui.WHITE, false);
        search.setGravity(Gravity.CENTER);
        top.addView(search, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 44)));
        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        root.addView(top, topLp);
        following.setOnClickListener(v -> setTab(TAB_CATALOG));
        search.setOnClickListener(v -> setTab(TAB_CATALOG));

        LinearLayout actions = Ui.column(this);
        actions.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView like = addClipAction(actions, title.liked ? "♥" : "♡", title.likesCount > 0 ? String.valueOf(title.likesCount) : "Нравится");
        like.setOnClickListener(v -> toggleClipLike(title, like));
        TextView comments = addClipAction(actions, "▢", "Комментарии");
        comments.setOnClickListener(v -> openTitle(title));
        TextView share = addClipAction(actions, "↗", "Поделиться");
        share.setOnClickListener(v -> shareTitle(title));
        FrameLayout.LayoutParams actionLp = new FrameLayout.LayoutParams(Ui.dp(this, 74), -2, Gravity.END | Gravity.CENTER_VERTICAL);
        actionLp.setMargins(0, 0, Ui.dp(this, 8), Ui.dp(this, 66));
        root.addView(actions, actionLp);

        LinearLayout info = Ui.column(this);
        info.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 86), Ui.dp(this, 20));
        TextView badge = Ui.text(this, "КАДР ИЗ КАТАЛОГА  ·  " + title.displayCategory().toUpperCase(Locale.ROOT), 10, Ui.WHITE, true);
        badge.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        badge.setBackground(Ui.shape(0xAA101318, 6, this));
        info.addView(badge);
        TextView name = Ui.text(this, title.title, 21, Ui.WHITE, true);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(-1, -2);
        nameLp.topMargin = Ui.dp(this, 11);
        info.addView(name, nameLp);
        TextView description = Ui.text(this, title.description.trim().isEmpty()
                ? title.metadataLine() : title.description, 12, 0xFFE1E4E8, false);
        description.setMaxLines(2);
        description.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(-1, -2);
        descLp.topMargin = Ui.dp(this, 5);
        info.addView(description, descLp);
        TextView watch = Ui.button(this, "▶   Смотреть тайтл", true);
        watch.setPadding(Ui.dp(this, 16), Ui.dp(this, 11), Ui.dp(this, 16), Ui.dp(this, 11));
        LinearLayout.LayoutParams watchLp = new LinearLayout.LayoutParams(-2, -2);
        watchLp.topMargin = Ui.dp(this, 13);
        info.addView(watch, watchLp);
        watch.setOnClickListener(v -> openTitle(title));
        FrameLayout.LayoutParams infoLp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        root.addView(info, infoLp);

        TextView next = Ui.text(this, "⌄", 28, Ui.WHITE, true);
        next.setGravity(Gravity.CENTER);
        next.setBackground(Ui.shape(0x55202024, 24, this));
        FrameLayout.LayoutParams nextLp = new FrameLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42), Gravity.TOP | Gravity.END);
        nextLp.setMargins(0, Ui.dp(this, 67), Ui.dp(this, 16), 0);
        root.addView(next, nextLp);
        next.setOnClickListener(v -> { Ui.tap(v); selectedClipIndex = (selectedClipIndex + 1) % items.size(); renderClips(); });
        root.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;
            @Override public boolean onTouch(View v, android.view.MotionEvent event) {
                if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                    downX = event.getX(); downY = event.getY(); return true;
                }
                if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
                    float dy = event.getY() - downY;
                    float dx = event.getX() - downX;
                    if (Math.abs(dy) > Ui.dp(MainActivity.this, 65) && Math.abs(dy) > Math.abs(dx)) {
                        selectedClipIndex = Math.floorMod(selectedClipIndex + (dy < 0 ? 1 : -1), items.size());
                        renderClips();
                    }
                    return true;
                }
                return true;
            }
        });
        showClipRoot(root);
    }

    private void showClipRoot(FrameLayout root) {
        root.setAlpha(0f);
        setMainContent(root, false);
        root.animate().alpha(1f).setDuration(220).start();
    }

    private TextView addClipAction(LinearLayout parent, String symbol, String label) {
        LinearLayout action = Ui.column(this);
        action.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView icon = Ui.text(this, symbol, 27, Ui.WHITE, true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(Ui.shape(0x8820232A, 30, this));
        action.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        TextView caption = Ui.text(this, label, 9, Ui.WHITE, true);
        caption.setGravity(Gravity.CENTER);
        caption.setMaxLines(1);
        LinearLayout.LayoutParams captionLp = new LinearLayout.LayoutParams(-1, -2);
        captionLp.topMargin = Ui.dp(this, 4);
        action.addView(caption, captionLp);
        LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(-1, -2);
        actionLp.bottomMargin = Ui.dp(this, 18);
        parent.addView(action, actionLp);
        return icon;
    }

    private void toggleClipLike(Title title, TextView likeButton) {
        if (!UserStore.apiBase(this).isEmpty() && "siteA".equals(title.backend)) {
            likeButton.setEnabled(false);
            io.execute(() -> {
                JSONObject result = null;
                try { result = SiteApiClient.toggleLike(this, title); } catch (Exception ignored) { }
                JSONObject response = result;
                main.post(() -> {
                    likeButton.setEnabled(true);
                    if (response != null) {
                        title.liked = response.optBoolean("liked", !title.liked);
                        title.likesCount = response.optInt("likesCount", title.likesCount);
                        likeButton.setText(title.liked ? "♥" : "♡");
                        Ui.toast(this, title.liked ? "Нравится" : "Отменено");
                    } else Ui.toast(this, "Не удалось обновить реакцию");
                });
            });
        } else {
            boolean added = UserStore.toggleFavorite(this, title);
            likeButton.setText(added ? "♥" : "♡");
            Ui.toast(this, added ? "Добавлено в коллекцию" : "Удалено из коллекции");
        }
    }

    private void shareTitle(Title title) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, "Смотрю «" + title.title + "» в TSUYU");
        startActivity(Intent.createChooser(send, "Поделиться тайтлом"));
    }

    private void syncFavorite(Title title, boolean nowFavorite) {
        if (UserStore.apiBase(this).isEmpty()) return;
        io.execute(() -> {
            Boolean serverState = null;
            try { serverState = SiteApiClient.toggleFavorite(this, title, !nowFavorite); }
            catch (Exception ignored) { }
            Boolean result = serverState;
            main.post(() -> {
                if (result == null) return;
                title.favorited = result;
                if (result) UserStore.addFavorite(this, title);
                else UserStore.removeFavorite(this, title);
                if (result != nowFavorite) Ui.toast(this, "Коллекция синхронизирована с сайтом");
            });
        });
    }

    private void renderCollection() {
        LinearLayout body = Ui.column(this);
        int pageMargin = getResources().getDimensionPixelSize(R.dimen.page_horizontal_margin);
        body.setPadding(pageMargin, Ui.dp(this, 10), pageMargin, Ui.dp(this, 26));
        ScrollView scroll = createResponsiveScroll(body);
        body.addView(Ui.text(this, "Коллекция", 24, Ui.WHITE, true));
        addSection(body, "Продолжить просмотр", "История", UserStore.history(this), true);
        List<Title> favorites = UserStore.favorites(this);
        TextView sub = Ui.sectionTitle(this, "Смотреть позже");
        body.addView(sub);
        if (favorites.isEmpty()) {
            TextView empty = Ui.text(this, "Сохраняйте сериалы и дорамы — они появятся здесь.", 13, Ui.SECONDARY, false);
            empty.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 28));
            body.addView(empty);
        } else addGrid(body, favorites);
        setMainContent(scroll, true);
    }

    private void renderDownloads() {
        LinearLayout body = Ui.column(this);
        int pageMargin = getResources().getDimensionPixelSize(R.dimen.page_horizontal_margin);
        body.setPadding(pageMargin, Ui.dp(this, 10), pageMargin, Ui.dp(this, 26));
        ScrollView scroll = createResponsiveScroll(body);
        body.addView(Ui.text(this, "Загрузки", 24, Ui.WHITE, true));
        String storage = "Офлайн · прямые и найденные в iframe MP4/HLS/DASH · DRM и сессионная защита не обходятся · занято "
                + android.text.format.Formatter.formatShortFileSize(this, DownloadCenter.cacheBytes(this))
                + " из " + android.text.format.Formatter.formatShortFileSize(this, DownloadCenter.MAX_OFFLINE_STORAGE_BYTES)
                + " · при переполнении удаляются старые загрузки; если этого недостаточно, текущая отменяется · свободно "
                + android.text.format.Formatter.formatShortFileSize(this, DownloadCenter.availableBytes(this))
                + " · удаляйте загрузки здесь, чтобы освободить место";
        TextView note = Ui.text(this, storage, 12, Ui.SECONDARY, false);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(-1, -2);
        noteLp.topMargin = Ui.dp(this, 6);
        body.addView(note, noteLp);
        List<Download> downloads = DownloadCenter.all(this);
        if (downloads.isEmpty()) {
            TextView empty = Ui.text(this, "Здесь будут загруженные серии. TSUYU отслеживает прямые MP4/HLS/DASH-ссылки в iframe и передаёт их Media3; загрузка возможна только если источник разрешает доступ без обхода DRM или сессионной защиты.", 13, Ui.SECONDARY, false);
            empty.setPadding(Ui.dp(this, 12), Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 18));
            empty.setBackground(Ui.shape(Ui.SURFACE, 10, this));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(this, 18);
            body.addView(empty, lp);
        } else {
            for (Download download : downloads) {
                LinearLayout card = Ui.row(this);
                card.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12));
                card.setBackground(Ui.rippleBackground(Ui.strokeShape(Ui.SURFACE, 10, Ui.LINE, this), 10, this));
                TextView icon = Ui.text(this, download.state == Download.STATE_COMPLETED ? "✓" : "↓", 20, Ui.BLUE, true);
                icon.setGravity(Gravity.CENTER);
                card.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));
                LinearLayout details = Ui.column(this);
                TextView title = Ui.text(this, DownloadCenter.savedTitle(download), 13, Ui.WHITE, true);
                TextView state = Ui.text(this, DownloadCenter.formatState(download), 11, Ui.SECONDARY, false);
                details.addView(title);
                LinearLayout.LayoutParams stateLp = new LinearLayout.LayoutParams(-1, -2);
                stateLp.topMargin = Ui.dp(this, 4);
                details.addView(state, stateLp);
                LinearLayout.LayoutParams detailLp = new LinearLayout.LayoutParams(0, -2, 1);
                detailLp.leftMargin = Ui.dp(this, 10);
                card.addView(details, detailLp);
                TextView remove = Ui.text(this, "Удалить", 11, Ui.MUTED, true);
                remove.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10));
                remove.setOnClickListener(v -> {
                    Ui.tap(v);
                    DownloadCenter.remove(this, download.request.id);
                });
                card.addView(remove);
                LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(-1, -2);
                itemLp.topMargin = Ui.dp(this, 9);
                body.addView(card, itemLp);
                if (download.state == Download.STATE_COMPLETED) {
                    card.setOnClickListener(v -> {
                        Title titleModel = DownloadCenter.savedTitleModel(download);
                        openPlayer(titleModel, download.request.uri.toString(),
                                DownloadCenter.savedSeason(download), DownloadCenter.savedEpisode(download), titleModel.title);
                    });
                }
            }
        }
        setMainContent(scroll, true);
    }

    private void renderProfile() {
        LinearLayout body = Ui.column(this);
        int pageMargin = getResources().getDimensionPixelSize(R.dimen.page_horizontal_margin);
        body.setPadding(pageMargin, Ui.dp(this, 10), pageMargin, Ui.dp(this, 28));
        ScrollView scroll = createResponsiveScroll(body);
        body.addView(Ui.text(this, "Профиль", 24, Ui.WHITE, true));
        LinearLayout profile = Ui.row(this);
        profile.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        profile.setBackground(Ui.strokeShape(Ui.SURFACE, 12, Ui.LINE, this));
        TextView avatar = Ui.text(this, "T", 22, Ui.WHITE, true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(Ui.shape(Ui.BLUE, 50, this));
        profile.addView(avatar, new LinearLayout.LayoutParams(Ui.dp(this, 50), Ui.dp(this, 50)));
        LinearLayout info = Ui.column(this);
        String currentName = UserStore.apiDisplayName(this);
        TextView name = Ui.text(this, currentName.isEmpty() ? "Зритель TSUYU" : currentName, 15, Ui.WHITE, true);
        String accountLabel = UserStore.apiUsername(this).isEmpty() ? "Гостевой профиль" : "@" + UserStore.apiUsername(this);
        TextView stats = Ui.text(this, accountLabel + "  ·  " + UserStore.favorites(this).size()
                + " в коллекции  ·  " + UserStore.history(this).size() + " в истории", 11, Ui.SECONDARY, false);
        info.addView(name);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = Ui.dp(this, 5);
        info.addView(stats, slp);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, -2, 1);
        ilp.leftMargin = Ui.dp(this, 12);
        profile.addView(info, ilp);
        body.addView(profile);

        List<Title> watched = UserStore.history(this);
        if (!watched.isEmpty()) addSection(body, "История просмотра", "Все", watched, true);
        List<Title> saved = UserStore.favorites(this);
        if (!saved.isEmpty()) addSection(body, "Смотреть позже", "Все", saved, false);

        body.addView(Ui.sectionTitle(this, "Аккаунт и данные"));
        addSettingsRow(body, "Аккаунт", UserStore.apiUsername(this).isEmpty()
                ? "Войти или создать аккаунт сайта" : "@" + UserStore.apiUsername(this) + " · управление входом", this::showAuthOptions);
        addSettingsRow(body, "Подключить сайт", UserStore.apiBase(this).trim().isEmpty()
                ? "Настроить API-каталог" : UserStore.apiBase(this), this::showApiSettings);
        addSettingsRow(body, "Источники видео", "Проверить состояние API и плееров", this::showSourceHealth);
        addSettingsRow(body, "Обновить каталог", "Синхронизировать каталог, избранное и историю", () -> {
            refreshCatalogue("all", true);
            refreshRemoteLibrary();
        });
        addSettingsRow(body, "Загрузки", "Офлайн-видео на устройстве", () -> setTab(TAB_DOWNLOADS));
        addSettingsRow(body, "Очистить историю", "Удалить отметки просмотра", () -> new AlertDialog.Builder(this)
                .setTitle("Очистить историю просмотра?")
                .setMessage("Избранное и загрузки останутся на устройстве.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Очистить", (dialog, which) -> {
                    UserStore.clearHistory(this);
                    if (!UserStore.apiBase(this).isEmpty()) io.execute(() -> {
                        try { SiteApiClient.clearRemoteHistory(this); } catch (Exception ignored) { }
                    });
                    renderProfile();
                }).show());
        body.addView(Ui.sectionTitle(this, "О TSUYU"));
        TextView about = Ui.text(this, "Нативное Android-приложение на Java и XML · Media3 1.11.1 · тёмная тема и яркие синие акценты. Каталог, поиск, аккаунт, коллекция, история, обсуждения и комнаты подключаются к одному из API-сайтов из комплекта.", 12, Ui.SECONDARY, false);
        about.setLineSpacing(Ui.dp(this, 3), 1f);
        about.setPadding(Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14));
        about.setBackground(Ui.shape(Ui.SURFACE, 10, this));
        body.addView(about);
        TextView version = Ui.text(this, "Версия " + BuildConfig.VERSION_NAME + " · package ru.kwmwslsls.tsuyu", 10, Ui.MUTED, false);
        version.setGravity(Gravity.CENTER);
        version.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 6));
        body.addView(version);
        setMainContent(scroll, true);
    }

    private void refreshApiProfile(boolean showToast) {
        if (UserStore.apiBase(this).isEmpty()) return;
        io.execute(() -> {
            JSONObject response = null;
            try { response = SiteApiClient.authMe(this); } catch (Exception ignored) { }
            JSONObject result = response;
            main.post(() -> {
                if (isFinishing() || result == null) return;
                JSONObject user = result.optJSONObject("user");
                if (user == null || user.length() == 0) {
                    UserStore.clearApiUser(this);
                } else {
                    UserStore.setApiUser(this,
                            user.optString("displayName", user.optString("username", "Зритель")),
                            user.optString("username", ""));
                }
                if (showToast) Ui.toast(this, user == null ? "Гостевой профиль" : "Аккаунт подключён");
                if (selectedTab == TAB_PROFILE) renderProfile();
            });
        });
    }

    private void showAuthOptions() {
        if (UserStore.apiBase(this).isEmpty()) {
            new AlertDialog.Builder(this).setTitle("Сначала подключите сайт")
                    .setMessage("Войдите через API-сервер, указанный в настройках профиля.")
                    .setNegativeButton("Позже", null)
                    .setPositiveButton("Настроить API", (dialog, which) -> showApiSettings()).show();
            return;
        }
        if (UserStore.apiUsername(this).isEmpty()) {
            showLoginDialog();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(UserStore.apiDisplayName(this))
                .setMessage("Аккаунт @" + UserStore.apiUsername(this) + " подключён к сайту.")
                .setNegativeButton("Закрыть", null)
                .setNeutralButton("Сменить аккаунт", (dialog, which) -> showLoginDialog())
                .setPositiveButton("Выйти", (dialog, which) -> runLogout())
                .show();
    }

    private void showLoginDialog() {
        EditText login = authInput("Логин или email", android.text.InputType.TYPE_CLASS_TEXT);
        EditText password = authInput("Пароль", android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout fields = Ui.column(this);
        fields.addView(login);
        LinearLayout.LayoutParams passwordLp = new LinearLayout.LayoutParams(-1, -2);
        passwordLp.topMargin = Ui.dp(this, 9);
        fields.addView(password, passwordLp);
        TextView hint = Ui.text(this, "Сессия хранится в приватном хранилище приложения. Пароль не сохраняется.", 10, Ui.MUTED, false);
        hint.setPadding(0, Ui.dp(this, 10), 0, 0);
        fields.addView(hint);
        fields.setPadding(Ui.dp(this, 20), Ui.dp(this, 4), Ui.dp(this, 20), 0);
        new AlertDialog.Builder(this).setTitle("Войти")
                .setView(fields)
                .setNegativeButton("Отмена", null)
                .setNeutralButton("Регистрация", (dialog, which) -> showRegisterDialog())
                .setPositiveButton("Войти", (dialog, which) -> runLogin(login.getText().toString().trim(), password.getText().toString()))
                .show();
    }

    private void showRegisterDialog() {
        EditText username = authInput("Логин", android.text.InputType.TYPE_CLASS_TEXT);
        EditText display = authInput("Имя профиля", android.text.InputType.TYPE_CLASS_TEXT);
        EditText email = authInput("Email (нужен сайту A)", android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText password = authInput("Пароль · минимум 6 символов", android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout fields = Ui.column(this);
        fields.addView(username);
        fields.addView(display, authFieldLayout());
        fields.addView(email, authFieldLayout());
        fields.addView(password, authFieldLayout());
        fields.setPadding(Ui.dp(this, 20), Ui.dp(this, 4), Ui.dp(this, 20), 0);
        new AlertDialog.Builder(this).setTitle("Создать аккаунт")
                .setView(fields)
                .setNegativeButton("Отмена", null)
                .setNeutralButton("Уже есть аккаунт", (dialog, which) -> showLoginDialog())
                .setPositiveButton("Зарегистрироваться", (dialog, which) -> runRegister(
                        username.getText().toString().trim(), email.getText().toString().trim(),
                        display.getText().toString().trim(), password.getText().toString()))
                .show();
    }

    private EditText authInput(String hint, int inputType) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextSize(14);
        input.setInputType(inputType);
        input.setHint(hint);
        input.setTextColor(Ui.WHITE);
        input.setHintTextColor(Ui.MUTED);
        input.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
        input.setBackground(Ui.strokeShape(Ui.RAISED, 8, Ui.LINE, this));
        return input;
    }

    private LinearLayout.LayoutParams authFieldLayout() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 8);
        return lp;
    }

    private void runLogin(String login, String password) {
        if (login.isEmpty() || password.isEmpty()) { Ui.toast(this, "Введите логин и пароль"); return; }
        io.execute(() -> {
            JSONObject response = null;
            String error = "Не удалось войти";
            try { response = SiteApiClient.login(this, login, password); }
            catch (Exception e) { if (e.getMessage() != null) error = e.getMessage(); }
            JSONObject result = response;
            String message = error;
            main.post(() -> {
                JSONObject user = result == null ? null : result.optJSONObject("user");
                if (user == null) Ui.toast(this, message);
                else {
                    UserStore.setApiUser(this, user.optString("displayName", user.optString("username", "Зритель")), user.optString("username", login));
                    Ui.toast(this, "Добро пожаловать, " + UserStore.apiDisplayName(this));
                    refreshRemoteLibrary();
                    renderProfile();
                }
            });
        });
    }

    private void runRegister(String username, String email, String displayName, String password) {
        if (username.length() < 3 || password.length() < 6) { Ui.toast(this, "Логин — от 3 символов, пароль — от 6"); return; }
        io.execute(() -> {
            JSONObject response = null;
            String error = "Не удалось создать аккаунт";
            try { response = SiteApiClient.register(this, username, email, displayName.isEmpty() ? username : displayName, password); }
            catch (Exception e) { if (e.getMessage() != null) error = e.getMessage(); }
            JSONObject result = response;
            String message = error;
            main.post(() -> {
                JSONObject user = result == null ? null : result.optJSONObject("user");
                if (user == null) Ui.toast(this, message);
                else {
                    UserStore.setApiUser(this, user.optString("displayName", username), user.optString("username", username));
                    Ui.toast(this, "Аккаунт создан");
                    refreshRemoteLibrary();
                    renderProfile();
                }
            });
        });
    }

    private void runLogout() {
        io.execute(() -> {
            boolean ok = false;
            try { SiteApiClient.logout(this); ok = true; } catch (Exception ignored) { }
            boolean result = ok;
            main.post(() -> {
                UserStore.clearApiUser(this);
                renderProfile();
                Ui.toast(this, result ? "Вы вышли из аккаунта" : "Локальный профиль обновлён");
            });
        });
    }

    private void showSourceHealth() {
        if (UserStore.apiBase(this).isEmpty()) {
            Ui.toast(this, "Сначала подключите API-сайт");
            showApiSettings();
            return;
        }
        Ui.toast(this, "Проверяем источники…");
        io.execute(() -> {
            JSONObject result = null;
            String error = "Не удалось связаться с сервером";
            try { result = SiteApiClient.sourceHealth(this); }
            catch (Exception e) { if (e.getMessage() != null) error = e.getMessage(); }
            JSONObject health = result;
            String message = error;
            main.post(() -> {
                if (health == null) {
                    new AlertDialog.Builder(this).setTitle("Проверка источников").setMessage(message).setPositiveButton("ОК", null).show();
                    return;
                }
                JSONArray sources = health.optJSONArray("sources");
                if (sources == null || sources.length() == 0) {
                    String status = health.optBoolean("ok", true) ? "API отвечает. Этот сайт не публикует подробный статус плееров." : "Сервер сообщил об ошибке.";
                    new AlertDialog.Builder(this).setTitle("Состояние API").setMessage(status).setPositiveButton("ОК", null).show();
                    return;
                }
                StringBuilder text = new StringBuilder();
                for (int i = 0; i < sources.length(); i++) {
                    JSONObject source = sources.optJSONObject(i);
                    if (source == null) continue;
                    if (text.length() > 0) text.append("\n\n");
                    text.append(source.optString("name", source.optString("id", "Источник")))
                            .append(" · ").append(source.optString("status", "unknown"))
                            .append(" · ").append(source.optInt("latencyMs", 0)).append(" мс");
                    String note = source.optString("note", "");
                    if (!note.isEmpty()) text.append("\n").append(note);
                }
                new AlertDialog.Builder(this).setTitle("Источники видео").setMessage(text.toString())
                        .setPositiveButton("ОК", null).show();
            });
        });
    }

    private void addSettingsRow(LinearLayout parent, String title, String subtitle, Runnable action) {
        LinearLayout row = Ui.row(this);
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 13), Ui.dp(this, 12), Ui.dp(this, 13));
        row.setBackground(Ui.rippleBackground(Ui.strokeShape(Ui.SURFACE, 10, Ui.LINE, this), 10, this));
        LinearLayout labels = Ui.column(this);
        labels.addView(Ui.text(this, title, 13, Ui.WHITE, true));
        TextView sub = Ui.text(this, subtitle, 10, Ui.SECONDARY, false);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = Ui.dp(this, 5);
        labels.addView(sub, sp);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Ui.text(this, "›", 22, Ui.MUTED, false));
        row.setOnClickListener(v -> { Ui.tap(v); action.run(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(this, 8);
        parent.addView(row, lp);
    }

    private void showApiSettings() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("https://ваш-домен.example");
        input.setText(UserStore.apiBase(this));
        input.setTextColor(Ui.WHITE);
        input.setHintTextColor(Ui.MUTED);
        input.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        input.setBackground(Ui.strokeShape(Ui.RAISED, 8, Ui.LINE, this));
        LinearLayout box = Ui.column(this);
        TextView help = Ui.text(this, "Укажите корневой HTTPS-адрес любого из двух развернутых сайтов. TSUYU определит формат каталога и подключит поиск, тайтлы, плееры, аккаунт, коллекцию, историю, комментарии и комнаты.", 12, Ui.SECONDARY, false);
        help.setLineSpacing(Ui.dp(this, 2), 1f);
        box.addView(help);
        LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(-1, -2);
        editLp.topMargin = Ui.dp(this, 12);
        box.addView(input, editLp);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 4), Ui.dp(this, 20), 0);
        new AlertDialog.Builder(this)
                .setTitle("API каталога")
                .setView(box)
                .setNegativeButton("Отмена", null)
                .setNeutralButton("Отключить", (dialog, which) -> {
                    UserStore.setApiBase(this, "");
                    catalog = new ArrayList<>(local);
                    refreshCatalogue("all", false);
                    renderCurrentTab();
                })
                .setPositiveButton("Сохранить", (dialog, which) -> {
                    String value = input.getText().toString().trim();
                    if (!value.isEmpty() && !value.startsWith("https://")) {
                        Ui.toast(this, "Укажите безопасный HTTPS-адрес");
                        return;
                    }
                    UserStore.setApiBase(this, value);
                    refreshCatalogue("all", false);
                    renderCurrentTab();
                })
                .show();
    }

    private void addGrid(LinearLayout parent, List<Title> items) {
        GridLayout grid = new GridLayout(this);
        int sidePaddingDp = Math.round(getResources().getDimension(R.dimen.page_horizontal_margin)
                / getResources().getDisplayMetrics().density);
        int availableWidthDp = Math.max(280, responsiveContentWidthDp() - sidePaddingDp * 2);
        int columns = Math.max(2, Math.min(6, availableWidthDp / 168));
        int width = Math.max(132, (availableWidthDp - 8 * (columns - 1)) / columns);
        grid.setColumnCount(columns);
        for (int i = 0; i < items.size(); i++) {
            View card = createTitleCard(items.get(i), false, width);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = 0;
            lp.height = -2;
            lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            int column = i % columns;
            lp.setMargins(0, 0, Ui.dp(this, column == columns - 1 ? 0 : 8), Ui.dp(this, 11));
            grid.addView(card, lp);
        }
        parent.addView(grid);
    }

    private void openTitle(Title title) {
        Intent intent = new Intent(this, DetailActivity.class);
        intent.putExtra(DetailActivity.EXTRA_TITLE, title.toJson().toString());
        startActivity(intent);
    }

    private void openPlayer(Title title, String url, int season, int episode, String episodeTitle) {
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_TITLE, title.toJson().toString());
        intent.putExtra(PlayerActivity.EXTRA_URL, url == null ? "" : url);
        intent.putExtra(PlayerActivity.EXTRA_SEASON, season);
        intent.putExtra(PlayerActivity.EXTRA_EPISODE, episode);
        intent.putExtra(PlayerActivity.EXTRA_EPISODE_TITLE, episodeTitle == null ? "" : episodeTitle);
        intent.putExtra(PlayerActivity.EXTRA_OFFLINE, true);
        startActivity(intent);
    }
}
