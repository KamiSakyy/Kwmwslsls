package com.tsuyu.line;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.tabs.TabLayout;
import com.tsuyu.line.databinding.ItemFeedCardBinding;
import com.tsuyu.line.databinding.ItemFeedFooterBinding;
import com.tsuyu.line.databinding.ItemFeedSkeletonBinding;
import com.tsuyu.line.databinding.ViewHomeFeedBinding;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Future;

public final class HomeFeedView extends LinearLayout {
    private static final String[] TABS = {"Главная", "Онгоинги", "Фильмы", "Новинки"};

    private static final class TabState {
        final ArrayList<Anime> items = new ArrayList<>();
        int page = 0;
        boolean hasMore = true;
        boolean loading = false;
        boolean loadedOnce = false;
    }

    private final Activity activity;
    private final ViewHomeFeedBinding b;
    private final TabState[] states = new TabState[TABS.length];
    private final FeedAdapter adapter;
    private final GridLayoutManager layoutManager;
    private int activeTab = 0;
    private int generation = 0;
    private int refreshCount = 0;
    private Future<?> activeTask;
    private boolean suppressTabEvent;
    private RecyclerView.OnScrollListener navScrollListener;

    public HomeFeedView(Activity a) {
        super(a);
        this.activity = a;
        setOrientation(VERTICAL);
        b = ViewHomeFeedBinding.inflate(LayoutInflater.from(a), this, true);
        for (int i = 0; i < TABS.length; i++) {
            states[i] = new TabState();
            b.homeTabs.addTab(b.homeTabs.newTab().setText(TABS[i]));
        }
        TsuyuMotion.styleTabLayout(b.homeTabs, TsuyuTheme.accent(), false);
        b.homeTabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                if (!suppressTabEvent && tab != null) {
                    TsuyuMotion.hapticTick(b.homeTabs);
                    selectTab(tab.getPosition());
                }
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {
                if (tab != null && tab.getPosition() == activeTab) {
                    b.homeRecycler.smoothScrollToPosition(0);
                }
            }
        });

        int span = TsuyuMotion.feedSpan(a);
        layoutManager = new GridLayoutManager(a, span);
        adapter = new FeedAdapter(a, this::refreshVisibleMeta, () -> loadTab(activeTab, true));
        layoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int position) {
                return adapter.isFullWidth(position) ? layoutManager.getSpanCount() : 1;
            }
        });
        b.homeRecycler.setLayoutManager(layoutManager);
        b.homeRecycler.setAdapter(adapter);
        b.homeRecycler.setItemAnimator(null);
        b.homeRecycler.setHasFixedSize(false);
        b.homeRecycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy <= 0) return;
                int last = layoutManager.findLastVisibleItemPosition();
                int total = adapter.getItemCount();
                TabState st = states[activeTab];
                if (!st.loading && st.hasMore && total > 0 && last >= total - 4) {
                    loadTab(activeTab, false);
                }
            }
        });

        b.homeSwipe.setColorSchemeColors(TsuyuTheme.accent());
        b.homeSwipe.setProgressBackgroundColorSchemeColor(TsuyuTheme.cardColor());
        b.homeSwipe.setOnRefreshListener(() -> {
            if (activeTab == 0) {
                refreshCount++;
                YoruBrain.bumpSessionSalt();
            }
            loadTab(activeTab, true);
        });

        TsuyuTheme.applyCustomFont(this);
        hydrateSeedAsync(0);
        loadTab(0, true);
    }

    public void attachNavController(TsuyuChrome.NavController nav) {
        if (navScrollListener != null) b.homeRecycler.removeOnScrollListener(navScrollListener);
        if (nav != null) {
            navScrollListener = TsuyuChrome.autoHideScrollListener(nav);
            b.homeRecycler.addOnScrollListener(navScrollListener);
        }
    }

    public int activeTab() {
        return activeTab;
    }

    public void selectTab(int index) {
        if (index < 0 || index >= TABS.length) return;
        if (index == activeTab && states[index].loadedOnce) {
            b.homeRecycler.smoothScrollToPosition(0);
            return;
        }
        activeTab = index;
        suppressTabEvent = true;
        TabLayout.Tab tab = b.homeTabs.getTabAt(index);
        if (tab != null && !tab.isSelected()) tab.select();
        suppressTabEvent = false;
        TabState st = states[activeTab];
        if (st.items.isEmpty()) hydrateSeedAsync(activeTab);
        int mode = st.loading && st.items.isEmpty()
                ? FeedAdapter.MODE_LOADING
                : (st.loading ? FeedAdapter.MODE_MORE : FeedAdapter.MODE_IDLE);
        adapter.submit(st.items, mode);
        b.homeRecycler.scrollToPosition(0);
        if (!st.loadedOnce) {
            loadTab(activeTab, true);
        }
    }

    public void refreshVisibleMeta() {
        TsuyuMotion.styleTabLayout(b.homeTabs, TsuyuTheme.accent(), false);
        b.homeSwipe.setColorSchemeColors(TsuyuTheme.accent());
        int span = TsuyuMotion.feedSpan(activity);
        if (layoutManager.getSpanCount() != span) {
            layoutManager.setSpanCount(span);
        }
        adapter.notifyItemRangeChanged(0, adapter.getItemCount());
    }

    public void destroy() {
        generation++;
        if (activeTask != null) {
            activeTask.cancel(true);
            activeTask = null;
        }
    }

    private void hydrateSeedAsync(int tabIndex) {
        final int salt = refreshCount;
        App app = App.app();
        if (app == null || app.io == null) return;
        app.io.execute(() -> {
            try {
                List<Anime> seed = new ArrayList<>();
                if (tabIndex == 0) {
                    seed.addAll(YoruBrain.shelf("forYou", 20));
                    if (seed.size() < 10) seed.addAll(YoruBrain.rankFeed(app.api.seed(), salt, true));
                } else if (tabIndex == 1) {
                    seed.addAll(YoruBrain.shelf("ongoing", 16));
                } else if (tabIndex == 2) {
                    seed.addAll(YoruBrain.shelf("movies", 16));
                } else {
                    for (Anime a : YoruBrain.visible(app.api.seed())) {
                        if (a.score >= 7.8) seed.add(a);
                    }
                }
                List<Anime> clean = TsuyuTheme.uniqueAnime(YoruBrain.visible(seed));
                if (clean.isEmpty()) return;
                app.main.post(() -> {
                    if (!Ui.isAlive(activity)) return;
                    TabState st = states[tabIndex];
                    if (st.loadedOnce || !st.items.isEmpty()) return;
                    st.items.addAll(clean);
                    if (tabIndex == activeTab) {
                        adapter.submit(st.items, st.loading ? FeedAdapter.MODE_MORE : FeedAdapter.MODE_IDLE);
                    }
                });
            } catch (Throwable ignored) {}
        });
    }

    private ApiRepository.Filter filterFor(int tabIndex) {
        ApiRepository.Filter f = new ApiRepository.Filter();
        if (tabIndex == 1) {
            f.status = "ongoing";
            f.sort = "POPULARITY";
        } else if (tabIndex == 2) {
            f.type = "MOVIE";
            f.sort = "RATING_DESC";
        } else if (tabIndex == 3) {
            f.status = "released";
            f.sort = "RATING_DESC";
        } else {
            f.sort = "POPULARITY";
        }
        return f;
    }

    private void loadTab(int tabIndex, boolean reset) {
        TabState st = states[tabIndex];
        if (st.loading && !reset) return;
        if (reset) {
            st.page = 0;
            st.hasMore = true;
            if (activeTask != null) activeTask.cancel(true);
        }
        if (!st.hasMore) {
            b.homeSwipe.setRefreshing(false);
            return;
        }
        st.loading = true;
        final int nextPage = st.page + 1;
        final int gen = ++generation;
        if (tabIndex == activeTab) {
            adapter.submit(st.items, st.items.isEmpty() ? FeedAdapter.MODE_LOADING : FeedAdapter.MODE_MORE);
        }
        final int salt = refreshCount;
        activeTask = App.app().io.submit(() -> {
            try {
                ArrayList<Anime> collected = new ArrayList<>();
                boolean hasMore = false;
                if (tabIndex == 0) {
                    int basePage = nextPage + (salt % 6);
                    ApiRepository.Filter fPop = new ApiRepository.Filter();
                    fPop.sort = ((salt + nextPage) % 2 == 0) ? "POPULARITY" : "RATING_DESC";
                    Anime.Page p1 = App.app().api.catalog("yoru", "", basePage, fPop);
                    if (p1 != null) {
                        collected.addAll(p1.items);
                        hasMore = p1.more && !p1.items.isEmpty();
                    }
                    if (nextPage <= 4) {
                        ArrayList<String> top = YoruBrain.topGenres(4);
                        if (!top.isEmpty()) {
                            String gid = YoruBrain.genreIdForName(top.get((salt + nextPage - 1) % top.size()));
                            if (!gid.isEmpty()) {
                                ApiRepository.Filter fg = new ApiRepository.Filter();
                                fg.genre = gid;
                                fg.sort = ((salt + nextPage) % 2 == 0) ? "RATING_DESC" : "POPULARITY";
                                try {
                                    Anime.Page pg = App.app().api.catalog(Src.u(129), "", 1 + ((salt + nextPage - 1) % 5), fg);
                                    if (pg != null && !pg.items.isEmpty()) {
                                        collected.addAll(pg.items);
                                        hasMore = true;
                                    }
                                } catch (Throwable ignored) {}
                            }
                        } else if (nextPage == 1) {
                            ApiRepository.Filter fAlt = new ApiRepository.Filter();
                            fAlt.sort = "RATING_DESC";
                            try {
                                Anime.Page p2 = App.app().api.catalog("yoru", "", 1 + ((salt + 1) % 5), fAlt);
                                if (p2 != null && !p2.items.isEmpty()) {
                                    collected.addAll(p2.items);
                                    hasMore = true;
                                }
                            } catch (Throwable ignored) {}
                        }
                    }
                    collected = YoruBrain.rankFeed(collected, salt * 31 + nextPage, false);
                } else {
                    Anime.Page page = App.app().api.catalog("yoru", "", nextPage, filterFor(tabIndex));
                    if (page != null) {
                        collected.addAll(YoruBrain.visible(page.items));
                        hasMore = page.more && !page.items.isEmpty();
                    }
                }
                final List<Anime> incoming = collected;
                final boolean finalHasMore = hasMore;
                App.app().main.post(() -> {
                    st.loading = false;
                    if (gen != generation || !Ui.isAlive(activity)) return;
                    b.homeSwipe.setRefreshing(false);
                    st.loadedOnce = true;
                    st.page = nextPage;
                    st.hasMore = finalHasMore;
                    if (reset && !incoming.isEmpty()) {
                        st.items.clear();
                        st.items.addAll(TsuyuTheme.uniqueAnime(incoming));
                    } else if (!incoming.isEmpty()) {
                        ArrayList<Anime> merged = new ArrayList<>(st.items);
                        merged.addAll(incoming);
                        st.items.clear();
                        st.items.addAll(TsuyuTheme.uniqueAnime(merged));
                    }
                    if (tabIndex == activeTab) {
                        adapter.submit(st.items, st.items.isEmpty() ? FeedAdapter.MODE_EMPTY : FeedAdapter.MODE_IDLE);
                    }
                });
            } catch (Throwable t) {
                App.app().main.post(() -> {
                    st.loading = false;
                    if (gen != generation || !Ui.isAlive(activity)) return;
                    b.homeSwipe.setRefreshing(false);
                    if (tabIndex == activeTab) {
                        adapter.submit(st.items, st.items.isEmpty() ? FeedAdapter.MODE_ERROR : FeedAdapter.MODE_IDLE);
                    }
                });
            }
        });
    }

    public static final class FeedAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        public static final int MODE_IDLE = 0;
        public static final int MODE_LOADING = 1;
        public static final int MODE_MORE = 2;
        public static final int MODE_EMPTY = 3;
        public static final int MODE_ERROR = 4;

        private static final int TYPE_CARD = 1;
        private static final int TYPE_SKELETON = 2;
        private static final int TYPE_FOOTER = 3;
        private static final int SKELETON_COUNT = 3;

        private final Activity activity;
        private final Runnable onChanged;
        private final Runnable onRetry;
        private final ArrayList<Anime> items = new ArrayList<>();
        private int mode = MODE_IDLE;

        public FeedAdapter(Activity a, Runnable onChanged, Runnable onRetry) {
            this.activity = a;
            this.onChanged = onChanged;
            this.onRetry = onRetry;
        }

        public void submit(List<Anime> rows, int newMode) {
            final ArrayList<Anime> oldList = new ArrayList<>(items);
            final int oldMode = mode;
            final ArrayList<Anime> nextList = rows == null ? new ArrayList<>() : new ArrayList<>(rows);
            DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return countFor(oldList.size(), oldMode); }
                @Override public int getNewListSize() { return countFor(nextList.size(), newMode); }
                @Override public boolean areItemsTheSame(int op, int np) {
                    int ot = typeFor(op, oldList.size(), oldMode);
                    int nt = typeFor(np, nextList.size(), newMode);
                    if (ot != nt) return false;
                    if (ot == TYPE_SKELETON) return op == np;
                    if (ot == TYPE_FOOTER) return true;
                    return Objects.equals(oldList.get(op).key(), nextList.get(np).key());
                }
                @Override public boolean areContentsTheSame(int op, int np) {
                    int ot = typeFor(op, oldList.size(), oldMode);
                    if (ot == TYPE_SKELETON) return true;
                    if (ot == TYPE_FOOTER) return oldMode == newMode;
                    Anime oa = oldList.get(op);
                    Anime na = nextList.get(np);
                    return Objects.equals(oa.title, na.title)
                            && Objects.equals(oa.poster, na.poster)
                            && oa.episodesAired == na.episodesAired
                            && oa.score == na.score;
                }
            });
            items.clear();
            items.addAll(nextList);
            mode = newMode;
            diff.dispatchUpdatesTo(this);
        }

        private static int countFor(int size, int m) {
            if (size == 0 && m == MODE_LOADING) return SKELETON_COUNT;
            if (m == MODE_MORE || (size == 0 && (m == MODE_EMPTY || m == MODE_ERROR))) return size + 1;
            return size;
        }

        private static int typeFor(int pos, int size, int m) {
            if (size == 0 && m == MODE_LOADING) return TYPE_SKELETON;
            if (pos < size) return TYPE_CARD;
            return TYPE_FOOTER;
        }

        public boolean isFullWidth(int position) {
            return getItemViewType(position) != TYPE_CARD;
        }

        @Override public int getItemCount() { return countFor(items.size(), mode); }
        @Override public int getItemViewType(int position) { return typeFor(position, items.size(), mode); }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inf = LayoutInflater.from(parent.getContext());
            if (viewType == TYPE_SKELETON) return new SkeletonHolder(ItemFeedSkeletonBinding.inflate(inf, parent, false));
            if (viewType == TYPE_FOOTER) return new FooterHolder(ItemFeedFooterBinding.inflate(inf, parent, false));
            return new FeedHolder(ItemFeedCardBinding.inflate(inf, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (holder instanceof FeedHolder) {
                TsuyuChrome.bindFeedCard(((FeedHolder) holder).b, activity, items.get(position), onChanged, position);
            } else if (holder instanceof FooterHolder) {
                FooterHolder fh = (FooterHolder) holder;
                fh.b.footerProgress.setVisibility(mode == MODE_MORE ? View.VISIBLE : View.GONE);
                fh.b.footerProgress.setIndeterminateTintList(ColorStateList.valueOf(TsuyuTheme.accent()));
                if (mode == MODE_ERROR) {
                    fh.b.footerMessage.setVisibility(View.VISIBLE);
                    fh.b.footerMessage.setText("Не удалось загрузить ленту");
                    fh.b.footerRetry.setVisibility(View.VISIBLE);
                    fh.b.footerRetry.setBackgroundTintList(ColorStateList.valueOf(TsuyuTheme.accent()));
                    fh.b.footerRetry.setTextColor(TsuyuTheme.onAccent(TsuyuTheme.accent()));
                    fh.b.footerRetry.setOnClickListener(v -> { if (onRetry != null) onRetry.run(); });
                } else if (mode == MODE_EMPTY) {
                    fh.b.footerMessage.setVisibility(View.VISIBLE);
                    fh.b.footerMessage.setText("Здесь пока пусто");
                    fh.b.footerRetry.setVisibility(View.GONE);
                } else {
                    fh.b.footerMessage.setVisibility(View.GONE);
                    fh.b.footerRetry.setVisibility(View.GONE);
                }
            }
        }
    }

    private static final class SkeletonHolder extends RecyclerView.ViewHolder {
        SkeletonHolder(ItemFeedSkeletonBinding b) { super(b.getRoot()); }
    }

    private static final class FooterHolder extends RecyclerView.ViewHolder {
        final ItemFeedFooterBinding b;
        FooterHolder(ItemFeedFooterBinding b) { super(b.getRoot()); this.b = b; }
    }

    private static final class FeedHolder extends RecyclerView.ViewHolder {
        final ItemFeedCardBinding b;
        FeedHolder(ItemFeedCardBinding b) { super(b.getRoot()); this.b = b; }
    }
}
