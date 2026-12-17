package com.tsuyu.line;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.tabs.TabLayout;
import com.tsuyu.line.databinding.ItemSubAvatarBinding;
import com.tsuyu.line.databinding.ViewSubscriptionsBinding;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public final class SubscriptionsView extends LinearLayout {
    public interface Host {
        void openCatalog();
        void onSubTabChanged(int index);
    }

    public static final int SUB_FEED = 0;
    public static final int SUB_COLLECTION = 1;
    public static final int SUB_DOWNLOADS = 2;
    private static final String[] TABS = {"Подписки", "Коллекция", "Загрузки"};

    private final Activity activity;
    private final Host host;
    private final ViewSubscriptionsBinding b;
    private final HomeFeedView.FeedAdapter adapter;
    private final AvatarAdapter avatarAdapter;
    private final GridLayoutManager layoutManager;
    private CollectionView collectionView;
    private DownloadsScreen downloadsView;
    private TsuyuChrome.NavController navController;
    private int activeSubTab = SUB_FEED;
    private boolean suppressTabEvent;
    private RecyclerView.OnScrollListener navScrollListener;

    public SubscriptionsView(Activity a, Host host) {
        super(a);
        this.activity = a;
        this.host = host;
        setOrientation(VERTICAL);
        b = ViewSubscriptionsBinding.inflate(LayoutInflater.from(a), this, true);

        for (String t : TABS) b.subsTabs.addTab(b.subsTabs.newTab().setText(t));
        TsuyuMotion.styleTabLayout(b.subsTabs, TsuyuTheme.accent(), false);
        b.subsTabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                if (suppressTabEvent || tab == null) return;
                int idx = tab.getPosition();
                if (idx == activeSubTab) return;
                TsuyuMotion.hapticTick(b.subsTabs);
                showSubTab(idx, true);
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });

        avatarAdapter = new AvatarAdapter();
        b.subsAvatars.setLayoutManager(new LinearLayoutManager(a, LinearLayoutManager.HORIZONTAL, false));
        b.subsAvatars.setAdapter(avatarAdapter);

        layoutManager = new GridLayoutManager(a, TsuyuMotion.feedSpan(a));
        adapter = new HomeFeedView.FeedAdapter(a, this::refresh, this::refresh);
        layoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int position) {
                return adapter.isFullWidth(position) ? layoutManager.getSpanCount() : 1;
            }
        });
        b.subsRecycler.setLayoutManager(layoutManager);
        b.subsRecycler.setAdapter(adapter);
        b.subsRecycler.setItemAnimator(null);

        b.subsOpenCatalog.setOnClickListener(v -> {
            if (host != null) host.openCatalog();
        });

        TsuyuTheme.applyCustomFont(this);
        refresh();
    }

    public void attachNavController(TsuyuChrome.NavController nav) {
        this.navController = nav;
        if (navScrollListener != null) b.subsRecycler.removeOnScrollListener(navScrollListener);
        if (nav != null) {
            navScrollListener = TsuyuChrome.autoHideScrollListener(nav);
            b.subsRecycler.addOnScrollListener(navScrollListener);
        }
        if (collectionView != null) collectionView.attachNavController(nav);
        if (downloadsView != null) downloadsView.attachNavController(nav);
    }

    public int activeSubTab() {
        return activeSubTab;
    }

    public String currentTitle() {
        if (activeSubTab == SUB_COLLECTION) return "Коллекция";
        if (activeSubTab == SUB_DOWNLOADS) return "Загрузки";
        return "Подписки";
    }

    public void selectSubTab(int index) {
        int clamped = Math.max(SUB_FEED, Math.min(SUB_DOWNLOADS, index));
        suppressTabEvent = true;
        TabLayout.Tab t = b.subsTabs.getTabAt(clamped);
        if (t != null && !t.isSelected()) t.select();
        suppressTabEvent = false;
        showSubTab(clamped, false);
    }

    private void showSubTab(int index, boolean animate) {
        activeSubTab = index;
        if (index == SUB_COLLECTION && collectionView == null) {
            collectionView = new CollectionView(activity, () -> {
                if (host != null) host.openCatalog();
            });
            collectionView.attachNavController(navController);
            collectionView.setVisibility(GONE);
            b.subsPageHost.addView(collectionView, new FrameLayout.LayoutParams(-1, -1));
        } else if (index == SUB_DOWNLOADS && downloadsView == null) {
            downloadsView = new DownloadsScreen(activity);
            downloadsView.attachNavController(navController);
            downloadsView.setVisibility(GONE);
            b.subsPageHost.addView(downloadsView, new FrameLayout.LayoutParams(-1, -1));
        }

        View target = index == SUB_COLLECTION ? collectionView : (index == SUB_DOWNLOADS ? downloadsView : b.subsPageFeed);
        if (b.subsPageFeed != target) b.subsPageFeed.setVisibility(GONE);
        if (collectionView != null && collectionView != target) collectionView.setVisibility(GONE);
        if (downloadsView != null && downloadsView != target) downloadsView.setVisibility(GONE);
        if (target != null) {
            if (animate) TsuyuMotion.crossfadeEnter(target);
            else {
                target.setAlpha(1f);
                target.setVisibility(VISIBLE);
            }
        }
        if (navController != null) navController.setHiddenByScroll(false);
        if (index == SUB_COLLECTION && collectionView != null) collectionView.refresh();
        else if (index == SUB_DOWNLOADS && downloadsView != null) {
            downloadsView.applyTheme();
            downloadsView.refreshNow();
        } else {
            refreshFeed();
        }
        if (host != null) host.onSubTabChanged(index);
    }

    public void refresh() {
        TsuyuMotion.styleTabLayout(b.subsTabs, TsuyuTheme.accent(), false);
        if (activeSubTab == SUB_COLLECTION && collectionView != null) {
            collectionView.refresh();
        } else if (activeSubTab == SUB_DOWNLOADS && downloadsView != null) {
            downloadsView.applyTheme();
            downloadsView.refreshNow();
        } else {
            refreshFeed();
        }
    }

    private void refreshFeed() {
        int accent = TsuyuTheme.accent();
        b.subsOpenCatalog.setBackgroundTintList(ColorStateList.valueOf(accent));
        b.subsOpenCatalog.setTextColor(TsuyuTheme.onAccent(accent));
        TsuyuMotion.applyButtonRadius(b.subsOpenCatalog, activity, 14f);
        int span = TsuyuMotion.feedSpan(activity);
        if (layoutManager.getSpanCount() != span) layoutManager.setSpanCount(span);

        Set<String> subs = TsuyuTheme.subscriptions(activity);
        LinkedHashMap<String, Anime> feedMap = new LinkedHashMap<>();
        try {
            for (Anime a : YoruBrain.newEpisodes(20)) {
                if (a != null && Anime.valid(a)) feedMap.put(a.key(), a);
            }
            for (Anime a : App.app().store.favorites("watching", "")) {
                if (a != null && Anime.valid(a)) feedMap.putIfAbsent(a.key(), a);
            }
            if (!subs.isEmpty()) {
                for (Anime a : App.app().api.seed()) {
                    if (a == null || !Anime.valid(a)) continue;
                    String ch = TsuyuTheme.channelName(a).toLowerCase(Locale.ROOT);
                    if (subs.contains(ch)) feedMap.putIfAbsent(a.key(), a);
                }
            }
            for (Anime a : App.app().store.favorites()) {
                if (a != null && Anime.valid(a)) feedMap.putIfAbsent(a.key(), a);
            }
        } catch (Throwable ignored) {}

        List<Anime> rows = TsuyuTheme.uniqueAnime(new ArrayList<>(feedMap.values()));
        if (rows.isEmpty()) {
            b.subsAvatars.setVisibility(View.GONE);
            b.subsEmpty.setVisibility(View.VISIBLE);
            TsuyuMotion.animateFloat(b.subsEmptyIcon);
            adapter.submit(rows, HomeFeedView.FeedAdapter.MODE_IDLE);
            avatarAdapter.submit(new ArrayList<>());
            return;
        }
        b.subsEmpty.setVisibility(View.GONE);
        b.subsAvatars.setVisibility(View.VISIBLE);
        avatarAdapter.submit(rows.subList(0, Math.min(rows.size(), 15)));
        avatarAdapter.notifyItemRangeChanged(0, avatarAdapter.getItemCount());
        adapter.submit(rows, HomeFeedView.FeedAdapter.MODE_IDLE);
        adapter.notifyItemRangeChanged(0, adapter.getItemCount());
    }

    private final class AvatarAdapter extends RecyclerView.Adapter<AvatarVH> {
        private final ArrayList<Anime> items = new ArrayList<>();

        void submit(List<Anime> next) {
            ArrayList<Anime> old = new ArrayList<>(items);
            DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return old.size(); }
                @Override public int getNewListSize() { return next.size(); }
                @Override public boolean areItemsTheSame(int op, int np) {
                    return Objects.equals(old.get(op).key(), next.get(np).key());
                }
                @Override public boolean areContentsTheSame(int op, int np) {
                    return old.get(op).ongoing() == next.get(np).ongoing()
                            && Objects.equals(old.get(op).poster, next.get(np).poster);
                }
            });
            items.clear();
            items.addAll(next);
            diff.dispatchUpdatesTo(this);
        }

        @NonNull
        @Override
        public AvatarVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new AvatarVH(ItemSubAvatarBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull AvatarVH h, int position) {
            Anime a = items.get(position);
            int accent = TsuyuTheme.accent();
            if (TsuyuTheme.isSquareStyle(activity)) {
                h.b.subRing.setBackground(TsuyuTheme.box(activity, TsuyuTheme.cardColor(), a.ongoing() ? accent : TsuyuTheme.lineColor(), 10f, 1.8f));
            } else {
                h.b.subRing.setBackground(TsuyuTheme.circle(activity, TsuyuTheme.cardColor(), a.ongoing() ? accent : TsuyuTheme.lineColor(), 1.8f));
            }
            TsuyuMotion.applyAvatarShape(h.b.subImg, activity);
            App.app().images.load(h.b.subImg, a);
            h.b.subName.setText(YoruBrain.title(a));
            TsuyuMotion.ripplePress(h.b.subAvatarRoot);
            h.b.subAvatarRoot.setOnClickListener(v -> Ui.openDetails(activity, a, h.b.subImg));
        }

        @Override public int getItemCount() { return items.size(); }
    }

    private static final class AvatarVH extends RecyclerView.ViewHolder {
        final ItemSubAvatarBinding b;
        AvatarVH(ItemSubAvatarBinding b) { super(b.getRoot()); this.b = b; }
    }
}
