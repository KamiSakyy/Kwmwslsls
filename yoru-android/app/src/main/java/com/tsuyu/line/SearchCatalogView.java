package com.tsuyu.line;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.chip.Chip;
import com.tsuyu.line.databinding.ItemFeedFooterBinding;
import com.tsuyu.line.databinding.ItemGridSkeletonBinding;
import com.tsuyu.line.databinding.ItemGridVideoBinding;
import com.tsuyu.line.databinding.ItemSearchChannelBinding;
import com.tsuyu.line.databinding.ItemSearchGridHeaderBinding;
import com.tsuyu.line.databinding.ItemSearchHistoryBinding;
import com.tsuyu.line.databinding.ViewSearchCatalogBinding;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.Future;

public final class SearchCatalogView extends LinearLayout {
    public interface Host {
        void onBack();
        void onOpenFilters();
    }

    private final Activity activity;
    private final Host host;
    private final ViewSearchCatalogBinding b;
    private final GridLayoutManager layoutManager;
    private final SearchAdapter adapter;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayList<Anime> results = new ArrayList<>();
    private final ApiRepository.Filter activeFilter = new ApiRepository.Filter();
    private final Chip[] chips;
    private final Chip[] mediaChips;
    private String query = "";
    private int mediaCategory = LiveActionCatalog.ANIME;
    private int mode = 1;
    private int page = 0;
    private boolean hasMore = true;
    private boolean loading = false;
    private String loadError = "";
    private int generation = 0;
    private Runnable debounce;
    private Future<?> task;
    private boolean suppressInput;
    private RecyclerView.OnScrollListener navScrollListener;

    public SearchCatalogView(Activity a, Host host) {
        super(a);
        this.activity = a;
        this.host = host;
        setOrientation(VERTICAL);
        b = ViewSearchCatalogBinding.inflate(LayoutInflater.from(a), this, true);
        chips = new Chip[]{b.chipChannels, b.chipVideos, b.chipPlaylists, b.chipAll};
        mediaChips = new Chip[]{b.chipMediaAnime, b.chipMediaFilms, b.chipMediaSeries, b.chipMediaDramas};

        for (int i = 0; i < mediaChips.length; i++) {
            final int category = i;
            mediaChips[i].setOnClickListener(v -> {
                TsuyuMotion.hapticTick(v);
                if (mediaCategory == category) return;
                mediaCategory = category;
                results.clear();
                renderChips();
                showLocalPreview();
                load(true);
            });
        }

        b.searchBack.setOnClickListener(v -> {
            hideKeyboard();
            if (host != null) host.onBack();
        });
        b.searchClear.setOnClickListener(v -> {
            b.searchInput.setText("");
            b.searchInput.requestFocus();
        });
        b.searchInput.setOnEditorActionListener((v, actionId, event) -> {
            boolean go = actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN);
            if (go) {
                query = b.searchInput.getText() == null ? "" : b.searchInput.getText().toString().trim();
                if (!query.isEmpty()) App.app().store.addSearch(query);
                hideKeyboard();
                load(true);
                return true;
            }
            return false;
        });
        b.searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (suppressInput) return;
                String next = s == null ? "" : s.toString().trim();
                b.searchClear.setVisibility(next.isEmpty() ? View.GONE : View.VISIBLE);
                if (next.equals(query)) return;
                query = next;
                if (debounce != null) handler.removeCallbacks(debounce);
                showLocalPreview();
                debounce = () -> load(true);
                handler.postDelayed(debounce, 340L);
            }
        });

        for (int i = 0; i < chips.length; i++) {
            final int idx = i;
            chips[i].setOnClickListener(v -> {
                TsuyuMotion.hapticTick(v);
                if (idx == 3) {
                    if (host != null) host.onOpenFilters();
                    return;
                }
                mode = idx;
                renderChips();
                rebuildRows();
                load(true);
            });
        }
        renderChips();

        layoutManager = new GridLayoutManager(a, TsuyuMotion.gridSpan(a));
        adapter = new SearchAdapter();
        layoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int position) {
                return adapter.isGridCell(position) ? 1 : layoutManager.getSpanCount();
            }
        });
        b.searchRecycler.setLayoutManager(layoutManager);
        b.searchRecycler.setAdapter(adapter);
        b.searchRecycler.setItemAnimator(null);
        b.searchRecycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy > 10) hideKeyboard();
                if (dy <= 0) return;
                int last = layoutManager.findLastVisibleItemPosition();
                int total = adapter.getItemCount();
                if (!loading && hasMore && total > 0 && last >= total - 4) {
                    load(false);
                }
            }
        });

        b.searchSwipe.setColorSchemeColors(TsuyuTheme.accent());
        b.searchSwipe.setProgressBackgroundColorSchemeColor(TsuyuTheme.cardColor());
        b.searchSwipe.setOnRefreshListener(() -> load(true));

        TsuyuTheme.applyCustomFont(this);
        showLocalPreview();
        load(true);
    }

    public void attachNavController(TsuyuChrome.NavController nav) {
        if (navScrollListener != null) b.searchRecycler.removeOnScrollListener(navScrollListener);
        if (nav != null) {
            navScrollListener = TsuyuChrome.autoHideScrollListener(nav);
            b.searchRecycler.addOnScrollListener(navScrollListener);
        }
    }

    public void focusSearch() {
        b.searchInput.requestFocus();
        b.searchInput.post(() -> {
            try {
                InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(b.searchInput, InputMethodManager.SHOW_IMPLICIT);
            } catch (Throwable ignored) {}
        });
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(b.searchInput.getWindowToken(), 0);
        } catch (Throwable ignored) {}
    }

    public void applyQueryAndFilter(String q, ApiRepository.Filter f) {
        query = q == null ? "" : q.trim();
        suppressInput = true;
        b.searchInput.setText(query);
        b.searchInput.setSelection(query.length());
        b.searchClear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
        suppressInput = false;
        if (f != null) {
            activeFilter.year = f.year == null ? "" : f.year;
            activeFilter.genre = f.genre == null ? "" : f.genre;
            activeFilter.status = f.status == null ? "" : f.status;
            activeFilter.sort = f.sort == null ? "" : f.sort;
            activeFilter.season = f.season == null ? "" : f.season;
            activeFilter.type = f.type == null ? "" : f.type;
        }
        renderChips();
        showLocalPreview();
        load(true);
    }

    public String getQuery() {
        return query;
    }

    public EditText getInput() {
        return b.searchInput;
    }

    public void refreshLayout() {
        int span = TsuyuMotion.gridSpan(activity);
        if (layoutManager.getSpanCount() != span) layoutManager.setSpanCount(span);
        b.searchSwipe.setColorSchemeColors(TsuyuTheme.accent());
        renderChips();
        adapter.notifyItemRangeChanged(0, adapter.getItemCount());
    }

    public void destroy() {
        if (debounce != null) handler.removeCallbacks(debounce);
        if (task != null) task.cancel(true);
    }

    private void renderChips() {
        int accent = TsuyuTheme.accent();
        b.searchModesScroll.setVisibility(View.VISIBLE);
        b.chipAll.setText(mediaCategory == LiveActionCatalog.ANIME ? "Всё" : "Фильтры");
        for (int i = 0; i < mediaChips.length; i++) {
            styleChip(mediaChips[i], i == mediaCategory, accent);
        }
        for (int i = 0; i < chips.length; i++) {
            chips[i].setVisibility(i == 3 || mediaCategory == LiveActionCatalog.ANIME ? View.VISIBLE : View.GONE);
            boolean active = i == mode || (i == 3 && hasCustomFilter());
            styleChip(chips[i], active, accent);
        }
    }

    private void styleChip(Chip chip, boolean active, int accent) {
        chip.setChecked(active);
        chip.setChipBackgroundColor(ColorStateList.valueOf(active ? TsuyuTheme.accentSoft(accent) : TsuyuTheme.surfaceColor()));
        chip.setChipStrokeColor(ColorStateList.valueOf(active ? TsuyuTheme.accentBorder(accent) : TsuyuTheme.lineColor()));
        chip.setTextColor(active ? TsuyuTheme.TEXT : TsuyuTheme.TEXT_SEC);
        chip.setChipIconTint(ColorStateList.valueOf(active ? TsuyuTheme.accentLink(accent) : TsuyuTheme.MUTED));
        TsuyuMotion.applyChipRadius(chip, activity, 19f);
    }

    private boolean hasCustomFilter() {
        return !activeFilter.genre.isEmpty() || !activeFilter.year.isEmpty() || !activeFilter.season.isEmpty() || !activeFilter.type.isEmpty() || !activeFilter.status.isEmpty();
    }

    private void showLocalPreview() {
        if (mediaCategory != LiveActionCatalog.ANIME) {
            results.clear();
            rebuildRows();
            return;
        }
        if (query.isEmpty() && !hasCustomFilter()) {
            results.clear();
            results.addAll(TsuyuTheme.uniqueAnime(YoruBrain.visible(App.app().api.seed())));
            rebuildRows();
            return;
        }
        String needle = query.toLowerCase(Locale.ROOT);
        ArrayList<Anime> pool = new ArrayList<>();
        pool.addAll(App.app().store.recent());
        pool.addAll(App.app().store.favorites());
        pool.addAll(App.app().api.seed());
        ArrayList<Anime> matched = new ArrayList<>();
        for (Anime a : YoruBrain.visible(pool)) {
            String hay = (a.title + " " + a.original + " " + a.studio + " " + a.alias).toLowerCase(Locale.ROOT);
            if (needle.isEmpty() || hay.contains(needle)) {
                matched.add(a);
            }
        }
        if (!matched.isEmpty()) {
            results.clear();
            results.addAll(TsuyuTheme.uniqueByKey(matched));
            rebuildRows();
        }
    }

    private ApiRepository.Filter buildRequestFilter() {
        ApiRepository.Filter f = new ApiRepository.Filter();
        f.year = activeFilter.year;
        f.genre = activeFilter.genre;
        f.status = activeFilter.status;
        f.sort = activeFilter.sort == null || activeFilter.sort.isEmpty() ? "POPULARITY" : activeFilter.sort;
        f.season = activeFilter.season;
        f.type = activeFilter.type;
        if (mediaCategory == LiveActionCatalog.ANIME && mode == 2 && f.type.isEmpty()) f.type = "MOVIE";
        if (mediaCategory != LiveActionCatalog.ANIME) f.type = "";
        return f;
    }

    private void load(boolean reset) {
        if (loading && !reset) return;
        if (reset) {
            page = 0;
            hasMore = true;
            loadError = "";
            if (task != null) task.cancel(true);
        }
        if (!hasMore) {
            b.searchSwipe.setRefreshing(false);
            return;
        }
        loading = true;
        final int nextPage = page + 1;
        final int gen = ++generation;
        final int requestedCategory = mediaCategory;
        final String q = query;
        final ApiRepository.Filter reqFilter = buildRequestFilter();
        rebuildRows();
        task = App.app().io.submit(() -> {
            try {
                Anime.Page resp = requestedCategory == LiveActionCatalog.ANIME
                        ? App.app().api.catalog(HentaiEngine.isHenta() ? "henta" : "yoru", q, nextPage, reqFilter)
                        : LiveActionCatalog.catalog(App.app().api, q, nextPage, reqFilter, requestedCategory);
                List<Anime> rows = resp == null ? new ArrayList<>() : YoruBrain.visible(resp.items);
                boolean more = resp != null && resp.more && !rows.isEmpty();
                App.app().main.post(() -> {
                    if (gen != generation || activity.isFinishing()) return;
                    loading = false;
                    loadError = "";
                    b.searchSwipe.setRefreshing(false);
                    page = nextPage;
                    hasMore = more;
                    if (reset) {
                        if (!rows.isEmpty() || !q.isEmpty() || hasCustomFilter()) {
                            results.clear();
                            results.addAll(TsuyuTheme.uniqueByKey(rows));
                        }
                    } else if (!rows.isEmpty()) {
                        ArrayList<Anime> merged = new ArrayList<>(results);
                        merged.addAll(rows);
                        results.clear();
                        results.addAll(TsuyuTheme.uniqueByKey(merged));
                    }
                    rebuildRows();
                });
            } catch (Throwable ignored) {
                App.app().main.post(() -> {
                    if (gen != generation || activity.isFinishing()) return;
                    loading = false;
                    hasMore = false;
                    loadError = "Не удалось загрузить каталог Tsuyu. Потяните вниз, чтобы повторить.";
                    b.searchSwipe.setRefreshing(false);
                    rebuildRows();
                });
            }
        });
    }

    private void rebuildRows() {
        adapter.rebuild();
    }

    private static final class Row {
        static final int HISTORY = 1;
        static final int CHANNEL = 2;
        static final int GRID_HEADER = 3;
        static final int GRID_ITEM = 4;
        static final int SKELETON = 5;
        static final int FOOTER = 6;
        final int type;
        final String id;
        Anime anime;
        String label;
        boolean showKicker;
        Row(int type, String id) { this.type = type; this.id = id; }
    }

    private final class SearchAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final ArrayList<Row> rows = new ArrayList<>();

        void rebuild() {
            ArrayList<Row> next = new ArrayList<>();
            if (query.isEmpty()) {
                List<String> hist = App.app().store.searchHistory();
                if (!hist.isEmpty()) next.add(new Row(Row.HISTORY, "hist"));
            }
            if (!results.isEmpty()) {
                if (mediaCategory != LiveActionCatalog.ANIME) {
                    Row hdr = new Row(Row.GRID_HEADER, "hdr:" + mediaCategory + ":" + query);
                    String categoryName = mediaCategory == LiveActionCatalog.FILMS ? "ФИЛЬМЫ"
                            : mediaCategory == LiveActionCatalog.SERIES ? "СЕРИАЛЫ" : "ДОРАМЫ";
                    hdr.label = query.isEmpty() ? "КАТАЛОГ · " + categoryName : categoryName + " · " + results.size();
                    next.add(hdr);
                    for (Anime a : results) {
                        Row r = new Row(Row.GRID_ITEM, "g:" + a.key());
                        r.anime = a;
                        next.add(r);
                    }
                } else if (mode == 0) {
                    LinkedHashMap<String, Anime> channels = new LinkedHashMap<>();
                    for (Anime a : results) {
                        String ch = TsuyuTheme.channelName(a);
                        if (!channels.containsKey(ch)) channels.put(ch, a);
                        if (channels.size() >= 20) break;
                    }
                    int i = 0;
                    for (Anime a : channels.values()) {
                        Row r = new Row(Row.CHANNEL, "ch:" + TsuyuTheme.channelName(a));
                        r.anime = a;
                        r.label = TsuyuTheme.channelName(a);
                        r.showKicker = i++ == 0;
                        next.add(r);
                    }
                } else {
                    if (!query.isEmpty()) {
                        Anime top = results.get(0);
                        Row ch = new Row(Row.CHANNEL, "top:" + TsuyuTheme.channelName(top));
                        ch.anime = top;
                        ch.label = TsuyuTheme.channelName(top);
                        ch.showKicker = true;
                        next.add(ch);
                    }
                    Row hdr = new Row(Row.GRID_HEADER, "hdr:" + mediaCategory + ":" + mode + ":" + query);
                    hdr.label = query.isEmpty()
                            ? (mode == 2 ? "ПОДБОРКА ФИЛЬМОВ" : "ПОПУЛЯРНОЕ В КАТАЛОГЕ")
                            : "ВИДЕО · " + results.size();
                    next.add(hdr);
                    for (Anime a : results) {
                        Row r = new Row(Row.GRID_ITEM, "g:" + a.key());
                        r.anime = a;
                        next.add(r);
                    }
                }
            } else if (loading) {
                for (int i = 0; i < 6; i++) next.add(new Row(Row.SKELETON, "sk:" + i));
            } else if (mediaCategory != LiveActionCatalog.ANIME) {
                Row empty = new Row(Row.GRID_HEADER, "empty:" + mediaCategory + ":" + query);
                empty.label = loadError.isEmpty()
                        ? (query.isEmpty() ? "В каталоге Tsuyu пока нет результатов" : "По запросу ничего не найдено")
                        : loadError;
                next.add(empty);
            }
            if (loading && !results.isEmpty()) {
                Row f = new Row(Row.FOOTER, "foot:more");
                f.label = "more";
                next.add(f);
            } else if (!loading && results.isEmpty()) {
                Row f = new Row(Row.FOOTER, "foot:empty");
                f.label = "empty";
                next.add(f);
            }

            final ArrayList<Row> old = new ArrayList<>(rows);
            DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return old.size(); }
                @Override public int getNewListSize() { return next.size(); }
                @Override public boolean areItemsTheSame(int op, int np) {
                    return old.get(op).type == next.get(np).type && Objects.equals(old.get(op).id, next.get(np).id);
                }
                @Override public boolean areContentsTheSame(int op, int np) {
                    Row o = old.get(op);
                    Row n = next.get(np);
                    if (o.type == Row.HISTORY) return false;
                    if (o.type == Row.CHANNEL) return Objects.equals(o.label, n.label) && o.showKicker == n.showKicker;
                    if (o.type == Row.GRID_HEADER || o.type == Row.FOOTER) return Objects.equals(o.label, n.label);
                    if (o.type == Row.GRID_ITEM) return Objects.equals(o.anime.title, n.anime.title) && o.anime.score == n.anime.score;
                    return true;
                }
            });
            rows.clear();
            rows.addAll(next);
            diff.dispatchUpdatesTo(this);
        }

        boolean isGridCell(int pos) {
            if (pos < 0 || pos >= rows.size()) return false;
            int t = rows.get(pos).type;
            return t == Row.GRID_ITEM || t == Row.SKELETON;
        }

        @Override public int getItemCount() { return rows.size(); }
        @Override public int getItemViewType(int position) { return rows.get(position).type; }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inf = LayoutInflater.from(parent.getContext());
            if (viewType == Row.HISTORY) return new HistoryVH(ItemSearchHistoryBinding.inflate(inf, parent, false));
            if (viewType == Row.CHANNEL) return new ChannelVH(ItemSearchChannelBinding.inflate(inf, parent, false));
            if (viewType == Row.GRID_HEADER) return new HeaderVH(ItemSearchGridHeaderBinding.inflate(inf, parent, false));
            if (viewType == Row.GRID_ITEM) return new GridVH(ItemGridVideoBinding.inflate(inf, parent, false));
            if (viewType == Row.SKELETON) return new GridSkelVH(ItemGridSkeletonBinding.inflate(inf, parent, false));
            return new FooterVH(ItemFeedFooterBinding.inflate(inf, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
            Row r = rows.get(position);
            if (h instanceof HistoryVH) {
                ItemSearchHistoryBinding hb = ((HistoryVH) h).b;
                hb.historyClear.setTextColor(TsuyuTheme.accentLink(TsuyuTheme.accent()));
                hb.historyClear.setOnClickListener(v -> {
                    App.app().store.clearSearchHistory();
                    rebuild();
                });
                hb.historyChips.removeAllViews();
                for (String term : App.app().store.searchHistory()) {
                    Chip c = new Chip(activity);
                    c.setText(term);
                    c.setChipBackgroundColor(ColorStateList.valueOf(TsuyuTheme.surfaceColor()));
                    c.setChipStrokeColor(ColorStateList.valueOf(TsuyuTheme.lineColor()));
                    c.setChipStrokeWidth(Ui.dp(activity, 1));
                    c.setTextColor(TsuyuTheme.TEXT_SEC);
                    c.setOnClickListener(v -> {
                        applyQueryAndFilter(term, null);
                        hideKeyboard();
                    });
                    hb.historyChips.addView(c);
                }
            } else if (h instanceof ChannelVH) {
                ItemSearchChannelBinding cb = ((ChannelVH) h).b;
                Anime a = r.anime;
                String chName = r.label;
                cb.channelCard.setCardBackgroundColor(TsuyuTheme.surfaceColor());
                cb.channelCard.setStrokeColor(TsuyuTheme.lineColor());
                cb.channelKicker.setVisibility(r.showKicker ? View.VISIBLE : View.GONE);
                TsuyuMotion.applyAvatarShape(cb.channelAvatar, activity);
                App.app().images.load(cb.channelAvatar, a);
                cb.channelName.setText(TsuyuTheme.highlightQuery(chName, query, TsuyuTheme.accent()));
                cb.channelVerified.setImageTintList(ColorStateList.valueOf(TsuyuTheme.accent()));
                cb.channelVerified.setVisibility(a.studio != null && !a.studio.isEmpty() ? View.VISIBLE : View.GONE);
                String stats = TsuyuTheme.statsLine(a);
                cb.channelStats.setText(stats.isEmpty() ? a.statusLabel() : stats);
                boolean sub = TsuyuTheme.isSubscribed(activity, chName);
                TsuyuMotion.animateSubscribe(cb.channelSubscribe, sub, false);
                cb.channelSubscribe.setOnClickListener(v -> {
                    boolean added = TsuyuTheme.toggleSubscription(activity, chName);
                    TsuyuMotion.animateSubscribe(cb.channelSubscribe, added, true);
                    Ui.toast(activity, added ? "Подписка на «" + chName + "»" : "Отписка от «" + chName + "»");
                });
                TsuyuMotion.ripplePress(cb.channelCard);
                cb.channelCard.setOnClickListener(v -> {
                    ArrayList<Anime> chTitles = new ArrayList<>();
                    for (Anime item : results) {
                        if (TsuyuTheme.channelName(item).equalsIgnoreCase(chName)) chTitles.add(item);
                    }
                    if (chTitles.isEmpty()) chTitles.add(a);
                    TsuyuChrome.showChannelWallSheet(activity, chName, chTitles, () -> {
                        TsuyuMotion.animateSubscribe(cb.channelSubscribe, TsuyuTheme.isSubscribed(activity, chName), true);
                    });
                });
            } else if (h instanceof HeaderVH) {
                ((HeaderVH) h).b.gridHeaderTitle.setText(r.label);
            } else if (h instanceof GridVH) {
                TsuyuChrome.bindGridVideo(((GridVH) h).b, activity, r.anime, query);
            } else if (h instanceof FooterVH) {
                ItemFeedFooterBinding fb = ((FooterVH) h).b;
                boolean isMore = "more".equals(r.label);
                fb.footerProgress.setVisibility(isMore ? View.VISIBLE : View.GONE);
                fb.footerProgress.setIndeterminateTintList(ColorStateList.valueOf(TsuyuTheme.accent()));
                fb.footerMessage.setVisibility(isMore ? View.GONE : View.VISIBLE);
                fb.footerMessage.setText("Ничего не найдено по запросу");
                fb.footerRetry.setVisibility(View.GONE);
            }
        }
    }

    private static final class HistoryVH extends RecyclerView.ViewHolder {
        final ItemSearchHistoryBinding b;
        HistoryVH(ItemSearchHistoryBinding b) { super(b.getRoot()); this.b = b; }
    }
    private static final class ChannelVH extends RecyclerView.ViewHolder {
        final ItemSearchChannelBinding b;
        ChannelVH(ItemSearchChannelBinding b) { super(b.getRoot()); this.b = b; }
    }
    private static final class HeaderVH extends RecyclerView.ViewHolder {
        final ItemSearchGridHeaderBinding b;
        HeaderVH(ItemSearchGridHeaderBinding b) { super(b.getRoot()); this.b = b; }
    }
    private static final class GridVH extends RecyclerView.ViewHolder {
        final ItemGridVideoBinding b;
        GridVH(ItemGridVideoBinding b) { super(b.getRoot()); this.b = b; }
    }
    private static final class GridSkelVH extends RecyclerView.ViewHolder {
        GridSkelVH(ItemGridSkeletonBinding b) { super(b.getRoot()); }
    }
    private static final class FooterVH extends RecyclerView.ViewHolder {
        final ItemFeedFooterBinding b;
        FooterVH(ItemFeedFooterBinding b) { super(b.getRoot()); this.b = b; }
    }
}
