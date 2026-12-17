package com.tsuyu.line;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.PointF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.StaggeredGridLayoutManager;
import com.google.android.material.tabs.TabLayout;
import com.tsuyu.line.databinding.ActivityArtsBinding;
import com.tsuyu.line.databinding.ItemArtCardBinding;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

public class A6 extends FragmentActivity {
    private static final String[] TABS = {"Для вас", "Популярное", "Новинки", "Избранное"};
    private static final ArrayList<FramesEngine.FrameItem> sCachedFrames = new ArrayList<>();
    private static int sCachedMode = FramesEngine.MODE_FOR_YOU;

    private ActivityArtsBinding vb;
    private TsuyuChrome.NavController navCtrl;
    private StaggeredGridLayoutManager gridLm;
    private ArtsAdapter adapter;
    private ZoomImageView viewerImage;
    private final ArrayList<FramesEngine.FrameItem> items = new ArrayList<>();
    private final HashSet<String> seenUrls = new HashSet<>();
    private final HashSet<String> seenCanons = new HashSet<>();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean isLoading = false;
    private boolean hasMore = true;
    private boolean destroyed = false;
    private boolean searchOpen = false;
    private boolean viewerUiVisible = true;
    private int activeMode = FramesEngine.MODE_FOR_YOU;
    private int loadGen = 0;
    private Anime filterAnime = null;
    private FramesEngine.FrameItem activeViewerItem = null;
    private Runnable suggestTask;
    private Runnable loadingWatchdog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!Ui.allow(this)) return;
        Ui.refreshTheme(this);
        TsuyuMotion.applyEdgeToEdge(this);
        vb = ActivityArtsBinding.inflate(getLayoutInflater());
        setContentView(vb.getRoot());

        TsuyuMotion.applySurfaceTheme(this, vb.artsWallpaper, vb.artsWallpaperTint, vb.artsShell);
        TsuyuMotion.applySystemInsetsPadding(vb.artsShell, true, true, true, false);
        TsuyuMotion.applySystemInsetsPadding(vb.bottomNav.getRoot(), false, false, false, true);
        TsuyuMotion.applySystemInsetsPadding(vb.navRail.getRoot(), false, false, false, true);
        setupViewerInsets();
        ViewCompat.requestApplyInsets(vb.artsRoot);
        TsuyuMotion.installBackBridge(this);

        navCtrl = new TsuyuChrome.NavController(vb.bottomNav, vb.navRail, idx -> {
            if (idx == TsuyuChrome.NAV_ARTS) {
                if (filterAnime != null) {
                    clearAnimeFilter();
                } else {
                    vb.artsRecycler.smoothScrollToPosition(0);
                }
                return;
            }
            TsuyuChrome.navigateFromSecondary(this, idx);
        });
        navCtrl.syncMode(this);

        setupHeaderAndTabs();
        setupGrid();
        setupViewer();
        applyTheme();
        TsuyuTheme.applyCustomFont(vb.getRoot());

        activeMode = sCachedMode;
        FramesEngine.get().setFeedMode(activeMode);
        TabLayout.Tab startTab = vb.artsTabs.getTabAt(activeMode);
        if (startTab != null) startTab.select();

        if (!sCachedFrames.isEmpty()) {
            replaceItems(new ArrayList<>(sCachedFrames));
            hideState();
            if (items.size() < 12) loadMore();
        } else {
            showLoading("Подбираем кадры…", "Собираем лучшие моменты по вашему вкусу");
            loadMore();
        }
    }

    private void setupViewerInsets() {
        final int topBase = vb.artsViewerTop.getPaddingTop();
        final int botBase = vb.artsViewerBottom.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(vb.artsViewer, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            vb.artsViewerTop.setPadding(
                    vb.artsViewerTop.getPaddingLeft(), topBase + bars.top,
                    vb.artsViewerTop.getPaddingRight(), vb.artsViewerTop.getPaddingBottom());
            vb.artsViewerBottom.setPadding(
                    vb.artsViewerBottom.getPaddingLeft(), vb.artsViewerBottom.getPaddingTop(),
                    vb.artsViewerBottom.getPaddingRight(), botBase + bars.bottom);
            return insets;
        });
    }

    private void setupHeaderAndTabs() {
        vb.artsTitle.setTypeface(Ui.typeface(this, true));
        TsuyuMotion.ripplePress(vb.artsBack);
        TsuyuMotion.ripplePress(vb.artsShuffle);
        TsuyuMotion.ripplePress(vb.artsSearchBtn);
        vb.artsBack.setOnClickListener(v -> clearAnimeFilter());
        vb.artsShuffle.setOnClickListener(v -> {
            TsuyuMotion.springPop(v, 0.85f);
            if (filterAnime != null) {
                loadForAnime(filterAnime);
            } else {
                YoruBrain.bumpSessionSalt();
                resetAndReload();
            }
        });
        vb.artsSearchBtn.setOnClickListener(v -> setSearchOpen(true));
        vb.artsSearchBack.setOnClickListener(v -> setSearchOpen(false));
        vb.artsSearchClear.setOnClickListener(v -> {
            vb.artsSearchInput.setText("");
            vb.artsSuggestionsList.removeAllViews();
        });
        vb.artsSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = s == null ? "" : s.toString().trim();
                vb.artsSearchClear.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                if (suggestTask != null) handler.removeCallbacks(suggestTask);
                if (q.length() < 2) {
                    renderLocalSuggestions(q);
                    return;
                }
                renderLocalSuggestions(q);
                suggestTask = () -> FramesEngine.get().searchTitles(q, new FramesEngine.Callback<List<Anime>>() {
                    @Override public void onSuccess(List<Anime> data) {
                        if (destroyed || !searchOpen) return;
                        String cur = vb.artsSearchInput.getText() == null ? "" : vb.artsSearchInput.getText().toString().trim();
                        if (!cur.equals(q)) return;
                        renderSuggestions(TsuyuTheme.uniqueAnime(data));
                    }
                    @Override public void onError(String msg) {}
                });
                handler.postDelayed(suggestTask, 260L);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        vb.artsSearchInput.setOnEditorActionListener((tv, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                String q = vb.artsSearchInput.getText() == null ? "" : vb.artsSearchInput.getText().toString().trim();
                if (!q.isEmpty()) searchByText(q);
                return true;
            }
            return false;
        });

        for (String label : TABS) {
            vb.artsTabs.addTab(vb.artsTabs.newTab().setText(label));
        }
        vb.artsTabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                if (tab == null) return;
                int pos = tab.getPosition();
                if (pos == activeMode && filterAnime == null) return;
                TsuyuMotion.hapticTick(vb.artsTabs);
                activeMode = pos;
                filterAnime = null;
                updateHeaderMode();
                FramesEngine.get().setFeedMode(activeMode);
                resetAndReload();
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {
                vb.artsRecycler.smoothScrollToPosition(0);
            }
        });
        vb.artsStateBtn.setOnClickListener(v -> {
            if (filterAnime != null) loadForAnime(filterAnime);
            else resetAndReload();
        });
    }

    private int calcSpan() {
        int sw = getResources().getConfiguration().screenWidthDp;
        if (sw >= 840) return 4;
        if (sw >= 600) return 3;
        return 2;
    }

    private void setupGrid() {
        gridLm = new StaggeredGridLayoutManager(calcSpan(), StaggeredGridLayoutManager.VERTICAL);
        gridLm.setGapStrategy(StaggeredGridLayoutManager.GAP_HANDLING_NONE);
        adapter = new ArtsAdapter();
        vb.artsRecycler.setLayoutManager(gridLm);
        vb.artsRecycler.setItemAnimator(null);
        vb.artsRecycler.setHasFixedSize(false);
        vb.artsRecycler.setAdapter(adapter);
        vb.artsRecycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (navCtrl != null && Math.abs(dy) > 8) {
                    navCtrl.setHiddenByScroll(dy > 0);
                }
                if (dy > 0 && !isLoading && hasMore && filterAnime == null) {
                    int[] last = gridLm.findLastVisibleItemPositions(null);
                    int maxLast = 0;
                    for (int p : last) if (p > maxLast) maxLast = p;
                    if (maxLast >= items.size() - 8) {
                        loadMore();
                    }
                }
            }
        });
        vb.artsSwipe.setOnRefreshListener(() -> {
            if (filterAnime != null) {
                loadForAnime(filterAnime);
            } else {
                YoruBrain.bumpSessionSalt();
                resetAndReload();
            }
        });
    }

    private void setupViewer() {
        viewerImage = new ZoomImageView(this);
        viewerImage.setScaleType(ImageView.ScaleType.MATRIX);
        viewerImage.setOnSingleTap(() -> toggleViewerUi());
        vb.artsViewerImgHost.addView(viewerImage, new FrameLayout.LayoutParams(-1, -1));

        vb.artsViewerTop.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xd9000000, 0x00000000}));
        vb.artsViewerBottom.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0xe8000000}));
        vb.artsViewerTitle.setTypeface(Ui.typeface(this, true));

        vb.artsViewerClose.setOnClickListener(v -> closeViewer());
        vb.artsViewerAll.setOnClickListener(v -> {
            FramesEngine.FrameItem cur = activeViewerItem;
            closeViewer();
            if (cur != null && cur.anime != null) selectAnimeFilter(cur.anime);
        });
        vb.artsViewerShare.setOnClickListener(v -> {
            if (activeViewerItem != null) shareFrame(activeViewerItem);
        });
        vb.artsViewerWatch.setOnClickListener(v -> {
            if (activeViewerItem != null && activeViewerItem.anime != null) {
                Ui.openDetails(this, activeViewerItem.anime);
            }
        });
        vb.artsViewerSave.setOnClickListener(v -> {
            if (activeViewerItem != null) saveFrame(activeViewerItem);
        });
        vb.artsViewerInfo.setOnClickListener(v -> {
            if (activeViewerItem != null && activeViewerItem.anime != null) {
                Ui.openDetails(this, activeViewerItem.anime);
            }
        });
    }

    private void applyTheme() {
        int accent = TsuyuTheme.accent();
        int card = TsuyuTheme.cardColor();
        int line = TsuyuTheme.lineColor();
        boolean wp = ThemeManager.hasCustomWallpaper(this);
        vb.artsHeader.setBackgroundColor(wp ? Color.TRANSPARENT : TsuyuTheme.bgColor());
        vb.artsSuggestionsScroll.setBackgroundColor(TsuyuTheme.bgColor());
        vb.artsBack.setBackground(TsuyuTheme.box(this, card, line, 19f, 0.8f));
        vb.artsShuffle.setBackground(TsuyuTheme.box(this, card, line, 19f, 0.8f));
        vb.artsSearchBtn.setBackground(TsuyuTheme.box(this, card, line, 19f, 0.8f));
        vb.artsSearchRow.setBackground(TsuyuTheme.box(this, card, line, 14f, 0.9f));
        TsuyuMotion.styleTabLayout(vb.artsTabs, accent, false);
        vb.artsSwipe.setColorSchemeColors(accent);
        vb.artsSwipe.setProgressBackgroundColorSchemeColor(TsuyuTheme.surfaceColor());
        vb.artsSpinner.setIndicatorColor(accent);
        TsuyuMotion.applyButtonRadius(vb.artsStateBtn, this, 14f);
        vb.artsStateBtn.setBackgroundTintList(ColorStateList.valueOf(accent));
        vb.artsStateBtn.setTextColor(TsuyuTheme.onAccent(accent));

        vb.artsViewerClose.setBackground(TsuyuTheme.box(this, 0x8012161e, 0x33ffffff, 20f, 0.8f));
        vb.artsViewerShare.setBackground(TsuyuTheme.box(this, 0x8012161e, 0x33ffffff, 20f, 0.8f));
        vb.artsViewerAll.setBackground(TsuyuTheme.box(this, 0x8012161e, 0x33ffffff, 18f, 0.8f));
        TsuyuMotion.applyButtonRadius(vb.artsViewerWatch, this, 14f);
        TsuyuMotion.applyButtonRadius(vb.artsViewerSave, this, 14f);
        TsuyuMotion.applyButtonRadius(vb.artsViewerInfo, this, 14f);
        vb.artsViewerWatch.setBackgroundTintList(ColorStateList.valueOf(accent));
        vb.artsViewerWatch.setTextColor(TsuyuTheme.onAccent(accent));

        if (navCtrl != null) {
            navCtrl.syncMode(this);
            navCtrl.update(TsuyuChrome.NAV_ARTS, TsuyuTheme.unreadAlertsCount() > 0);
        }
        int bottomPad = (navCtrl != null && navCtrl.isRailMode()) ? Ui.dp(this, 24) : Ui.dp(this, 96);
        vb.artsRecycler.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), bottomPad);
    }

    private void updateHeaderMode() {
        if (filterAnime != null) {
            vb.artsBack.setVisibility(View.VISIBLE);
            vb.artsTitle.setText(YoruBrain.title(filterAnime));
            String sub = filterAnime.year > 0 ? "Кадры · " + filterAnime.year : "Все кадры тайтла";
            vb.artsSubtitle.setText(sub);
            vb.artsSubtitle.setVisibility(View.VISIBLE);
            vb.artsTabs.setVisibility(View.GONE);
        } else {
            vb.artsBack.setVisibility(View.GONE);
            vb.artsTitle.setText("Арты");
            vb.artsSubtitle.setVisibility(View.GONE);
            vb.artsTabs.setVisibility(View.VISIBLE);
        }
    }

    private void setSearchOpen(boolean open) {
        searchOpen = open;
        vb.artsTopRow.setVisibility(open ? View.GONE : View.VISIBLE);
        vb.artsSearchRow.setVisibility(open ? View.VISIBLE : View.GONE);
        vb.artsTabs.setVisibility(open || filterAnime != null ? View.GONE : View.VISIBLE);
        vb.artsSuggestionsScroll.setVisibility(open ? View.VISIBLE : View.GONE);
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (open) {
            vb.artsSearchInput.requestFocus();
            renderLocalSuggestions(vb.artsSearchInput.getText() == null ? "" : vb.artsSearchInput.getText().toString().trim());
            if (imm != null) imm.showSoftInput(vb.artsSearchInput, InputMethodManager.SHOW_IMPLICIT);
        } else {
            if (suggestTask != null) handler.removeCallbacks(suggestTask);
            vb.artsSearchInput.clearFocus();
            if (imm != null) imm.hideSoftInputFromWindow(vb.artsSearchInput.getWindowToken(), 0);
        }
    }

    private void renderLocalSuggestions(String q) {
        ArrayList<Anime> pool = new ArrayList<>();
        try {
            if (App.app().store != null) {
                pool.addAll(App.app().store.favorites());
                pool.addAll(App.app().store.recent());
            }
            pool.addAll(App.app().api.seed());
        } catch (Throwable ignored) {}
        String needle = q.toLowerCase(Locale.ROOT);
        ArrayList<Anime> matched = new ArrayList<>();
        for (Anime a : TsuyuTheme.uniqueAnime(pool)) {
            if (needle.isEmpty()) {
                matched.add(a);
            } else {
                String hay = (YoruBrain.title(a) + " " + (a.original == null ? "" : a.original)).toLowerCase(Locale.ROOT);
                if (hay.contains(needle)) matched.add(a);
            }
            if (matched.size() >= 14) break;
        }
        renderSuggestions(matched);
    }

    private void renderSuggestions(List<Anime> list) {
        vb.artsSuggestionsList.removeAllViews();
        if (list == null || list.isEmpty()) {
            TextView empty = Ui.text(this, "Ничего не найдено", 14, TsuyuTheme.MUTED, false);
            empty.setPadding(Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18));
            vb.artsSuggestionsList.addView(empty);
            return;
        }
        for (Anime a : list) {
            LinearLayout row = Ui.row(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            row.setBackground(TsuyuTheme.box(this, TsuyuTheme.surfaceColor(), TsuyuTheme.lineColor(), 14f, 0.7f));
            LinearLayout.LayoutParams rlp = Ui.lp(this, -1, -2);
            rlp.bottomMargin = Ui.dp(this, 8);
            com.google.android.material.imageview.ShapeableImageView poster = new com.google.android.material.imageview.ShapeableImageView(this);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            TsuyuMotion.applyImageRadius(poster, this, 10f);
            poster.setBackgroundColor(TsuyuTheme.cardColor());
            App.app().images.load(poster, a);
            row.addView(poster, Ui.lp(this, 42, 58));

            LinearLayout info = Ui.column(this);
            info.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 6), 0);
            TextView t = Ui.text(this, YoruBrain.title(a), 14, TsuyuTheme.TEXT, true);
            t.setMaxLines(1);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            info.addView(t);
            ArrayList<String> parts = new ArrayList<>();
            if (a.year > 0) parts.add(String.valueOf(a.year));
            if (a.score > 0) parts.add("★ " + String.format(Locale.US, "%.1f", a.score));
            if (a.type != null && !a.type.isEmpty()) parts.add(a.type);
            if (!parts.isEmpty()) {
                Ui.space(info, 2);
                info.addView(Ui.text(this, String.join(" · ", parts), 12, TsuyuTheme.MUTED, false));
            }
            row.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));
            ImageView chev = new ImageView(this);
            chev.setImageResource(R.drawable.ic_v_chevron_right);
            chev.setImageTintList(ColorStateList.valueOf(TsuyuTheme.MUTED));
            row.addView(chev, Ui.lp(this, 18, 18));

            TsuyuMotion.ripplePress(row);
            row.setOnClickListener(v -> {
                setSearchOpen(false);
                selectAnimeFilter(a);
            });
            vb.artsSuggestionsList.addView(row, rlp);
        }
    }

    private void searchByText(String q) {
        setSearchOpen(false);
        cancelWatchdog();
        isLoading = true;
        final int gen = ++loadGen;
        showLoading("Ищем «" + q + "»…", "Подбираем кадры и скриншоты");
        FramesEngine.get().searchAndGetFrames(q, new FramesEngine.Callback<FramesEngine.SearchResult>() {
            @Override public void onSuccess(FramesEngine.SearchResult res) {
                if (destroyed || gen != loadGen) return;
                isLoading = false;
                vb.artsSwipe.setRefreshing(false);
                if (res != null && res.anime != null) {
                    filterAnime = res.anime;
                    updateHeaderMode();
                }
                List<FramesEngine.FrameItem> list = res == null ? null : res.frames;
                if (list == null || list.isEmpty()) {
                    replaceItems(new ArrayList<>());
                    showEmpty("Кадры не найдены", "Попробуйте другое название", false);
                } else {
                    hasMore = false;
                    replaceItems(list);
                    hideState();
                }
            }
            @Override public void onError(String msg) {
                if (destroyed || gen != loadGen) return;
                isLoading = false;
                vb.artsSwipe.setRefreshing(false);
                showEmpty("Ничего не нашлось", msg == null ? "Проверьте запрос" : msg, true);
            }
        });
    }

    private void selectAnimeFilter(Anime anime) {
        filterAnime = anime;
        hasMore = false;
        updateHeaderMode();
        loadForAnime(anime);
    }

    private void clearAnimeFilter() {
        filterAnime = null;
        hasMore = true;
        updateHeaderMode();
        if (!sCachedFrames.isEmpty() && sCachedMode == activeMode) {
            replaceItems(new ArrayList<>(sCachedFrames));
            hideState();
        } else {
            resetAndReload();
        }
    }

    private void loadForAnime(Anime anime) {
        if (anime == null) return;
        cancelWatchdog();
        isLoading = true;
        final int gen = ++loadGen;
        replaceItems(new ArrayList<>());
        showLoading("Загружаем кадры…", YoruBrain.title(anime));
        scheduleWatchdog(gen, 12000L);
        FramesEngine.get().getFramesForAnime(anime, new FramesEngine.Callback<List<FramesEngine.FrameItem>>() {
            @Override public void onSuccess(List<FramesEngine.FrameItem> data) {
                if (destroyed || gen != loadGen) return;
                cancelWatchdog();
                isLoading = false;
                vb.artsSwipe.setRefreshing(false);
                if (data == null || data.isEmpty()) {
                    showEmpty("Кадров пока нет", "Для этого тайтла не удалось загрузить скриншоты", true);
                } else {
                    replaceItems(data);
                    hideState();
                }
            }
            @Override public void onError(String msg) {
                if (destroyed || gen != loadGen) return;
                cancelWatchdog();
                isLoading = false;
                vb.artsSwipe.setRefreshing(false);
                showEmpty("Ошибка загрузки", msg == null ? "Не удалось получить кадры" : msg, true);
            }
        });
    }

    private void resetAndReload() {
        cancelWatchdog();
        loadGen++;
        isLoading = false;
        hasMore = true;
        items.clear();
        seenUrls.clear();
        seenCanons.clear();
        adapter.notifyDataSetChanged();
        sCachedFrames.clear();
        sCachedMode = activeMode;
        FramesEngine.get().resetFeed();
        String sub = activeMode == FramesEngine.MODE_FAVORITES
                ? "Кадры из вашей коллекции и истории"
                : "Подбираем уникальные моменты";
        if (!vb.artsSwipe.isRefreshing()) showLoading("Загружаем ленту…", sub);
        loadMore();
    }

    private void loadMore() {
        if (isLoading || destroyed || filterAnime != null) return;
        isLoading = true;
        final int gen = loadGen;
        if (items.isEmpty()) scheduleWatchdog(gen, 14000L);
        FramesEngine.get().getFrames(18, new FramesEngine.Callback<List<FramesEngine.FrameItem>>() {
            @Override public void onSuccess(List<FramesEngine.FrameItem> data) {
                if (destroyed || gen != loadGen) return;
                cancelWatchdog();
                isLoading = false;
                vb.artsSwipe.setRefreshing(false);
                int added = appendItems(data);
                if (items.isEmpty()) {
                    String title = activeMode == FramesEngine.MODE_FAVORITES ? "В избранном пока пусто" : "Кадры не загрузились";
                    String sub = activeMode == FramesEngine.MODE_FAVORITES
                            ? "Добавьте аниме в коллекцию или посмотрите пару серий"
                            : "Проверьте соединение и попробуйте снова";
                    showEmpty(title, sub, activeMode != FramesEngine.MODE_FAVORITES);
                    hasMore = false;
                } else {
                    hideState();
                    if (added == 0) hasMore = false;
                    cacheFeed();
                }
            }
            @Override public void onError(String msg) {
                if (destroyed || gen != loadGen) return;
                cancelWatchdog();
                isLoading = false;
                vb.artsSwipe.setRefreshing(false);
                if (items.isEmpty()) {
                    showEmpty("Не удалось загрузить", "Проверьте интернет и нажмите «Повторить»", true);
                }
            }
        });
    }

    private void scheduleWatchdog(int gen, long delayMs) {
        cancelWatchdog();
        loadingWatchdog = () -> {
            if (destroyed || gen != loadGen || !isLoading) return;
            isLoading = false;
            vb.artsSwipe.setRefreshing(false);
            if (items.isEmpty()) {
                showEmpty("Сервер отвечает слишком долго", "Попробуйте обновить ленту", true);
            }
        };
        handler.postDelayed(loadingWatchdog, delayMs);
    }

    private void cancelWatchdog() {
        if (loadingWatchdog != null) {
            handler.removeCallbacks(loadingWatchdog);
            loadingWatchdog = null;
        }
    }

    private void replaceItems(List<FramesEngine.FrameItem> list) {
        items.clear();
        seenUrls.clear();
        seenCanons.clear();
        if (list != null) {
            boolean strictCanon = filterAnime == null && activeMode != FramesEngine.MODE_FAVORITES;
            for (FramesEngine.FrameItem f : list) {
                if (f == null || f.imageUrl == null || f.imageUrl.isEmpty()) continue;
                if (!seenUrls.add(f.imageUrl)) continue;
                if (strictCanon && f.anime != null) {
                    String ck = TsuyuTheme.canonKey(f.anime);
                    if (!ck.isEmpty() && !seenCanons.add(ck)) continue;
                }
                items.add(f);
            }
        }
        adapter.notifyDataSetChanged();
    }

    private int appendItems(List<FramesEngine.FrameItem> list) {
        if (list == null || list.isEmpty()) return 0;
        boolean strictCanon = filterAnime == null && activeMode != FramesEngine.MODE_FAVORITES;
        int start = items.size();
        for (FramesEngine.FrameItem f : list) {
            if (f == null || f.imageUrl == null || f.imageUrl.isEmpty()) continue;
            if (!seenUrls.add(f.imageUrl)) continue;
            if (strictCanon && f.anime != null) {
                String ck = TsuyuTheme.canonKey(f.anime);
                if (!ck.isEmpty() && !seenCanons.add(ck)) continue;
            }
            items.add(f);
        }
        int added = items.size() - start;
        if (added > 0) adapter.notifyItemRangeInserted(start, added);
        return added;
    }

    private void cacheFeed() {
        if (filterAnime != null) return;
        sCachedMode = activeMode;
        sCachedFrames.clear();
        int cap = Math.min(items.size(), 36);
        for (int i = 0; i < cap; i++) sCachedFrames.add(items.get(i));
    }

    private void showLoading(String title, String sub) {
        vb.artsStateBox.setVisibility(View.VISIBLE);
        vb.artsSpinner.setVisibility(View.VISIBLE);
        vb.artsStateBtn.setVisibility(View.GONE);
        vb.artsStateTitle.setText(title);
        vb.artsStateSub.setText(sub);
    }

    private void showEmpty(String title, String sub, boolean retry) {
        vb.artsStateBox.setVisibility(View.VISIBLE);
        vb.artsSpinner.setVisibility(View.GONE);
        vb.artsStateBtn.setVisibility(retry ? View.VISIBLE : View.GONE);
        vb.artsStateTitle.setText(title);
        vb.artsStateSub.setText(sub);
    }

    private void hideState() {
        vb.artsStateBox.setVisibility(View.GONE);
    }

    private void openViewer(FramesEngine.FrameItem item) {
        if (item == null) return;
        activeViewerItem = item;
        viewerUiVisible = true;
        vb.artsViewerTop.setVisibility(View.VISIBLE);
        vb.artsViewerBottom.setVisibility(View.VISIBLE);
        vb.artsViewerTop.setAlpha(1f);
        vb.artsViewerBottom.setAlpha(1f);
        vb.artsViewerTitle.setText(item.anime != null ? YoruBrain.title(item.anime) : "Кадр");
        ArrayList<String> meta = new ArrayList<>();
        if (item.anime != null && item.anime.year > 0) meta.add(String.valueOf(item.anime.year));
        if (item.anime != null && item.anime.score > 0) meta.add("★ " + String.format(Locale.US, "%.1f", item.anime.score));
        if (item.seasonTitle != null && !item.seasonTitle.isEmpty()) meta.add(item.seasonTitle);
        if (item.anime != null && item.anime.genres != null && !item.anime.genres.isEmpty()) {
            int gCap = Math.min(2, item.anime.genres.size());
            meta.add(String.join(", ", item.anime.genres.subList(0, gCap)));
        }
        vb.artsViewerMeta.setText(String.join(" · ", meta));
        vb.artsViewerAll.setVisibility(filterAnime == null && item.anime != null ? View.VISIBLE : View.GONE);
        viewerImage.resetZoom();
        viewerImage.setImageDrawable(null);
        Bitmap cached = App.app().images.peek(item.imageUrl);
        if (cached != null) viewerImage.setImageBitmap(cached);
        else App.app().images.load(viewerImage, item.imageUrl, item.id);
        vb.artsViewer.setAlpha(0f);
        vb.artsViewer.setVisibility(View.VISIBLE);
        vb.artsViewer.animate().alpha(1f).setDuration(140L).start();
    }

    private void toggleViewerUi() {
        viewerUiVisible = !viewerUiVisible;
        float a = viewerUiVisible ? 1f : 0f;
        if (viewerUiVisible) {
            vb.artsViewerTop.setVisibility(View.VISIBLE);
            vb.artsViewerBottom.setVisibility(View.VISIBLE);
        }
        vb.artsViewerTop.animate().alpha(a).setDuration(140L).withEndAction(() -> {
            if (!viewerUiVisible) vb.artsViewerTop.setVisibility(View.GONE);
        }).start();
        vb.artsViewerBottom.animate().alpha(a).setDuration(140L).withEndAction(() -> {
            if (!viewerUiVisible) vb.artsViewerBottom.setVisibility(View.GONE);
        }).start();
    }

    private void closeViewer() {
        if (vb.artsViewer.getVisibility() != View.VISIBLE) return;
        vb.artsViewer.animate().alpha(0f).setDuration(120L).withEndAction(() -> {
            vb.artsViewer.setVisibility(View.GONE);
            activeViewerItem = null;
        }).start();
    }

    private void saveFrame(FramesEngine.FrameItem item) {
        Ui.toast(this, "Сохраняем кадр…");
        App.app().io.execute(() -> {
            try {
                Bitmap bmp = App.app().images.peek(item.imageUrl);
                if (bmp == null) bmp = App.app().images.get(item.imageUrl);
                if (bmp == null) {
                    runOnUiThread(() -> Ui.toast(this, "Не удалось загрузить изображение"));
                    return;
                }
                String name = "tsuyu_art_" + System.currentTimeMillis() + ".jpg";
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                    cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                    cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Tsuyu");
                    Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                    if (uri == null) throw new Exception("No URI");
                    try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                        if (out == null) throw new Exception("No stream");
                        bmp.compress(Bitmap.CompressFormat.JPEG, 94, out);
                    }
                } else {
                    File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Tsuyu");
                    if (!dir.exists()) dir.mkdirs();
                    try (FileOutputStream out = new FileOutputStream(new File(dir, name))) {
                        bmp.compress(Bitmap.CompressFormat.JPEG, 94, out);
                    }
                }
                runOnUiThread(() -> Ui.toast(this, "Сохранено в Галерею · Tsuyu"));
            } catch (Throwable t) {
                runOnUiThread(() -> Ui.toast(this, "Не удалось сохранить кадр"));
            }
        });
    }

    private void shareFrame(FramesEngine.FrameItem item) {
        App.app().io.execute(() -> {
            try {
                Bitmap bmp = App.app().images.peek(item.imageUrl);
                if (bmp == null) bmp = App.app().images.get(item.imageUrl);
                if (bmp == null) {
                    runOnUiThread(() -> Ui.toast(this, "Не удалось подготовить файл"));
                    return;
                }
                File dir = new File(getCacheDir(), "share");
                if (!dir.exists()) dir.mkdirs();
                File outFile = new File(dir, "art_" + System.currentTimeMillis() + ".jpg");
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos);
                }
                Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".files", outFile);
                Intent share = new Intent(Intent.ACTION_SEND);
                share.setType("image/jpeg");
                share.putExtra(Intent.EXTRA_STREAM, uri);
                if (item.anime != null) share.putExtra(Intent.EXTRA_TEXT, YoruBrain.title(item.anime));
                share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                runOnUiThread(() -> startActivity(Intent.createChooser(share, "Поделиться кадром")));
            } catch (Throwable t) {
                runOnUiThread(() -> Ui.toast(this, "Не удалось поделиться"));
            }
        });
    }

    @Override
    public void onBackPressed() {
        if (vb != null && vb.artsViewer.getVisibility() == View.VISIBLE) {
            closeViewer();
            return;
        }
        if (searchOpen) {
            setSearchOpen(false);
            return;
        }
        if (filterAnime != null) {
            clearAnimeFilter();
            return;
        }
        finish();
        TsuyuMotion.applyExitTransition(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.refreshTheme(this);
        if (vb != null) {
            TsuyuMotion.applySurfaceTheme(this, vb.artsWallpaper, vb.artsWallpaperTint, vb.artsShell);
            applyTheme();
            if (adapter != null) adapter.notifyItemRangeChanged(0, adapter.getItemCount());
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (gridLm != null) gridLm.setSpanCount(calcSpan());
        if (vb != null) applyTheme();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        loadGen++;
        cancelWatchdog();
        if (suggestTask != null) handler.removeCallbacks(suggestTask);
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private final class ArtsAdapter extends RecyclerView.Adapter<ArtVH> {
        private final GradientDrawable captionGrad = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0xd4080a0f});

        @NonNull
        @Override
        public ArtVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ArtVH(ItemArtCardBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ArtVH h, int position) {
            FramesEngine.FrameItem item = items.get(position);
            int hPx = Ui.dp(A6.this, Math.max(150, item.heightDp));
            ViewGroup.LayoutParams lp = h.b.artImage.getLayoutParams();
            if (lp.height != hPx) {
                lp.height = hPx;
                h.b.artImage.setLayoutParams(lp);
            }
            h.b.artCard.setCardBackgroundColor(TsuyuTheme.surfaceColor());
            h.b.artCard.setStrokeColor(TsuyuTheme.lineColor());
            TsuyuMotion.applyCardRadius(h.b.artCard, A6.this, 14f);
            h.b.artCaption.setBackground(captionGrad);
            h.b.artImage.setBackgroundColor(TsuyuTheme.cardColor());
            App.app().images.load(h.b.artImage, item.imageUrl, item.id);

            h.b.artTitle.setText(item.anime != null ? YoruBrain.title(item.anime) : "Кадр");
            ArrayList<String> meta = new ArrayList<>();
            if (item.anime != null && item.anime.year > 0) meta.add(String.valueOf(item.anime.year));
            if (filterAnime != null && item.seasonTitle != null && !item.seasonTitle.isEmpty()) {
                meta.add(item.seasonTitle);
            } else if (item.anime != null && item.anime.genres != null && !item.anime.genres.isEmpty()) {
                meta.add(item.anime.genres.get(0));
            }
            h.b.artMeta.setText(String.join(" · ", meta));
            h.b.artMeta.setVisibility(meta.isEmpty() ? View.GONE : View.VISIBLE);

            if (item.anime != null && item.anime.score > 0 && filterAnime == null) {
                h.b.artScore.setText("★ " + String.format(Locale.US, "%.1f", item.anime.score));
                h.b.artScore.setBackground(TsuyuTheme.box(A6.this, 0xb810141c, 0x2bffffff, 8f, 0.7f));
                h.b.artScore.setVisibility(View.VISIBLE);
            } else {
                h.b.artScore.setVisibility(View.GONE);
            }

            TsuyuMotion.ripplePress(h.b.artCard);
            h.b.artCard.setOnClickListener(v -> openViewer(item));
            h.b.artCard.setOnLongClickListener(v -> {
                if (item.anime != null) {
                    TsuyuChrome.showAnimeMenu(A6.this, item.anime, null);
                    return true;
                }
                return false;
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static final class ArtVH extends RecyclerView.ViewHolder {
        final ItemArtCardBinding b;
        ArtVH(ItemArtCardBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }

    public static final class ZoomImageView extends ImageView {
        private final Matrix matrix = new Matrix();
        private final float[] values = new float[9];
        private final PointF last = new PointF();
        private final ScaleGestureDetector scaleDetector;
        private final GestureDetector gestureDetector;
        private float saveScale = 1f;
        private float origW = 0f;
        private float origH = 0f;
        private int viewW = 0;
        private int viewH = 0;
        private boolean dragging = false;
        private Runnable onSingleTap;

        public ZoomImageView(Context context) {
            super(context);
            setScaleType(ScaleType.MATRIX);
            scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector d) {
                    float factor = d.getScaleFactor();
                    float prev = saveScale;
                    saveScale = Math.max(1f, Math.min(4f, saveScale * factor));
                    factor = saveScale / prev;
                    matrix.postScale(factor, factor, d.getFocusX(), d.getFocusY());
                    fixTrans();
                    setImageMatrix(matrix);
                    return true;
                }
            });
            gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onSingleTapConfirmed(MotionEvent e) {
                    if (onSingleTap != null) onSingleTap.run();
                    return true;
                }
                @Override
                public boolean onDoubleTap(MotionEvent e) {
                    if (saveScale > 1.2f) {
                        resetZoom();
                    } else {
                        saveScale = 2.4f;
                        matrix.postScale(2.4f, 2.4f, e.getX(), e.getY());
                        fixTrans();
                        setImageMatrix(matrix);
                    }
                    return true;
                }
            });
        }

        public void setOnSingleTap(Runnable r) {
            onSingleTap = r;
        }

        public void resetZoom() {
            saveScale = 1f;
            fitToScreen();
        }

        @Override
        public void setImageDrawable(Drawable drawable) {
            super.setImageDrawable(drawable);
            post(this::fitToScreen);
        }

        @Override
        public void setImageBitmap(Bitmap bm) {
            super.setImageBitmap(bm);
            post(this::fitToScreen);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            viewW = w;
            viewH = h;
            fitToScreen();
        }

        private void fitToScreen() {
            Drawable d = getDrawable();
            if (d == null || viewW <= 0 || viewH <= 0) return;
            int dw = d.getIntrinsicWidth();
            int dh = d.getIntrinsicHeight();
            if (dw <= 0 || dh <= 0) return;
            float scale = Math.min((float) viewW / dw, (float) viewH / dh);
            origW = scale * dw;
            origH = scale * dh;
            saveScale = 1f;
            matrix.reset();
            matrix.setScale(scale, scale);
            matrix.postTranslate((viewW - origW) * 0.5f, (viewH - origH) * 0.5f);
            setImageMatrix(matrix);
        }

        private void fixTrans() {
            matrix.getValues(values);
            float tx = values[Matrix.MTRANS_X];
            float ty = values[Matrix.MTRANS_Y];
            float fixX = getFix(tx, viewW, origW * saveScale);
            float fixY = getFix(ty, viewH, origH * saveScale);
            if (fixX != 0f || fixY != 0f) matrix.postTranslate(fixX, fixY);
        }

        private float getFix(float trans, float viewSize, float contentSize) {
            float min = contentSize <= viewSize ? (viewSize - contentSize) * 0.5f : viewSize - contentSize;
            float max = contentSize <= viewSize ? (viewSize - contentSize) * 0.5f : 0f;
            if (trans < min) return min - trans;
            if (trans > max) return max - trans;
            return 0f;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            scaleDetector.onTouchEvent(event);
            gestureDetector.onTouchEvent(event);
            PointF cur = new PointF(event.getX(), event.getY());
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    last.set(cur);
                    dragging = true;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (dragging && !scaleDetector.isInProgress() && saveScale > 1.01f) {
                        matrix.postTranslate(cur.x - last.x, cur.y - last.y);
                        fixTrans();
                        setImageMatrix(matrix);
                        last.set(cur);
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_POINTER_UP:
                    dragging = false;
                    break;
            }
            return true;
        }
    }
}
