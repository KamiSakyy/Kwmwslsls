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

import androidx.media3.exoplayer.offline.Download;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int TAB_HOME = 0;
    private static final int TAB_CATALOG = 1;
    private static final int TAB_COLLECTION = 2;
    private static final int TAB_DOWNLOADS = 3;
    private static final int TAB_PROFILE = 4;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final List<Title> local = new ArrayList<>();
    private List<Title> catalog = new ArrayList<>();
    private LinearLayout bottomNav;
    private FrameLayout screenContainer;
    private ImageButton searchButton;
    private ImageButton settingsButton;
    private int selectedTab = TAB_HOME;
    private String categoryFilter = "all";
    private long catalogueGeneration;
    private long searchGeneration;
    private EditText searchInput;
    private Runnable pendingSearch;
    private boolean catalogLoading;
    private GridLayout catalogGrid;
    private TextView catalogStatus;
    private TextView catalogEmpty;
    private String catalogSearchQuery = "";
    private int catalogCardWidth;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        getWindow().getDecorView().setSystemUiVisibility(0);
        if (android.os.Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(true);
        setContentView(R.layout.activity_main);
        screenContainer = findViewById(R.id.screen_container);
        bottomNav = findViewById(R.id.bottom_navigation);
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
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
        if (pendingSearch != null) main.removeCallbacks(pendingSearch);
    }

    private void buildNavigation() {
        bottomNav.removeAllViews();
        String[] labels = {"Главная", "Каталог", "Коллекция", "Загрузки", "Профиль"};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_catalog, R.drawable.ic_heart,
                R.drawable.ic_download, R.drawable.ic_profile};
        for (int i = 0; i < labels.length; i++) {
            final int tab = i;
            View item = LayoutInflater.from(this).inflate(R.layout.item_nav, bottomNav, false);
            ImageView icon = item.findViewById(R.id.nav_icon);
            TextView label = item.findViewById(R.id.nav_label);
            icon.setImageResource(icons[i]);
            label.setText(labels[i]);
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
            item.setBackground(active ? Ui.shape(0x22147FFB, 12, this) : null);
        }
    }

    private void setTab(int tab) {
        selectedTab = tab;
        updateNavigationColors();
        renderCurrentTab();
    }

    private void renderCurrentTab() {
        searchInput = null;
        if (selectedTab != TAB_CATALOG) {
            catalogGrid = null;
            catalogStatus = null;
            catalogEmpty = null;
        }
        if (selectedTab == TAB_HOME) renderHome();
        else if (selectedTab == TAB_CATALOG) renderCatalog();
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
                if (!base.trim().isEmpty()) remote = SiteApiClient.catalog(this, category, null);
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
                if (!UserStore.apiBase(this).trim().isEmpty()) result = SiteApiClient.catalog(this, category, query);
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
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = Ui.column(this);
        body.setPadding(Ui.dp(this, 18), Ui.dp(this, 4), Ui.dp(this, 18), Ui.dp(this, 22));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        TextView eyebrow = Ui.text(this, "ВИДЕО · СЕРИАЛЫ · ДОРАМЫ", 10, Ui.MUTED, true);
        eyebrow.setLetterSpacing(0.08f);
        body.addView(eyebrow);
        LinearLayout forYou = Ui.row(this);
        TextView forYouTitle = Ui.text(this, "Для вас", 24, Ui.WHITE, true);
        forYou.addView(forYouTitle);
        View spacer = new View(this);
        forYou.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        TextView refresh = Ui.text(this, "Обновить", 12, Ui.BLUE, true);
        refresh.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), 0, Ui.dp(this, 9));
        refresh.setOnClickListener(v -> { Ui.tap(v); refreshCatalogue("all", true); });
        forYou.addView(refresh);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(-1, -2);
        titleLp.topMargin = Ui.dp(this, 5);
        body.addView(forYou, titleLp);

        List<Title> visible = sortForHome(catalog);
        if (!visible.isEmpty()) body.addView(buildHero(visible.get(0)));

        List<Title> history = UserStore.history(this);
        if (!history.isEmpty()) {
            addSection(body, "Продолжить просмотр", "История", history, true);
        }
        if (visible.isEmpty()) {
            TextView loading = Ui.text(this, "Загружаем каталог…", 14, Ui.SECONDARY, false);
            loading.setPadding(0, Ui.dp(this, 28), 0, Ui.dp(this, 28));
            body.addView(loading);
        }
        addSection(body, "Популярное сейчас", "Все", visible, false);
        List<Title> dramas = filterTitles(visible, "dorama");
        addSection(body, "Дорамы", "Каталог", dramas.isEmpty() ? visible : dramas, false);
        List<Title> shows = filterTitles(visible, "series");
        addSection(body, "Сериалы и фильмы", "Каталог", shows.isEmpty() ? visible : shows, false);
        if (catalogLoading) {
            TextView status = Ui.text(this, "Синхронизируем с каталогом…", 11, Ui.MUTED, false);
            status.setGravity(Gravity.CENTER);
            status.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 18));
            body.addView(status);
        }
        screenContainer.removeAllViews();
        screenContainer.addView(scroll);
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
        for (int i = 0; i < Math.min(items.size(), 12); i++) {
            Title item = items.get(i);
            View card = createTitleCard(item, continueWatching, 142);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 142), -2);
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
        return card;
    }

    private void renderCatalog() { renderCatalog(""); }

    private void renderCatalog(String initialQuery) {
        catalogSearchQuery = initialQuery == null ? "" : initialQuery;
        ScrollView scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = Ui.column(this);
        body.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 24));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        TextView heading = Ui.text(this, "Каталог", 24, Ui.WHITE, true);
        body.addView(heading);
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
        inputLp.topMargin = Ui.dp(this, 15);
        body.addView(input, inputLp);

        LinearLayout chips = Ui.row(this);
        String[][] filters = {{"all", "Все"}, {"dorama", "Дорамы"}, {"anime", "Аниме"}, {"series", "Сериалы"}, {"film", "Фильмы"}};
        HorizontalScrollView chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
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
        chipLp.topMargin = Ui.dp(this, 12);
        body.addView(chipScroll, chipLp);

        catalogStatus = Ui.text(this, "", 11, Ui.MUTED, false);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(-1, -2);
        statusLp.topMargin = Ui.dp(this, 14);
        body.addView(catalogStatus, statusLp);
        catalogGrid = new GridLayout(this);
        catalogGrid.setColumnCount(2);
        LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(-1, -2);
        gridLp.topMargin = Ui.dp(this, 10);
        body.addView(catalogGrid, gridLp);
        catalogEmpty = Ui.text(this, "", 13, Ui.SECONDARY, false);
        catalogEmpty.setGravity(Gravity.CENTER);
        catalogEmpty.setPadding(Ui.dp(this, 20), Ui.dp(this, 32), Ui.dp(this, 20), Ui.dp(this, 32));
        body.addView(catalogEmpty);
        catalogCardWidth = Math.max(132, (getResources().getDisplayMetrics().widthPixels / (int) getResources().getDisplayMetrics().density - 52) / 2);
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
        screenContainer.removeAllViews();
        screenContainer.addView(scroll);
    }

    private void populateCatalog(String query) {
        if (catalogGrid == null || catalogEmpty == null || catalogStatus == null) return;
        catalogGrid.removeAllViews();
        List<Title> filtered = filterAndSearch(catalog, categoryFilter, query);
        catalogStatus.setText(catalogLoading ? "Ищем в каталоге…" : resultLabel(query));
        for (Title title : filtered) {
            View card = createTitleCard(title, false, catalogCardWidth);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = 0;
            lp.height = -2;
            lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            lp.setMargins(0, 0, Ui.dp(this, 8), Ui.dp(this, 11));
            catalogGrid.addView(card, lp);
        }
        catalogEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
        catalogEmpty.setText(catalogLoading ? "" : "Пока пусто. Измените запрос или подключите API каталога в профиле.");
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
        screenContainer.removeAllViews();
        screenContainer.addView(scroll);
    }

    private void renderDownloads() {
        ScrollView scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = Ui.column(this);
        body.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 26));
        scroll.addView(body);
        body.addView(Ui.text(this, "Загрузки", 24, Ui.WHITE, true));
        TextView note = Ui.text(this, "Офлайн · прямые MP4/HLS/DASH-ссылки от источника", 12, Ui.SECONDARY, false);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(-1, -2);
        noteLp.topMargin = Ui.dp(this, 6);
        body.addView(note, noteLp);
        List<Download> downloads = DownloadCenter.all(this);
        if (downloads.isEmpty()) {
            TextView empty = Ui.text(this, "Здесь будут загруженные серии. Встроенные iframe-плееры не скачиваются; для офлайн-просмотра источник должен отдавать прямой MP4/HLS/DASH-файл или поток.", 13, Ui.SECONDARY, false);
            empty.setPadding(Ui.dp(this, 12), Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 18));
            empty.setBackground(Ui.shape(Ui.SURFACE, 10, this));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(this, 18);
            body.addView(empty, lp);
        } else {
            for (Download download : downloads) {
                LinearLayout card = Ui.row(this);
                card.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12));
                card.setBackground(Ui.strokeShape(Ui.SURFACE, 10, Ui.LINE, this));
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
                remove.setOnClickListener(v -> { DownloadCenter.remove(this, download.request.id); main.postDelayed(this::renderDownloads, 350); });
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
        screenContainer.removeAllViews();
        screenContainer.addView(scroll);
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
        TextView name = Ui.text(this, "Зритель TSUYU", 15, Ui.WHITE, true);
        TextView stats = Ui.text(this, UserStore.favorites(this).size() + " в коллекции  ·  " + UserStore.history(this).size() + " в истории", 11, Ui.SECONDARY, false);
        info.addView(name);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = Ui.dp(this, 5);
        info.addView(stats, slp);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, -2, 1);
        ilp.leftMargin = Ui.dp(this, 12);
        profile.addView(info, ilp);
        body.addView(profile);

        body.addView(Ui.sectionTitle(this, "Настройки"));
        addSettingsRow(body, "Подключить сайт", UserStore.apiBase(this).trim().isEmpty() ? "API-сервер не задан" : UserStore.apiBase(this), this::showApiSettings);
        addSettingsRow(body, "Обновить каталог", "Синхронизация источников", () -> refreshCatalogue(categoryFilter, true));
        addSettingsRow(body, "Очистить историю", "Удалить локальные отметки просмотра", () -> new AlertDialog.Builder(this)
                .setTitle("Очистить историю просмотра?")
                .setMessage("Избранное и загрузки останутся на устройстве.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Очистить", (dialog, which) -> { UserStore.clearHistory(this); renderProfile(); })
                .show());
        body.addView(Ui.sectionTitle(this, "О TSUYU"));
        TextView about = Ui.text(this, "Нативное Android-приложение на Java и XML · ExoPlayer / Media3 1.11.1 · сборка release с R8 и удалением неиспользуемых ресурсов. Интерфейс следует принципу «контент прежде всего»: плотные карточки, спокойная тёмная тема и элементы управления, которые не мешают просмотру.", 12, Ui.SECONDARY, false);
        about.setLineSpacing(Ui.dp(this, 3), 1f);
        about.setPadding(Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14));
        about.setBackground(Ui.shape(Ui.SURFACE, 10, this));
        body.addView(about);
        TextView version = Ui.text(this, "Версия " + BuildConfig.VERSION_NAME + " · package ru.kwmwslsls.tsuyu", 10, Ui.MUTED, false);
        version.setGravity(Gravity.CENTER);
        version.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 6));
        body.addView(version);
        screenContainer.removeAllViews();
        screenContainer.addView(scroll);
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
        TextView help = Ui.text(this, "Необязательно. Укажите HTTPS-адрес развернутого сайта из комплекта. Поддерживаются /api/catalog, /api/catalog/search или /api/search.", 12, Ui.SECONDARY, false);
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
        grid.setColumnCount(2);
        int width = Math.max(132, (getResources().getDisplayMetrics().widthPixels / (int) getResources().getDisplayMetrics().density - 52) / 2);
        for (Title title : items) {
            View card = createTitleCard(title, false, width);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = 0;
            lp.height = -2;
            lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            lp.setMargins(0, 0, Ui.dp(this, 8), Ui.dp(this, 11));
            grid.addView(card, lp);
        }
        parent.addView(grid);
    }

    private void openTitle(Title title) {
        Ui.tap(screenContainer);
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
