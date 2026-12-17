package com.tsuyu.line;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.*;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.ScaleGestureDetector;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.DiffUtil;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.tabs.TabLayout;
import com.tsuyu.line.databinding.ActivityClipsBinding;
import com.tsuyu.line.databinding.ItemClipBinding;
import com.tsuyu.line.databinding.ViewClipsTopBarBinding;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;
import org.json.JSONObject;
import java.util.*;
import java.util.concurrent.Executors;

public final class A5 extends AppCompatActivity {
    private ActivityClipsBinding vb;
    private ViewClipsTopBarBinding topVb;
    private TsuyuChrome.NavController navCtrl;
    private FrameLayout root;
    private PlayerView playerView;
    private RecyclerView recycler;
    private ClipAdapter adapter;
    private LinearLayoutManager layoutManager;
    private PagerSnapHelper snapHelper;
    private ExoPlayer player;
    private final ArrayList<ClipServer.Clip> clips = new ArrayList<>();
    private int currentPosition = -1;
    private boolean autoScroll = false; // By default disabled
    private boolean isMuted = false;
    private boolean isZoomMode = false; // By default NOT expanded (Fit mode)
    private boolean destroyed = false;
    private boolean uiOverlayVisible = true;
    private View topBar;
    private LinearLayout bottomNav;
    private int clipsTab = 0;
    private int statusInset = 0;
    private final Handler progressHandler = new Handler(Looper.getMainLooper());
    private ClipHolder currentHolder;

    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            if (destroyed || player == null || currentHolder == null) return;
            if (currentPosition >= 0 && currentPosition < clips.size()) {
                ClipServer.Clip clip = clips.get(currentPosition);
                long pos = player.getCurrentPosition();
                long dur = clip.durationSec * 1000L;
                if (dur > 0 && currentHolder.progressBar != null) {
                    long elapsed = Math.max(0, pos - clip.startMs);
                    int percent = (int) Math.min(100, Math.max(0, (elapsed * 100L) / dur));
                    currentHolder.progressBar.setProgressCompat(percent, true);
                }
                if (clip.endMs > clip.startMs && pos >= clip.endMs) {
                    if (autoScroll) {
                        ensureClipsBuffer();
                        if (currentPosition + 1 < clips.size()) {
                            recycler.smoothScrollToPosition(currentPosition + 1);
                        }
                    } else {
                        player.seekTo(clip.startMs);
                        player.play();
                    }
                }
            }
            progressHandler.postDelayed(this, 100);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!Ui.allow(this)) return;

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Ui.refreshTheme(this);
        TsuyuMotion.applyEdgeToEdge(this);
        vb = ActivityClipsBinding.inflate(getLayoutInflater());
        setContentView(vb.getRoot());
        root = vb.clipsStage;
        bottomNav = vb.bottomNav.getRoot();
        navCtrl = new TsuyuChrome.NavController(vb.bottomNav, null, idx -> TsuyuChrome.navigateFromSecondary(this, idx));
        navCtrl.syncMode(this);
        navCtrl.update(TsuyuChrome.NAV_CLIPS, TsuyuTheme.unreadAlertsCount() > 0);
        ViewCompat.setOnApplyWindowInsetsListener(vb.clipsOuter, (v, insets) -> {
            androidx.core.graphics.Insets sb = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            statusInset = sb.top;
            bottomNav.setPadding(sb.left, 0, sb.right, sb.bottom);
            if (topBar != null) {
                topBar.setPadding(Ui.dp(this, 12), statusInset + Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(vb.clipsOuter);
        TsuyuMotion.installBackBridge(this);

        initPlayer();
        initRecycler();
        initTopBar();

        loadInitialClips();
    }

    private void initPlayer() {
        player = PlaybackEngine.buildPlayer(this, PlaybackEngine.Profile.FEED);

        playerView = new PlayerView(this);
        playerView.setUseController(false);
        playerView.setKeepContentOnPlayerReset(true);
        playerView.setShutterBackgroundColor(Color.TRANSPARENT);
        playerView.setResizeMode(isZoomMode ? AspectRatioFrameLayout.RESIZE_MODE_ZOOM : AspectRatioFrameLayout.RESIZE_MODE_FIT);
        playerView.setPlayer(player);
        root.addView(playerView, new FrameLayout.LayoutParams(-1, -1));

        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (currentHolder != null) {
                    currentHolder.buffering.setVisibility(state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                }
                if (state == Player.STATE_READY) {
                    if (currentHolder != null) {
                        if (currentHolder.poster != null) currentHolder.poster.setVisibility(View.GONE);
                        if (currentHolder.buffering != null) currentHolder.buffering.setVisibility(View.GONE);
                    }
                }
                if (state == Player.STATE_ENDED) {
                    if (autoScroll) {
                        ensureClipsBuffer();
                        if (currentPosition + 1 < clips.size()) {
                            recycler.smoothScrollToPosition(currentPosition + 1);
                        }
                    } else {
                        player.seekTo(0);
                        player.play();
                    }
                }
            }

            @Override
            public void onRenderedFirstFrame() {
                if (currentHolder != null) {
                    if (currentHolder.poster != null) currentHolder.poster.setVisibility(View.GONE);
                    if (currentHolder.buffering != null) currentHolder.buffering.setVisibility(View.GONE);
                }
            }

            @Override
            public void onPlayerError(androidx.media3.common.PlaybackException error) {
                if (currentHolder != null && currentHolder.buffering != null) {
                    currentHolder.buffering.setVisibility(View.GONE);
                }
                ensureClipsBuffer();
                if (currentPosition + 1 < clips.size()) {
                    recycler.smoothScrollToPosition(currentPosition + 1);
                } else {
                    fetchMoreClips(true);
                }
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                if (currentHolder != null && currentHolder.playPauseCenter != null) {
                    if (!isPlaying) {
                        currentHolder.playPauseCenter.animate().cancel();
                        currentHolder.playPauseCenter.setVisibility(View.VISIBLE);
                        currentHolder.playPauseCenter.setAlpha(1f);
                        TsuyuMotion.springPop(currentHolder.playPauseCenter, 0.78f);
                    } else {
                        TsuyuMotion.fadeOut(currentHolder.playPauseCenter, 200L, null);
                    }
                }
            }
        });
    }

    private void initRecycler() {
        recycler = new RecyclerView(this);
        layoutManager = new LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false);
        recycler.setLayoutManager(layoutManager);
        recycler.setItemViewCacheSize(0);

        snapHelper = new PagerSnapHelper();
        snapHelper.attachToRecyclerView(recycler);

        adapter = new ClipAdapter();
        recycler.setAdapter(adapter);

        recycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                int total = adapter != null ? adapter.getItemCount() : 0;
                int last = layoutManager != null ? layoutManager.findLastVisibleItemPosition() : -1;
                if (total > 0 && last >= total - 3) {
                    ensureClipsBuffer();
                }
            }

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    hideNavigationBar();
                    checkActiveSnap();
                }
            }
        });

        root.addView(recycler, new FrameLayout.LayoutParams(-1, -1));
    }

    public void setOverlayVisible(boolean visible) {
        if (uiOverlayVisible == visible) return;
        uiOverlayVisible = visible;
        if (topBar != null) {
            if (visible) TsuyuMotion.fadeIn(topBar, 220L);
            else TsuyuMotion.fadeOut(topBar, 220L, null);
        }
        if (currentHolder != null) {
            currentHolder.setOverlayVisible(visible);
        }
    }

    private void showVoiceDialog() {
        String[] voices = new String[]{
                "Все озвучки",
                Src.u(139),
                "Dream Cast",
                "StudioBand",
                "SHIZA Project",
                Src.u(143),
                Src.u(142),
                "AniFilm",
                Src.u(147),
                "JAM",
                "Субтитры",
                "Дубляж"
        };
        String current = ClipServer.get().getVoiceFilter();
        int sel = 0;
        for (int i = 1; i < voices.length; i++) {
            if (ApiRepository.voiceMatches(current, voices[i])) {
                sel = i;
                break;
            }
        }
        Dialog d = Ui.singleChoice(this, "Выбор озвучки", voices, sel, null, pos -> onVoiceSelected(pos == 0 ? "" : voices[pos]));
        if (d != null) d.setOnDismissListener(di -> hideNavigationBar());
    }

    private void onVoiceSelected(String voice) {
        ClipServer.get().setVoiceFilter(voice);
        adapter.clearAll();
        currentPosition = -1;
        if (player != null) {
            player.stop();
            player.clearMediaItems();
        }
        initTopBar();
        Ui.toast(this, voice.isEmpty() ? "Все озвучки" : "Озвучка: " + voice);
        loadInitialClips();
    }

    private void showAnimeSearchDialog() {
        final Dialog[] ref = new Dialog[1];
        LinearLayout box = Ui.column(this);

        Anime currentTarget = ClipServer.get().getTargetAnime();
        if (currentTarget != null) {
            LinearLayout banner = Ui.row(this);
            banner.setGravity(Gravity.CENTER_VERTICAL);
            banner.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
            banner.setBackgroundResource(R.drawable.bg_choice_active);

            TextView currLabel = Ui.text(this, "Сейчас: " + YoruBrain.title(currentTarget), 12, Color.WHITE, true);
            currLabel.setMaxLines(1);
            currLabel.setEllipsize(TextUtils.TruncateAt.END);
            banner.addView(currLabel, new LinearLayout.LayoutParams(0, -2, 1));

            TextView resetBtn = Ui.chip(this, "Сбросить ленту", true, () -> {
                if (ref[0] != null) ref[0].dismiss();
                onAnimeSelected(null);
            });
            banner.addView(resetBtn, Ui.lp(this, -2, -2));
            box.addView(banner, Ui.lp(this, -1, -2));
            Ui.space(box, 10);
        }

        LinearLayout searchBox = Ui.row(this);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setBackground(Ui.stroke(Ui.CARD, 12, this));
        searchBox.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 10), 0);

        Ui.Icon sIcon = new Ui.Icon(this, "search");
        sIcon.color = Ui.MUTED;
        searchBox.addView(sIcon, Ui.lp(this, 20, 20));

        EditText edit = new EditText(this);
        edit.setTextColor(Color.WHITE);
        edit.setHintTextColor(Ui.MUTED);
        edit.setHint("Найти тайтл...");
        edit.setSingleLine(true);
        edit.setTextSize(14);
        edit.setBackground(null);
        edit.setPadding(Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12));
        searchBox.addView(edit, new LinearLayout.LayoutParams(0, -2, 1));

        Ui.Icon clearIcon = new Ui.Icon(this, "close");
        clearIcon.color = Ui.MUTED;
        clearIcon.setVisibility(View.GONE);
        clearIcon.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        clearIcon.setOnClickListener(v -> edit.setText(""));
        searchBox.addView(clearIcon, Ui.lp(this, 26, 26));

        box.addView(searchBox, Ui.lp(this, -1, 46));
        Ui.space(box, 12);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout listCol = Ui.column(this);
        scroll.addView(listCol, new LinearLayout.LayoutParams(-1, -2));
        box.addView(scroll, new LinearLayout.LayoutParams(-1, Ui.dp(this, 320)));

        Handler searchH = new Handler(Looper.getMainLooper());
        final Runnable[] searchTask = new Runnable[1];

        edit.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = s == null ? "" : s.toString().trim();
                clearIcon.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                if (searchTask[0] != null) searchH.removeCallbacks(searchTask[0]);

                searchTask[0] = () -> {
                    List<Anime> local = getAnimePreviewList(q);
                    renderAnimeList(listCol, ref[0], local);

                    if (q.length() >= 2) {
                        App app = App.app();
                        if (app != null && app.io != null) {
                            app.io.execute(() -> {
                                try {
                                    Anime.Page p = app.api.catalog("yoru", q, 1, null);
                                    if (p != null && !p.items.isEmpty()) {
                                        searchH.post(() -> {
                                            LinkedHashMap<String, Anime> merged = new LinkedHashMap<>();
                                            for (Anime item : local) merged.put(item.key(), item);
                                            for (Anime item : p.items) {
                                                if (item != null && Anime.valid(item) && YoruBrain.visible(item)) {
                                                    merged.put(item.key(), item);
                                                }
                                            }
                                            renderAnimeList(listCol, ref[0], new ArrayList<>(merged.values()));
                                        });
                                    }
                                } catch (Exception ignored) {}
                            });
                        }
                    }
                };
                searchH.postDelayed(searchTask[0], q.isEmpty() ? 50 : 250);
            }
            public void afterTextChanged(Editable s) {}
        });

        ref[0] = TsuyuChrome.showBottomSheet(this, "Поиск аниме", "Лента будет показывать нарезки только из выбранного тайтла", box, null, null);
        if (ref[0] != null) {
            ref[0].setOnDismissListener(di -> hideNavigationBar());
            renderAnimeList(listCol, ref[0], getAnimePreviewList(""));
        }
    }

    private void renderAnimeList(LinearLayout listCol, Dialog d, List<Anime> list) {
        listCol.removeAllViews();
        if (list == null || list.isEmpty()) {
            TextView empty = Ui.text(this, "Ничего не найдено", 13, Ui.MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(this, 30), 0, 0);
            listCol.addView(empty);
            return;
        }
        for (Anime a : list) {
            if (a == null || !Anime.valid(a)) continue;
            LinearLayout item = Ui.row(this);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(Ui.dp(this, 8), Ui.dp(this, 7), Ui.dp(this, 10), Ui.dp(this, 7));
            item.setBackground(Ui.shape(0x12ffffff, 10, this));

            ImageView poster = new ImageView(this);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            poster.setBackground(Ui.shape(Ui.CARD, 6, this));
            poster.setClipToOutline(true);
            item.addView(poster, Ui.lp(this, 36, 50));
            App.app().images.load(poster, a);

            LinearLayout col = Ui.column(this);
            col.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 8), 0);
            TextView title = Ui.text(this, YoruBrain.title(a), 13, Color.WHITE, true);
            title.setMaxLines(1);
            title.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(title);

            String meta = (a.year > 0 ? a.year + "" : "") + (a.score > 0 ? " · ★ " + String.format(Locale.US, "%.1f", a.score) : "") + (!a.statusLabel().isEmpty() ? " · " + a.statusLabel() : "");
            meta = meta.replaceAll("^ · ", "");
            if (!meta.isEmpty()) {
                Ui.space(col, 2);
                col.addView(Ui.text(this, meta, 11, Ui.MUTED, false));
            }
            item.addView(col, new LinearLayout.LayoutParams(0, -2, 1));

            Ui.Icon play = new Ui.Icon(this, "play");
            play.color = Ui.PURPLE;
            item.addView(play, Ui.lp(this, 18, 18));

            Ui.press(item);
            item.setOnClickListener(v -> {
                d.dismiss();
                onAnimeSelected(a);
            });

            listCol.addView(item, Ui.lp(this, -1, -2));
            Ui.space(listCol, 6);
        }
    }

    private List<Anime> getAnimePreviewList(String query) {
        String needle = ApiRepository.plainName(query);
        LinkedHashMap<String, Anime> map = new LinkedHashMap<>();
        ArrayList<Anime> pool = new ArrayList<>();
        pool.addAll(App.app().store.recent());
        pool.addAll(App.app().store.favorites());
        pool.addAll(App.app().api.seed());

        for (Anime a : pool) {
            if (a == null || !Anime.valid(a) || !YoruBrain.visible(a) || map.containsKey(a.key())) continue;
            if (needle.isEmpty()) {
                map.put(a.key(), a);
                if (map.size() >= 20) break;
            } else {
                String hay = ApiRepository.plainName(a.title + " " + a.original + " " + a.alias);
                if (hay.contains(needle)) {
                    map.put(a.key(), a);
                    if (map.size() >= 25) break;
                }
            }
        }
        return new ArrayList<>(map.values());
    }

    private void onAnimeSelected(Anime anime) {
        ClipServer.get().setTargetAnime(anime);
        adapter.clearAll();
        currentPosition = -1;
        if (player != null) {
            player.stop();
            player.clearMediaItems();
        }
        initTopBar();
        Ui.toast(this, anime == null ? "Случайная лента включена" : "Лента: " + YoruBrain.title(anime));
        loadInitialClips();
    }

    private void initTopBar() {
        if (topBar != null) {
            root.removeView(topBar);
        }
        topVb = ViewClipsTopBarBinding.inflate(getLayoutInflater(), root, false);
        topBar = topVb.clipsTopRoot;
        topBar.setPadding(Ui.dp(this, 12), (statusInset > 0 ? statusInset : Ui.dp(this, 32)) + Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));

        Anime target = ClipServer.get().getTargetAnime();
        topVb.clipsBack.setVisibility(target != null ? View.VISIBLE : View.INVISIBLE);
        topVb.clipsBack.setOnClickListener(v -> { clipsTab = 0; onAnimeSelected(null); });
        topVb.clipsSearch.setOnClickListener(v -> showAnimeSearchDialog());

        topVb.clipsTabs.addTab(topVb.clipsTabs.newTab().setText("Для вас"));
        topVb.clipsTabs.addTab(topVb.clipsTabs.newTab().setText("Подписки"));
        TsuyuMotion.styleTabLayout(topVb.clipsTabs, TsuyuTheme.accent(), true);
        int selected = (clipsTab == 1 || ClipServer.get().isSubscriptionMode() || target != null) ? 1 : 0;
        TabLayout.Tab initial = topVb.clipsTabs.getTabAt(selected);
        if (initial != null) initial.select();
        topVb.clipsTabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                if (tab == null) return;
                int pos = tab.getPosition();
                TsuyuMotion.hapticTick(topVb.clipsTabs);
                if (pos == 0) {
                    clipsTab = 0;
                    if (ClipServer.get().getTargetAnime() != null || ClipServer.get().isSubscriptionMode()) {
                        onAnimeSelected(null);
                    }
                } else {
                    List<Anime> favs = new ArrayList<>();
                    try {
                        favs.addAll(App.app().store.favorites("watching", ""));
                        if (favs.size() < 4) favs.addAll(App.app().store.favorites());
                        if (favs.size() < 4) favs.addAll(App.app().store.recent());
                    } catch (Throwable ignored) {}
                    favs = TsuyuTheme.uniqueAnime(favs);
                    if (favs.isEmpty()) {
                        Ui.toast(A5.this, "Добавьте аниме в коллекцию для ленты подписок");
                        TabLayout.Tab first = topVb.clipsTabs.getTabAt(0);
                        if (first != null) first.select();
                        return;
                    }
                    clipsTab = 1;
                    onSubscriptionsSelected(favs);
                }
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        root.addView(topBar, lp);
        if (!uiOverlayVisible) {
            topBar.setAlpha(0f);
            topBar.setVisibility(View.GONE);
        }
    }

    private void onSubscriptionsSelected(List<Anime> favs) {
        ClipServer.get().setSubscriptionPool(favs);
        adapter.clearAll();
        currentPosition = -1;
        if (player != null) {
            player.stop();
            player.clearMediaItems();
        }
        initTopBar();
        Ui.toast(this, "Лента по подпискам (" + favs.size() + ")");
        loadInitialClips();
    }

    private boolean isDuplicateInFeed(ClipServer.Clip clip) {
        if (clip == null || clip.anime == null) return false;
        if (ClipServer.get().getTargetAnime() != null) return false;
        String ck = TsuyuTheme.canonKey(clip.anime);
        if (ck.isEmpty()) return false;
        int window = ClipServer.get().isSubscriptionMode() ? 8 : 45;
        int start = Math.max(0, clips.size() - window);
        for (int i = start; i < clips.size(); i++) {
            ClipServer.Clip old = clips.get(i);
            if (old != null && old.anime != null && ck.equals(TsuyuTheme.canonKey(old.anime))) {
                return true;
            }
        }
        return false;
    }

    private final Random random = new Random();
    private boolean fetchingClips = false;
    private int dupSkipCount = 0;

    private void ensureClipsBuffer() {
        if (destroyed) return;
        int remaining = clips.size() - Math.max(0, currentPosition);
        if (remaining <= 1 && !clips.isEmpty() && ClipServer.get().getTargetAnime() != null) {
            ClipServer.Clip template = clips.get(random.nextInt(clips.size()));
            ClipServer.Clip recycled = ClipServer.get().cloneWithNewTiming(template);
            if (recycled != null) {
                int idx = clips.size();
                clips.add(recycled);
                adapter.notifyItemInserted(idx);
                remaining++;
            }
        }
        if (remaining < 5 && !fetchingClips) {
            fetchMoreClips(false);
        }
        ClipServer.get().triggerPrefetch();
    }

    private void loadInitialClips() {
        ClipServer.get().triggerPrefetch();
        for (int i = 0; i < 4; i++) {
            ClipServer.get().nextClip(new ClipServer.ClipCallback() {
                @Override
                public void onClipReady(ClipServer.Clip clip) {
                    if (destroyed) return;
                    if (isDuplicateInFeed(clip)) {
                        fetchMoreClips(false);
                        return;
                    }
                    int index = clips.size();
                    clips.add(clip);
                    adapter.notifyItemInserted(index);
                    if (currentPosition == -1) {
                        recycler.post(() -> checkActiveSnap());
                    }
                }

                @Override
                public void onClipFailed() {
                    if (!destroyed && clips.size() < 3) {
                        progressHandler.postDelayed(() -> fetchMoreClips(false), 350);
                    }
                }
            });
        }
    }

    private void fetchMoreClips(boolean playImmediately) {
        if (destroyed) return;
        fetchingClips = true;
        ClipServer.get().nextClip(new ClipServer.ClipCallback() {
            @Override
            public void onClipReady(ClipServer.Clip clip) {
                fetchingClips = false;
                if (destroyed) return;
                if (isDuplicateInFeed(clip) && dupSkipCount < 6) {
                    dupSkipCount++;
                    if (clips.size() - Math.max(0, currentPosition) < 4) {
                        fetchMoreClips(playImmediately);
                    }
                    return;
                }
                dupSkipCount = 0;
                int index = clips.size();
                clips.add(clip);
                adapter.notifyItemInserted(index);
                if (currentPosition == -1) {
                    recycler.post(() -> checkActiveSnap());
                } else if (playImmediately) {
                    recycler.smoothScrollToPosition(index);
                }
                if (clips.size() - Math.max(0, currentPosition) < 4) {
                    fetchMoreClips(false);
                }
            }

            @Override
            public void onClipFailed() {
                fetchingClips = false;
                if (!destroyed && clips.size() - Math.max(0, currentPosition) < 5) {
                    progressHandler.postDelayed(() -> ensureClipsBuffer(), 400);
                }
            }
        });
    }

    private void checkActiveSnap() {
        if (clips.isEmpty()) return;
        View snapView = snapHelper.findSnapView(layoutManager);
        int pos = snapView != null ? layoutManager.getPosition(snapView) : (currentPosition == -1 ? 0 : currentPosition);
        if (pos < 0 || pos >= clips.size()) pos = 0;
        if (pos == currentPosition && currentHolder != null) return;

        RecyclerView.ViewHolder vh = snapView != null ? recycler.getChildViewHolder(snapView) : null;
        if (vh == null) {
            vh = recycler.findViewHolderForAdapterPosition(pos);
        }
        if (!(vh instanceof ClipHolder)) {
            final int targetPos = pos;
            recycler.post(() -> {
                RecyclerView.ViewHolder retryVh = recycler.findViewHolderForAdapterPosition(targetPos);
                if (retryVh instanceof ClipHolder) {
                    currentPosition = targetPos;
                    playClip((ClipHolder) retryVh, clips.get(targetPos));
                } else {
                    recycler.postDelayed(this::checkActiveSnap, 80);
                }
            });
            return;
        }

        currentPosition = pos;
        playClip((ClipHolder) vh, clips.get(pos));
        preloadNextClips(pos);

        ensureClipsBuffer();
    }

    private void preloadNextClips(int pos) {
        if (destroyed) return;
        App app = App.app();
        if (app == null || app.mediaCache == null || app.savingMobile()) return;
        boolean mobile = app.traffic != null && (app.traffic.mobile() || app.traffic.metered());
        int count = mobile ? 1 : 2;
        long durMs = mobile ? 2000L : 4000L;
        for (int i = 1; i <= count; i++) {
            int idx = pos + i;
            if (idx >= clips.size()) break;
            ClipServer.Clip next = clips.get(idx);
            if (next == null) continue;
            if (next.anime != null && next.anime.poster != null && !next.anime.poster.isEmpty() && app.images != null) {
                app.images.prefetch(next.anime.poster);
            }
            if (next.streamUrl != null && !next.streamUrl.isEmpty()) {
                PlaybackEngine.preCache(this, app.mediaCache, next.streamUrl, next.startMs, durMs, 720);
            }
        }
    }

    private void playClip(ClipHolder holder, ClipServer.Clip clip) {
        if (player == null) return;
        progressHandler.removeCallbacks(progressTick);
        currentHolder = holder;

        holder.poster.setAlpha(1f);
        holder.poster.setVisibility(View.VISIBLE);
        holder.buffering.setVisibility(View.VISIBLE);
        holder.updateState();
        holder.applyOverlayState(uiOverlayVisible);

        player.stop();
        player.clearMediaItems();

        if (playerView != null) {
            playerView.setPlayer(null);
            playerView.setPlayer(player);
            playerView.setResizeMode(isZoomMode ? AspectRatioFrameLayout.RESIZE_MODE_ZOOM : AspectRatioFrameLayout.RESIZE_MODE_FIT);
        }

        MediaItem.ClippingConfiguration clipping = new MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(clip.startMs)
                .setEndPositionMs(clip.endMs)
                .build();

        MediaItem mediaItem = DownloadHub.item(clip.streamUrl).buildUpon()
                .setClippingConfiguration(clipping)
                .build();

        player.setMediaSource(new DefaultMediaSourceFactory(App.app().mediaCache.onlineFactoryFor(clip.streamUrl)).createMediaSource(mediaItem));
        player.setRepeatMode(autoScroll ? Player.REPEAT_MODE_OFF : Player.REPEAT_MODE_ONE);
        player.setVolume(isMuted ? 0f : 1f);
        player.prepare();
        player.play();

        // Safety fallback: ensure poster is cleared if already rendering or ready
        progressHandler.postDelayed(() -> {
            if (currentHolder != null && currentHolder == holder && player != null) {
                if (currentHolder.poster != null) currentHolder.poster.setVisibility(View.GONE);
                if (currentHolder.buffering != null) currentHolder.buffering.setVisibility(View.GONE);
            }
        }, 300);

        progressHandler.post(progressTick);
    }

    private final class ClipAdapter extends RecyclerView.Adapter<ClipHolder> {
        void clearAll() {
            int n = clips.size();
            if (n > 0) {
                clips.clear();
                notifyItemRangeRemoved(0, n);
            }
        }

        void replaceWith(List<ClipServer.Clip> next) {
            final ArrayList<ClipServer.Clip> old = new ArrayList<>(clips);
            final ArrayList<ClipServer.Clip> target = next == null ? new ArrayList<>() : new ArrayList<>(next);
            DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return old.size(); }
                @Override public int getNewListSize() { return target.size(); }
                @Override public boolean areItemsTheSame(int op, int np) {
                    ClipServer.Clip o = old.get(op);
                    ClipServer.Clip n = target.get(np);
                    return o == n || (o != null && n != null && java.util.Objects.equals(o.streamUrl, n.streamUrl) && o.startMs == n.startMs);
                }
                @Override public boolean areContentsTheSame(int op, int np) {
                    ClipServer.Clip o = old.get(op);
                    ClipServer.Clip n = target.get(np);
                    return o != null && n != null && java.util.Objects.equals(o.title, n.title);
                }
            });
            clips.clear();
            clips.addAll(target);
            diff.dispatchUpdatesTo(this);
        }

        @NonNull
        @Override
        public ClipHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ClipHolder(ItemClipBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ClipHolder h, int position) {
            h.bind(clips.get(position));
        }

        @Override
        public int getItemCount() {
            return clips.size();
        }
    }

    final class ClipHolder extends RecyclerView.ViewHolder {
        final ItemClipBinding b;
        final FrameLayout container;
        final ImageView poster;
        final View topGrad;
        final View botGrad;
        final LinearProgressIndicator progressBar;
        final CircularProgressIndicator buffering;
        final View playPauseCenter;
        final LinearLayout actions;
        final LinearLayout info;
        ClipServer.Clip clip;

        ClipHolder(@NonNull ItemClipBinding b) {
            super(b.getRoot());
            this.b = b;
            container = b.clipContainer;
            poster = b.clipPoster;
            topGrad = b.clipTopGrad;
            botGrad = b.clipBotGrad;
            progressBar = b.clipProgress;
            buffering = b.clipBuffering;
            playPauseCenter = b.clipPlayFlashWrap;
            actions = b.clipActions;
            info = b.clipInfo;

            progressBar.setIndicatorColor(TsuyuTheme.accent());
            buffering.setIndicatorColor(TsuyuTheme.accent());
            b.clipAvatarPlus.setBackgroundTintList(ColorStateList.valueOf(TsuyuTheme.accent()));

            TsuyuMotion.ripplePress(b.clipActFav);
            b.clipActFav.setOnClickListener(v -> {
                if (clip != null) Ui.bucketDialog(A5.this, clip.anime, this::updateFavoriteState);
            });
            TsuyuMotion.ripplePress(b.clipActVoice);
            b.clipActVoice.setOnClickListener(v -> showVoiceDialog());
            TsuyuMotion.ripplePress(b.clipActShare);
            b.clipActShare.setOnClickListener(v -> {
                if (clip != null) TsuyuChrome.shareAnime(A5.this, clip.anime);
            });
            TsuyuMotion.ripplePress(b.clipActMute);
            b.clipActMute.setOnClickListener(v -> {
                isMuted = !isMuted;
                if (player != null) player.setVolume(isMuted ? 0f : 1f);
                updateMuteState();
            });
            TsuyuMotion.ripplePress(b.clipIcAutoswipe);
            b.clipIcAutoswipe.setOnClickListener(v -> {
                autoScroll = !autoScroll;
                if (player != null) player.setRepeatMode(autoScroll ? Player.REPEAT_MODE_OFF : Player.REPEAT_MODE_ONE);
                updateAutoSwipeState();
                Ui.toast(A5.this, autoScroll ? "Автосвайп включён" : "Автосвайп выключен");
            });
            TsuyuMotion.ripplePress(b.clipIcResize);
            b.clipIcResize.setOnClickListener(v -> {
                isZoomMode = !isZoomMode;
                if (playerView != null) playerView.setResizeMode(isZoomMode ? AspectRatioFrameLayout.RESIZE_MODE_ZOOM : AspectRatioFrameLayout.RESIZE_MODE_FIT);
                updateResizeState();
            });

            View.OnClickListener openAnime = v -> {
                if (clip != null && clip.anime != null) {
                    if (player != null) player.pause();
                    Ui.openDetails(A5.this, clip.anime, b.clipAvatar);
                }
            };
            b.clipAvatarWrap.setOnClickListener(openAnime);
            b.clipTitle.setOnClickListener(openAnime);
            b.clipSubBtn.setOnClickListener(v -> {
                if (clip == null || clip.anime == null) return;
                String ch = TsuyuTheme.channelName(clip.anime);
                boolean added = TsuyuTheme.toggleSubscription(A5.this, ch);
                TsuyuMotion.animateSubscribe(b.clipSubBtn, added, true);
                b.clipAvatarPlus.setVisibility(added ? View.GONE : View.VISIBLE);
                Ui.toast(A5.this, added ? "Подписка на «" + ch + "»" : "Отписка от «" + ch + "»");
            });
            b.clipWatchBtn.setOnClickListener(v -> {
                if (clip != null && clip.anime != null) {
                    if (player != null) player.pause();
                    Ui.openPlayer(A5.this, clip.anime, "yoru", clip.episode != null ? clip.episode.number : 1, clip.startMs);
                }
            });

            ScaleGestureDetector scaleDetector = new ScaleGestureDetector(A5.this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                private float scaleAccumulator = 1f;
                @Override public boolean onScaleBegin(ScaleGestureDetector detector) {
                    scaleAccumulator = 1f;
                    return true;
                }
                @Override public boolean onScale(ScaleGestureDetector detector) {
                    scaleAccumulator *= detector.getScaleFactor();
                    if (scaleAccumulator > 1.12f) {
                        A5.this.setOverlayVisible(false);
                        scaleAccumulator = 1f;
                    } else if (scaleAccumulator < 0.88f) {
                        A5.this.setOverlayVisible(true);
                        scaleAccumulator = 1f;
                    }
                    return true;
                }
            });

            GestureDetector tapDetector = new GestureDetector(A5.this, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                    if (player != null) {
                        if (player.isPlaying()) player.pause();
                        else player.play();
                    }
                    return true;
                }
                @Override public boolean onDoubleTap(MotionEvent e) {
                    TsuyuMotion.hapticConfirm(b.clipHeartLayer);
                    TsuyuMotion.heartBurst(b.clipHeartLayer, e.getX(), e.getY());
                    TsuyuMotion.springPop(b.clipIcFav, 0.72f);
                    if (clip != null && clip.anime != null && !App.app().store.favorite(clip.anime)) {
                        App.app().store.favorite(clip.anime, "watching");
                        updateFavoriteState();
                    }
                    return true;
                }
            });

            container.setOnTouchListener((v, event) -> {
                if (event.getPointerCount() >= 2) {
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    scaleDetector.onTouchEvent(event);
                    return true;
                } else {
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                }
                boolean handled = tapDetector.onTouchEvent(event);
                return handled || event.getAction() == MotionEvent.ACTION_DOWN;
            });
        }

        void setOverlayVisible(boolean visible) {
            View[] targets = {actions, info, progressBar, topGrad, botGrad};
            for (View t : targets) {
                if (t == null) continue;
                if (visible) TsuyuMotion.fadeIn(t, 220L);
                else TsuyuMotion.fadeOut(t, 220L, null);
            }
        }

        void applyOverlayState(boolean visible) {
            float alpha = visible ? 1f : 0f;
            int vis = visible ? View.VISIBLE : View.GONE;
            View[] targets = {actions, info, progressBar, topGrad, botGrad};
            for (View t : targets) {
                if (t == null) continue;
                t.animate().cancel();
                t.setAlpha(alpha);
                t.setVisibility(vis);
            }
        }

        void bind(ClipServer.Clip c) {
            clip = c;
            b.clipTitle.setText(c.title);
            b.clipTiming.setText("Серия " + (c.episode != null ? Ui.number(c.episode.number) : "1") + " · " + c.timingText);
            b.clipDetails.setText("Серия " + (c.episode != null ? Ui.number(c.episode.number) : "1") + " · " + c.timingText + (c.voiceName != null && !c.voiceName.isEmpty() ? " · " + c.voiceName : ""));
            progressBar.setIndicatorColor(TsuyuTheme.accent());
            progressBar.setProgressCompat(0, false);
            b.clipAvatarPlus.setBackgroundTintList(ColorStateList.valueOf(TsuyuTheme.accent()));
            TsuyuMotion.applyAvatarShape(b.clipAvatar, A5.this);
            updateState();
            if (c.anime != null) {
                App.app().images.load(b.clipAvatar, c.anime);
                App.app().images.load(poster, c.anime);
            }
            applyOverlayState(uiOverlayVisible);
        }

        void updateState() {
            updateFavoriteState();
            updateAutoSwipeState();
            updateResizeState();
            updateMuteState();
        }

        void updateMuteState() {
            b.clipIcMute.setImageResource(isMuted ? R.drawable.ic_v_volume_off : R.drawable.ic_v_volume_up);
        }

        void updateResizeState() {
            b.clipIcResize.setImageResource(isZoomMode ? R.drawable.ic_v_fullscreen_exit : R.drawable.ic_v_fullscreen);
        }

        void updateSubState() {
            if (clip == null || clip.anime == null) return;
            boolean on = TsuyuTheme.isSubscribed(A5.this, TsuyuTheme.channelName(clip.anime));
            TsuyuMotion.animateSubscribe(b.clipSubBtn, on, false);
            b.clipAvatarPlus.setVisibility(on ? View.GONE : View.VISIBLE);
        }

        void updateFavoriteState() {
            if (clip == null) return;
            boolean isFav = App.app().store.favorite(clip.anime);
            b.clipIcFav.setImageTintList(ColorStateList.valueOf(isFav ? TsuyuTheme.BADGE_RED : Color.WHITE));
            updateSubState();
        }

        void updateAutoSwipeState() {
            b.clipIcAutoswipe.setImageTintList(ColorStateList.valueOf(autoScroll ? TsuyuTheme.accent() : Color.WHITE));
            b.clipIcAutoswipe.setAlpha(autoScroll ? 1.0f : 0.8f);
        }
    }

    private void hideNavigationBar() {}

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        hideNavigationBar();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideNavigationBar();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideNavigationBar();
        if (navCtrl != null) {
            navCtrl.syncMode(this);
            navCtrl.update(TsuyuChrome.NAV_CLIPS, TsuyuTheme.unreadAlertsCount() > 0);
        }
        if (player != null && !player.isPlaying()) {
            player.play();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        PlaybackEngine.cancelAllPreCache();
        if (player != null && player.isPlaying()) {
            player.pause();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        destroyed = true;
        PlaybackEngine.cancelAllPreCache();
        progressHandler.removeCallbacks(progressTick);
        if (player != null) {
            player.release();
            player = null;
        }
    }
}
