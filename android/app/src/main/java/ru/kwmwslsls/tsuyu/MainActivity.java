package ru.kwmwslsls.tsuyu;

import android.app.ActivityOptions;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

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
import java.util.concurrent.RejectedExecutionException;

public final class MainActivity extends AppCompatActivity {
    public static final String EXTRA_START_TAB = "start_tab";
    public static final int TAB_HOME = 0;
    public static final int TAB_CATALOG = 1;
    public static final int TAB_CLIPS = 2;
    public static final int TAB_COLLECTION = 3;
    public static final int TAB_DOWNLOADS = 4;
    public static final int TAB_PROFILE = 5;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(4);
    private final List<Title> local = new ArrayList<>();
    private List<Title> catalog = new ArrayList<>();
    private List<Title> searchResults;
    private LinearLayout bottomNav;
    private FrameLayout screenContainer;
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
    private TitleAdapter catalogAdapter;
    private HorizontalScrollView catalogGenreScroll;
    private LinearLayout catalogGenres;
    private TextView catalogStatus;
    private TextView catalogEmpty;
    private View catalogLoadingView;
    private String catalogSearchQuery = "";
    private RecyclerView downloadsList;
    private DownloadAdapter downloadAdapter;
    private TextView downloadsEmpty;
    private final LinkedHashMap<String, Download> downloadItems = new LinkedHashMap<>();
    private boolean downloadListenerRegistered;
    private DownloadManager downloadManager;
    private final DownloadManager.Listener downloadListener = new DownloadManager.Listener() {
        @Override public void onDownloadChanged(DownloadManager manager, Download download, Exception finalException) {
            main.post(() -> {
                if (!alive()) return;
                downloadItems.put(download.request.id, download);
                if (selectedTab == TAB_DOWNLOADS) updateDownloads();
            });
        }
        @Override public void onDownloadRemoved(DownloadManager manager, Download download) {
            main.post(() -> {
                if (!alive()) return;
                downloadItems.remove(download.request.id);
                if (selectedTab == TAB_DOWNLOADS) updateDownloads();
            });
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        Ui.edgeToEdge(this, findViewById(R.id.main_root));
        screenContainer = findViewById(R.id.screen_container);
        bottomNav = findViewById(R.id.bottom_navigation);
        selectedTab = Math.max(TAB_HOME, Math.min(TAB_PROFILE, getIntent().getIntExtra(EXTRA_START_TAB, TAB_HOME)));
        searchButton = findViewById(R.id.action_search);
        settingsButton = findViewById(R.id.action_settings);
        local.addAll(LocalCatalog.load(this));
        catalog.addAll(local);
        buildNavigation();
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
        runIo(() -> {
            List<Title> favorites = new ArrayList<>();
            List<SiteApiClient.HistoryEntry> history = new ArrayList<>();
            try { favorites = SiteApiClient.favorites(this); } catch (Exception ignored) { }
            try { history = SiteApiClient.history(this); } catch (Exception ignored) { }
            List<Title> remoteFavorites = favorites;
            List<SiteApiClient.HistoryEntry> remoteHistory = history;
            main.post(() -> {
                if (!alive()) return;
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
        if (downloadManager != null) downloadManager.removeListener(downloadListener);
        if (pendingSearch != null) main.removeCallbacks(pendingSearch);
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        super.onDestroy();
    }

    private boolean alive() { return !isFinishing() && !isDestroyed(); }

    private void runIo(Runnable task) {
        if (io.isShutdown() || isDestroyed()) return;
        try { io.execute(task); } catch (RejectedExecutionException ignored) { }
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        renderCurrentTab();
    }

    private void buildNavigation() {
        bottomNav.removeAllViews();
        String[] labels = {getString(R.string.nav_home), getString(R.string.nav_catalog), getString(R.string.nav_clips),
                getString(R.string.nav_collection), getString(R.string.nav_downloads), getString(R.string.nav_profile)};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_search, R.drawable.ic_clip,
                R.drawable.ic_heart, R.drawable.ic_download, R.drawable.ic_profile};
        for (int i = 0; i < labels.length; i++) {
            final int tab = i;
            View item = LayoutInflater.from(this).inflate(R.layout.item_nav, bottomNav, false);
            ImageView icon = item.findViewById(R.id.nav_icon);
            TextView label = item.findViewById(R.id.nav_label);
            icon.setImageResource(icons[i]);
            label.setText(labels[i]);
            item.setContentDescription(labels[i]);
            Ui.interactive(item);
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
            View indicator = item.findViewById(R.id.nav_indicator);
            if (active && indicator.getVisibility() != View.VISIBLE) Ui.pop(indicator);
            indicator.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
            item.setSelected(active);
        }
    }

    private void setTab(int tab) {
        if (selectedTab == tab && screenContainer.getChildCount() > 0) return;
        selectedTab = tab;
        updateNavigationColors();
        renderCurrentTab();
    }

    private void renderCurrentTab() {
        searchInput = null;
        if (selectedTab != TAB_CATALOG) {
            catalogGrid = null;
            catalogAdapter = null;
            catalogGenreScroll = null;
            catalogGenres = null;
            catalogStatus = null;
            catalogEmpty = null;
            catalogLoadingView = null;
        }
        if (selectedTab != TAB_DOWNLOADS) { downloadsList = null; downloadAdapter = null; downloadsEmpty = null; }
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
        final String sort = catalogSort;
        final String genre = genreFilter;
        runIo(() -> {
            List<Title> siteRemote = Collections.emptyList();
            String base = UserStore.apiBase(this).trim();
            if (!base.isEmpty()) {
                try { siteRemote = SiteApiClient.catalog(this, category, null, sort, genre); }
                catch (Exception ignored) { }
            }
            List<Title> directRemote = Collections.emptyList();
            try { directRemote = DirectApis.fetchCatalog(category, sort); }
            catch (Exception ignored) { }
            boolean receivedRemote = !siteRemote.isEmpty() || !directRemote.isEmpty();
            List<Title> merged = DirectApis.mergeTitles(siteRemote, directRemote, local);
            main.post(() -> {
                if (!alive() || generation != catalogueGeneration) return;
                catalogLoading = false;
                if (!merged.isEmpty()) catalog = merged;
                if (selectedTab == TAB_HOME) renderHome();
                else if (selectedTab == TAB_CATALOG && catalogGrid != null) {
                    renderGenreFilters();
                    populateCatalog(catalogSearchQuery);
                }
                if (showMessage) Ui.toast(this, receivedRemote
                        ? "Каталог обновлён · " + catalog.size() + " тайтлов"
                        : "Нет ответа от API · показан локальный каталог");
            });
        });
    }

    private void searchRemote(String query, String category) {
        long generation = ++searchGeneration;
        catalogSearchQuery = query;
        catalogLoading = true;
        if (selectedTab == TAB_CATALOG) populateCatalog(query);
        final String sort = catalogSort;
        final String genre = genreFilter;
        runIo(() -> {
            List<Title> siteResult = Collections.emptyList();
            if (!UserStore.apiBase(this).trim().isEmpty()) {
                try { siteResult = SiteApiClient.catalog(this, category, query, sort, genre); }
                catch (Exception ignored) { }
            }
            List<Title> directResult = Collections.emptyList();
            try { directResult = DirectApis.searchAll(query); }
            catch (Exception ignored) { }
            List<Title> localMatches = new ArrayList<>();
            String q = query.toLowerCase(Locale.ROOT);
            for (Title item : local) {
                if (item.title.toLowerCase(Locale.ROOT).contains(q)
                        || item.originalTitle.toLowerCase(Locale.ROOT).contains(q)) localMatches.add(item);
            }
            List<Title> merged = DirectApis.mergeTitles(siteResult, directResult, localMatches);
            main.post(() -> {
                if (!alive() || generation != searchGeneration || selectedTab != TAB_CATALOG) return;
                catalogLoading = false;
                searchResults = merged;
                catalog = DirectApis.mergeTitles(catalog, merged, local);
                if (catalogGrid != null) {
                    renderGenreFilters();
                    populateCatalog(query);
                }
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
        if (Title.isDigits(title.kpId)) return "kp:" + title.kpId.trim();
        if (Title.hasValue(title.imdbId)) return "imdb:" + title.imdbId.trim();
        if (title.collapsId > 0) return "col:" + title.collapsId;
        return title.title.trim().toLowerCase(Locale.ROOT) + "|" + title.year;
    }

    private void renderHome() {
        View scroll = LayoutInflater.from(this).inflate(R.layout.screen_home, screenContainer, false);
        LinearLayout filters = scroll.findViewById(R.id.home_filters);
        LinearLayout sections = scroll.findViewById(R.id.home_sections);
        GridLayout feed = scroll.findViewById(R.id.home_feed);
        TextView status = scroll.findViewById(R.id.home_status);
        scroll.findViewById(R.id.home_refresh).setOnClickListener(v -> { Ui.tap(v); Ui.pop(v); refreshCatalogue("all", true); });
        String[][] homeFilters = {{"all", "Для вас"}, {"dorama", "Дорамы"}, {"series", "Сериалы"}, {"film", "Фильмы"}, {"anime", "Аниме"}, {"top", "Топ"}};
        for (String[] filter : homeFilters) {
            TextView chip = Ui.chip(this, filter[1], homeFeedFilter.equals(filter[0]));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(this, 8);
            chip.setOnClickListener(v -> {
                Ui.tap(v);
                homeFeedFilter = filter[0];
                renderHome();
                if ("dorama".equals(filter[0]) || "anime".equals(filter[0]) || "film".equals(filter[0]) || "series".equals(filter[0])) {
                    if (filterTitles(catalog, filter[0]).size() < 12) refreshCatalogue(filter[0], false);
                }
            });
            filters.addView(chip, lp);
        }

        List<Title> visible = sortForHome(catalog);
        boolean allFeed = "all".equals(homeFeedFilter);
        if ("dorama".equals(homeFeedFilter) || "series".equals(homeFeedFilter)
                || "film".equals(homeFeedFilter) || "anime".equals(homeFeedFilter)) {
            visible = filterTitles(visible, homeFeedFilter);
        } else if ("top".equals(homeFeedFilter)) {
            visible = CatalogFilter.filter(visible, "all", "", "", "rating");
        }

        List<Title> history = UserStore.history(this);
        if (allFeed) {
            if (!visible.isEmpty()) sections.addView(buildHero(visible.get(0)));
            if (!history.isEmpty()) addSection(sections, "Продолжить просмотр", "История", history, true);
            String[][] rails = {
                    {"film", "Популярные фильмы"},
                    {"series", "Сериалы"},
                    {"dorama", "Дорамы"},
                    {"anime", "Аниме"}
            };
            for (String[] rail : rails) {
                List<Title> items = "film".equals(rail[0])
                        ? CatalogFilter.filter(visible, rail[0], "", "", "popular")
                        : filterTitles(visible, rail[0]);
                if (!items.isEmpty()) addSection(sections, rail[1], "Все", items, false, rail[0]);
            }
            feed.setVisibility(View.GONE);
        } else {
            feed.setVisibility(View.VISIBLE);
            int columns = Ui.gridColumns(this,
                    getResources().getDisplayMetrics().widthPixels - Ui.dimen(this, R.dimen.screen_padding) * 2,
                    1, getResources().getInteger(R.integer.feed_max_columns), R.dimen.feed_min_width);
            feed.setColumnCount(columns);
            int count = Math.min(36, visible.size());
            for (int i = 0; i < count; i++) {
                View card = createFeedCard(visible.get(i));
                GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
                lp.width = 0;
                lp.height = -2;
                lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
                lp.setMargins(i % columns == 0 ? 0 : Ui.dp(this, 4), Ui.dp(this, 12),
                        i % columns == columns - 1 ? 0 : Ui.dp(this, 4), 0);
                feed.addView(card, lp);
            }
        }
        if (visible.isEmpty()) status.setText(catalogLoading
                ? "Синхронизируем каталог…" : "Пока нет тайтлов. Проверьте API в профиле.");
        else if (catalogLoading) status.setText("Обновляем каталог…");
        else status.setText(allFeed ? "Коллекция фильмов, сериалов, дорам и аниме" : "");
        Ui.swap(screenContainer, scroll);
    }

    private View createFeedCard(Title title) {
        View card = LayoutInflater.from(this).inflate(R.layout.item_feed, null, false);
        ImageView image = card.findViewById(R.id.feed_image);
        ImageView avatar = card.findViewById(R.id.feed_avatar);
        image.setTransitionName("poster:" + title.stableKey());
        ArtworkLoader.load(image, title.backdrop.trim().isEmpty() ? title.poster : title.backdrop);
        ArtworkLoader.load(avatar, title.poster.trim().isEmpty() ? title.backdrop : title.poster);
        ((TextView) card.findViewById(R.id.feed_quality)).setText(title.quality.trim().isEmpty() ? "TSUYU" : title.quality.toUpperCase(Locale.ROOT));
        String length = title.isSeries() && title.episodesTotal > 0 ? title.episodesTotal + " сер." : title.year > 0 ? String.valueOf(title.year) : "▶ Смотреть";
        ((TextView) card.findViewById(R.id.feed_duration)).setText(length);
        ((TextView) card.findViewById(R.id.feed_title)).setText(title.title);
        ((TextView) card.findViewById(R.id.feed_meta)).setText(title.displayCategory() + (title.year > 0 ? "  ·  " + title.year : "")
                + (title.rating > 0 ? String.format(Locale.US, "  ·  ★ %.1f", title.rating) : ""));
        card.findViewById(R.id.feed_more).setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle(title.title)
                .setItems(new String[]{UserStore.isFavorite(this, title) ? "Удалить из коллекции" : "В коллекцию", "Открыть тайтл"}, (dialog, which) -> {
                    if (which == 0) {
                        boolean added = UserStore.toggleFavorite(this, title);
                        syncFavorite(title, added);
                        Ui.pop(v);
                        Ui.toast(this, added ? "Добавлено в коллекцию" : "Удалено из коллекции");
                    } else openTitle(title, image);
                }).show());
        card.setOnClickListener(v -> { Ui.tap(v); openTitle(title, image); });
        return card;
    }

    private List<Title> sortForHome(List<Title> source) {
        List<Title> out = new ArrayList<>(source == null ? Collections.emptyList() : source);
        out.sort((a, b) -> Double.compare(b.rating, a.rating));
        return out;
    }

    private List<Title> filterTitles(List<Title> source, String category) {
        return CatalogFilter.filter(source, category, "", "", "rating");
    }

    private boolean categoryMatches(Title item, String category) {
        return CatalogFilter.matchesCategory(item, category);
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

    private void addSection(LinearLayout body, String title, String action, List<Title> items,
                            boolean continueWatching) {
        addSection(body, title, action, items, continueWatching, "all");
    }

    private void addSection(LinearLayout body, String title, String action, List<Title> items,
                            boolean continueWatching, String catalogCategory) {
        if (items == null || items.isEmpty()) return;
        LinearLayout header = Ui.row(this);
        TextView section = Ui.sectionTitle(this, title);
        header.addView(section);
        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        TextView seeAll = Ui.text(this, action + "  ›", 11, Ui.BLUE, true);
        seeAll.setPadding(Ui.dp(this, 6), Ui.dp(this, 14), 0, Ui.dp(this, 10));
        seeAll.setOnClickListener(v -> {
            categoryFilter = catalogCategory == null ? "all" : catalogCategory;
            genreFilter = "";
            catalogSearchQuery = "";
            searchResults = null;
            if (selectedTab == TAB_CATALOG) {
                renderCatalog();
                refreshCatalogue(categoryFilter, false);
            } else {
                setTab(TAB_CATALOG);
            }
        });
        header.addView(seeAll);
        body.addView(header);

        HorizontalScrollView horizontal = new HorizontalScrollView(this);
        horizontal.setHorizontalScrollBarEnabled(false);
        horizontal.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout row = Ui.row(this);
        for (int i = 0; i < Math.min(items.size(), 12); i++) {
            Title item = items.get(i);
            int width = Ui.dimen(this, R.dimen.rail_card_width);
            View card = createTitleCard(item, continueWatching, width);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, -2);
            lp.rightMargin = Ui.dp(this, 9);
            row.addView(card, lp);
        }
        horizontal.addView(row, new HorizontalScrollView.LayoutParams(-2, -2));
        body.addView(horizontal);
    }

    private View createTitleCard(Title title, boolean continueWatching, int widthDp) {
        View card = LayoutInflater.from(this).inflate(R.layout.item_title, null, false);
        ImageView poster = card.findViewById(R.id.card_poster);
        poster.setBackgroundResource(R.drawable.bg_poster_placeholder);
        poster.setTransitionName("poster:" + title.stableKey());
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
        card.setOnClickListener(v -> { Ui.tap(v); openTitle(title, poster); });
        return card;
    }

    private void renderCatalog() { renderCatalog(catalogSearchQuery); }

    private void renderCatalog(String initialQuery) {
        catalogSearchQuery = initialQuery == null ? "" : initialQuery;
        View root = LayoutInflater.from(this).inflate(R.layout.screen_catalog, screenContainer, false);
        EditText input = root.findViewById(R.id.catalog_search);
        searchInput = input;
        input.setText(catalogSearchQuery);
        LinearLayout chips = root.findViewById(R.id.catalog_filters);
        String[][] filters = {{"all", "Все"}, {"dorama", "Дорамы"}, {"anime", "Аниме"}, {"series", "Сериалы"}, {"film", "Фильмы"}};
        for (String[] filter : filters) {
            TextView chip = Ui.chip(this, filter[1], categoryFilter.equals(filter[0]));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.rightMargin = Ui.dp(this, 8);
            chip.setOnClickListener(v -> {
                Ui.tap(v);
                categoryFilter = filter[0];
                genreFilter = "";
                String q = input.getText().toString().trim();
                renderCatalog(q);
                if (q.isEmpty()) refreshCatalogue(categoryFilter, false); else searchRemote(q, categoryFilter);
            });
            chips.addView(chip, cp);
        }
        LinearLayout sortRow = root.findViewById(R.id.catalog_sorts);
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
                if (q.isEmpty()) refreshCatalogue(categoryFilter, false); else searchRemote(q, categoryFilter);
            });
            sortRow.addView(chip, lp);
        }
        catalogGenreScroll = root.findViewById(R.id.catalog_genre_scroll);
        catalogGenres = root.findViewById(R.id.catalog_genres);
        renderGenreFilters();
        catalogStatus = root.findViewById(R.id.catalog_status);
        catalogLoadingView = root.findViewById(R.id.catalog_loading);
        catalogGrid = root.findViewById(R.id.catalog_grid);
        catalogEmpty = root.findViewById(R.id.catalog_empty);
        catalogAdapter = new TitleAdapter(this::openTitle, false);
        catalogGrid.setAdapter(catalogAdapter);
        catalogGrid.setHasFixedSize(true);
        catalogGrid.setItemAnimator(new DefaultItemAnimator());
        configureGrid(catalogGrid);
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
                    searchResults = null;
                    catalogLoading = false;
                    populateCatalog(query);
                    return;
                }
                searchResults = null;
                catalogLoading = true;
                populateCatalog(query);
                pendingSearch = () -> searchRemote(query, categoryFilter);
                main.postDelayed(pendingSearch, 450);
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        Ui.swap(screenContainer, root);
    }

    private void renderGenreFilters() {
        if (catalogGenreScroll == null || catalogGenres == null) return;
        catalogGenres.removeAllViews();
        List<Title> source = catalog;
        if (searchResults != null && !searchResults.isEmpty()) source = DirectApis.mergeTitles(catalog, searchResults);
        List<String> genres = CatalogFilter.genres(source, categoryFilter);
        if (genres.isEmpty()) {
            genreFilter = "";
            catalogGenreScroll.setVisibility(View.GONE);
            return;
        }
        catalogGenreScroll.setVisibility(View.VISIBLE);
        if (!genreFilter.isEmpty()) {
            boolean found = false;
            for (String genre : genres) if (genre.equalsIgnoreCase(genreFilter)) { found = true; break; }
            if (!found) genreFilter = "";
        }
        addGenreChip("Все жанры", "");
        int shown = 0;
        for (String genre : genres) {
            if (shown++ >= 14 && !genre.equalsIgnoreCase(genreFilter)) continue;
            addGenreChip(genre, genre);
        }
    }

    private void addGenreChip(String label, String value) {
        TextView chip = Ui.chip(this, label, genreFilter.equalsIgnoreCase(value));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.dp(this, 7);
        chip.setOnClickListener(v -> {
            Ui.tap(v);
            genreFilter = genreFilter.equalsIgnoreCase(value) ? "" : value;
            String query = searchInput == null ? catalogSearchQuery : searchInput.getText().toString().trim();
            renderCatalog(query);
            if (query.length() >= 2) searchRemote(query, categoryFilter);
            else refreshCatalogue(categoryFilter, false);
        });
        catalogGenres.addView(chip, lp);
    }

    private void configureGrid(RecyclerView grid) {
        int available = grid.getWidth() > 0 ? grid.getWidth() : getResources().getDisplayMetrics().widthPixels - Ui.dimen(this, R.dimen.screen_padding) * 2;
        int columns = Ui.gridColumns(this, available, 2, getResources().getInteger(R.integer.catalog_max_columns), R.dimen.grid_min_width);
        if (grid.getLayoutManager() instanceof GridLayoutManager) ((GridLayoutManager) grid.getLayoutManager()).setSpanCount(columns);
        else grid.setLayoutManager(new GridLayoutManager(this, columns));
        if (grid.getItemDecorationCount() == 0) {
            grid.addItemDecoration(new GridSpacing(Ui.dimen(this, R.dimen.grid_gap)));
            grid.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if (right - left != oldRight - oldLeft) configureGrid(grid);
            });
        }
    }

    private void populateCatalog(String query) {
        if (catalogGrid == null || catalogEmpty == null || catalogStatus == null || catalogAdapter == null) return;
        String q = query == null ? "" : query.trim();
        List<Title> filtered;
        if (!q.isEmpty() && searchResults != null) {
            filtered = CatalogFilter.filter(searchResults, categoryFilter, genreFilter, q, catalogSort);
        } else {
            filtered = filterAndSearch(catalog, categoryFilter, q);
        }
        catalogStatus.setText(catalogLoading ? getString(R.string.catalog_loading) : resultLabel(q, filtered.size()));
        if (catalogLoadingView != null) catalogLoadingView.setVisibility(catalogLoading ? View.VISIBLE : View.GONE);
        catalogAdapter.submitList(new ArrayList<>(filtered));
        catalogEmpty.setVisibility(filtered.isEmpty() && !catalogLoading ? View.VISIBLE : View.GONE);
    }

    private String resultLabel(String query, int count) {
        String label;
        if (query != null && !query.trim().isEmpty()) {
            label = "Найдено по 3 источникам (Kinobox · Collaps · Kodik): " + count;
        } else {
            label = "Подборка · " + count + " тайтлов";
        }
        return genreFilter.isEmpty() ? label : label + " · " + genreFilter;
    }

    private int countFiltered(List<Title> list, String category) {
        int count = 0;
        for (Title item : list) if (categoryMatches(item, category)) count++;
        return count;
    }

    private List<Title> filterAndSearch(List<Title> source, String category, String query) {
        return CatalogFilter.filter(source, category, genreFilter, query, catalogSort);
    }

    private void renderClips() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        if (catalog.isEmpty()) {
            TextView empty = Ui.text(this, "Кадры появятся после загрузки каталога", 14, Ui.SECONDARY, false);
            empty.setGravity(Gravity.CENTER);
            root.addView(empty, new FrameLayout.LayoutParams(-1, -1));
            Ui.swap(screenContainer, root);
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
        next.setOnClickListener(v -> { selectedClipIndex = (selectedClipIndex + 1) % items.size(); renderClips(); });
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
        Ui.swap(screenContainer, root);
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
            runIo(() -> {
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
        runIo(() -> {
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
        ScrollView scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = Ui.column(this);
        body.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 26));
        scroll.addView(body);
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
        Ui.swap(screenContainer, scroll);
    }

    private void renderDownloads() {
        View root = LayoutInflater.from(this).inflate(R.layout.screen_downloads, screenContainer, false);
        downloadsList = root.findViewById(R.id.downloads_list);
        downloadsEmpty = root.findViewById(R.id.downloads_empty);
        downloadAdapter = new DownloadAdapter(new DownloadAdapter.Actions() {
            @Override public void open(Download download) {
                Title title = DownloadCenter.savedTitleModel(download);
                openPlayer(title, download.request.uri.toString(), DownloadCenter.savedSeason(download), DownloadCenter.savedEpisode(download), title.title, DownloadCenter.savedMime(download));
            }
            @Override public void toggle(Download download) { DownloadCenter.toggle(MainActivity.this, download); }
            @Override public void remove(Download download) { DownloadCenter.remove(MainActivity.this, download.request.id); }
        });
        downloadsList.setLayoutManager(new LinearLayoutManager(this));
        downloadsList.setAdapter(downloadAdapter);
        downloadsList.setItemAnimator(new DefaultItemAnimator());
        if (!downloadListenerRegistered) {
            downloadListenerRegistered = true;
            runIo(() -> {
                try {
                    DownloadManager manager = DownloadCenter.manager(getApplicationContext());
                    List<Download> initial = DownloadCenter.all(getApplicationContext());
                    main.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        downloadManager = manager;
                        manager.addListener(downloadListener);
                        for (Download download : initial) downloadItems.put(download.request.id, download);
                        if (selectedTab == TAB_DOWNLOADS) updateDownloads();
                    });
                } catch (Exception ignored) {
                    main.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        downloadListenerRegistered = false;
                        if (selectedTab == TAB_DOWNLOADS) Ui.toast(this, "Не удалось открыть список загрузок");
                    });
                }
            });
        }
        updateDownloads();
        Ui.swap(screenContainer, root);
    }

    private void updateDownloads() {
        if (downloadAdapter == null || downloadsEmpty == null) return;
        List<Download> items = new ArrayList<>(downloadItems.values());
        items.sort((a, b) -> Long.compare(b.startTimeMs, a.startTimeMs));
        downloadAdapter.submitList(items);
        downloadsEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void renderProfile() {
        ScrollView scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = Ui.column(this);
        body.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 28));
        scroll.addView(body);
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

        body.addView(Ui.sectionTitle(this, "Источники и плеер"));
        addSettingsRow(body, "Балансер по умолчанию",
                DirectApis.balancerLabel(UserStore.preferredBalancer(this)) + " · выбор основного плеера",
                this::showBalancerPicker);
        addSettingsRow(body, "Источники видео", "Проверить Collaps, Kinobox, Alloha, Kodik, TVMaze", this::showSourceHealth);
        addSettingsRow(body, "Обновить каталог", "Загрузить свежие тайтлы из Collaps и Kodik", () -> {
            refreshCatalogue("all", true);
            refreshRemoteLibrary();
        });
        addSettingsRow(body, "Загрузки", "Офлайн-видео на устройстве", () -> setTab(TAB_DOWNLOADS));

        body.addView(Ui.sectionTitle(this, "Аккаунт и свой сервер (опционально)"));
        addSettingsRow(body, "Аккаунт", UserStore.apiUsername(this).isEmpty()
                ? "Войти или создать аккаунт на своём сайте" : "@" + UserStore.apiUsername(this) + " · управление входом", this::showAuthOptions);
        addSettingsRow(body, "Подключить сайт", UserStore.apiBase(this).trim().isEmpty()
                ? "Необязательно · все 3 API уже встроены" : UserStore.apiBase(this), this::showApiSettings);
        addSettingsRow(body, "Очистить историю", "Удалить отметки просмотра", () -> new MaterialAlertDialogBuilder(this)
                .setTitle("Очистить историю просмотра?")
                .setMessage("Избранное и загрузки останутся на устройстве.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Очистить", (dialog, which) -> {
                    UserStore.clearHistory(this);
                    if (!UserStore.apiBase(this).isEmpty()) runIo(() -> {
                        try { SiteApiClient.clearRemoteHistory(this); } catch (Exception ignored) { }
                    });
                    renderProfile();
                }).show());
        body.addView(Ui.sectionTitle(this, "О TSUYU"));
        TextView about = Ui.text(this, "Нативное Android-приложение на Java и XML · Media3 1.11.1. Встроен полный прямой API всех трёх сайтов: Kinobox/PlayCDN (Veoveo, Alloha, Turbo, Collaps, зеркало kinogram.best), Collaps API (bhcesh.me, зеркало atomics.ws) + Alloha API, Kodik API + kodik-add.com и TVMaze/IMDb для сезонов и серий.", 12, Ui.SECONDARY, false);
        about.setLineSpacing(Ui.dp(this, 3), 1f);
        about.setPadding(Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14));
        about.setBackground(Ui.shape(Ui.SURFACE, 10, this));
        body.addView(about);
        TextView version = Ui.text(this, "Версия " + BuildConfig.VERSION_NAME + " · package ru.kwmwslsls.tsuyu", 10, Ui.MUTED, false);
        version.setGravity(Gravity.CENTER);
        version.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 6));
        body.addView(version);
        Ui.swap(screenContainer, scroll);
    }

    private void refreshApiProfile(boolean showToast) {
        if (UserStore.apiBase(this).isEmpty()) return;
        runIo(() -> {
            JSONObject response = null;
            try { response = SiteApiClient.authMe(this); } catch (Exception ignored) { }
            JSONObject result = response;
            main.post(() -> {
                if (!alive() || result == null) return;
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
            new MaterialAlertDialogBuilder(this).setTitle("Сначала подключите сайт")
                    .setMessage("Войдите через API-сервер, указанный в настройках профиля.")
                    .setNegativeButton("Позже", null)
                    .setPositiveButton("Настроить API", (dialog, which) -> showApiSettings()).show();
            return;
        }
        if (UserStore.apiUsername(this).isEmpty()) {
            showLoginDialog();
            return;
        }
        new MaterialAlertDialogBuilder(this)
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
        new MaterialAlertDialogBuilder(this).setTitle("Войти")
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
        new MaterialAlertDialogBuilder(this).setTitle("Создать аккаунт")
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
        runIo(() -> {
            JSONObject response = null;
            String error = "Не удалось войти";
            try { response = SiteApiClient.login(this, login, password); }
            catch (Exception e) { if (e.getMessage() != null) error = e.getMessage(); }
            JSONObject result = response;
            String message = error;
            main.post(() -> {
                if (!alive()) return;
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
        runIo(() -> {
            JSONObject response = null;
            String error = "Не удалось создать аккаунт";
            try { response = SiteApiClient.register(this, username, email, displayName.isEmpty() ? username : displayName, password); }
            catch (Exception e) { if (e.getMessage() != null) error = e.getMessage(); }
            JSONObject result = response;
            String message = error;
            main.post(() -> {
                if (!alive()) return;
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
        runIo(() -> {
            boolean ok = false;
            try { SiteApiClient.logout(this); ok = true; } catch (Exception ignored) { }
            boolean result = ok;
            main.post(() -> {
                if (!alive()) return;
                UserStore.clearApiUser(this);
                renderProfile();
                Ui.toast(this, result ? "Вы вышли из аккаунта" : "Локальный профиль обновлён");
            });
        });
    }

    private void showBalancerPicker() {
        if (!alive()) return;
        String[] keys = {"auto", "collaps", "veoveo", "kodik", "alloha", "turbo"};
        String[] labels = {
                "Авто (умный — по региону и жанру)",
                "Collaps HD (лучшее для РФ/СНГ)",
                "Veoveo (работает глобально)",
                "Kodik (дорамы, аниме, глобально)",
                "Alloha (резерв и озвучки)",
                "Turbo (быстрый резерв)"
        };
        String current = UserStore.preferredBalancer(this);
        int checked = 0;
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(current)) { checked = i; break; }
        new MaterialAlertDialogBuilder(this)
                .setTitle("Балансер по умолчанию")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    UserStore.setPreferredBalancer(this, keys[which]);
                    Ui.toast(this, "Выбран: " + DirectApis.balancerLabel(keys[which]));
                    dialog.dismiss();
                    if (selectedTab == TAB_PROFILE) renderProfile();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void showSourceHealth() {
        Ui.toast(this, "Проверяем все источники…");
        runIo(() -> {
            List<DirectApis.HealthItem> direct = DirectApis.checkSourcesHealth();
            JSONObject siteHealth = null;
            if (!UserStore.apiBase(this).trim().isEmpty()) {
                try { siteHealth = SiteApiClient.sourceHealth(this); } catch (Exception ignored) { }
            }
            JSONObject extra = siteHealth;
            main.post(() -> {
                if (!alive()) return;
                StringBuilder text = new StringBuilder();
                for (DirectApis.HealthItem item : direct) {
                    if (text.length() > 0) text.append("\n\n");
                    String badge = "online".equals(item.status) ? "ONLINE"
                            : "geo".equals(item.status) ? "РФ/СНГ"
                            : "redirect".equals(item.status) ? "РЕДИРЕКТ" : "ОФЛАЙН";
                    text.append(item.name).append(" · ").append(badge);
                    if (item.latencyMs > 0) text.append(" · ").append(item.latencyMs).append(" мс");
                    text.append("\n").append(item.role).append(" — ").append(item.note);
                }
                if (extra != null) {
                    JSONArray sources = extra.optJSONArray("sources");
                    if (sources != null && sources.length() > 0) {
                        text.append("\n\n— Ваш сервер (").append(UserStore.apiBase(this)).append(") —");
                        for (int i = 0; i < sources.length(); i++) {
                            JSONObject source = sources.optJSONObject(i);
                            if (source == null) continue;
                            text.append("\n").append(source.optString("name", source.optString("id", "Источник")))
                                    .append(" · ").append(source.optString("status", "unknown"))
                                    .append(" · ").append(source.optInt("latencyMs", 0)).append(" мс");
                        }
                    }
                }
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Источники видео (3 сайта)")
                        .setMessage(text.length() == 0 ? "Нет ответа от серверов." : text.toString())
                        .setPositiveButton("ОК", null)
                        .show();
            });
        });
    }

    private void addSettingsRow(LinearLayout parent, String title, String subtitle, Runnable action) {
        LinearLayout row = Ui.row(this);
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 13), Ui.dp(this, 12), Ui.dp(this, 13));
        row.setBackground(Ui.strokeShape(Ui.SURFACE, 10, Ui.LINE, this));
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
        TextView help = Ui.text(this, "Прямые API всех трёх сайтов (Kinobox/PlayCDN, Collaps, Alloha, Kodik, TVMaze) уже встроены и работают автоматически. Укажите HTTPS-адрес своего развернутого сайта только если нужны облачные аккаунты, комментарии и комнаты просмотра.", 12, Ui.SECONDARY, false);
        help.setLineSpacing(Ui.dp(this, 2), 1f);
        box.addView(help);
        LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(-1, -2);
        editLp.topMargin = Ui.dp(this, 12);
        box.addView(input, editLp);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 4), Ui.dp(this, 20), 0);
        new MaterialAlertDialogBuilder(this)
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
        RecyclerView grid = new RecyclerView(this);
        grid.setClipToPadding(false);
        grid.setOverScrollMode(View.OVER_SCROLL_NEVER);
        grid.setNestedScrollingEnabled(false);
        grid.setItemAnimator(new DefaultItemAnimator());
        TitleAdapter adapter = new TitleAdapter(this::openTitle, false);
        grid.setAdapter(adapter);
        adapter.submitList(new ArrayList<>(items));
        configureGrid(grid);
        parent.addView(grid, new LinearLayout.LayoutParams(-1, -2));
    }

    private void openTitle(Title title) { openTitle(title, null); }

    private void openTitle(Title title, View shared) {
        Ui.tap(screenContainer);
        Intent intent = new Intent(this, DetailActivity.class);
        Title.putExtra(intent, DetailActivity.EXTRA_TITLE, title);
        if (shared != null && Ui.motionEnabled(this) && shared.isAttachedToWindow()) {
            try {
                String name = "poster:" + title.stableKey();
                shared.setTransitionName(name);
                intent.putExtra(DetailActivity.EXTRA_TRANSITION, name);
                startActivity(intent, ActivityOptions.makeSceneTransitionAnimation(this, shared, name).toBundle());
                return;
            } catch (Exception ignored) { }
        }
        startActivity(intent);
    }

    private void openPlayer(Title title, String url, int season, int episode, String episodeTitle, String mime) {
        Intent intent = new Intent(this, PlayerActivity.class);
        Title.putExtra(intent, PlayerActivity.EXTRA_TITLE, title);
        intent.putExtra(PlayerActivity.EXTRA_URL, url == null ? "" : url);
        intent.putExtra(PlayerActivity.EXTRA_MIME, mime == null ? "" : mime);
        intent.putExtra(PlayerActivity.EXTRA_SEASON, season);
        intent.putExtra(PlayerActivity.EXTRA_EPISODE, episode);
        intent.putExtra(PlayerActivity.EXTRA_EPISODE_TITLE, episodeTitle == null ? "" : episodeTitle);
        intent.putExtra(PlayerActivity.EXTRA_OFFLINE, true);
        startActivity(intent);
    }
}
