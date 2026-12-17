package com.tsuyu.line;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.Future;

public final class DownloadsScreen extends LinearLayout {
    private static final int FILTER_ALL = 0;
    private static final int FILTER_DONE = 1;
    private static final int FILTER_ACTIVE = 2;
    private static final int FILTER_PLANNED = 3;

    private final Activity activity;
    private final DownloadHub hub;
    private final ArrayList<Entry> allRows = new ArrayList<>();
    private final ArrayList<Entry> visibleRows = new ArrayList<>();
    private final LinearLayout summaryCard;
    private final FrameLayout summaryIconWrap;
    private final ImageView summaryIcon;
    private final TextView summarySize;
    private final TextView summaryMeta;
    private final ProgressBar summaryBar;
    private final LinearLayout chipsRow;
    private final RecyclerView recycler;
    private final Adapter adapter;
    private final LinearLayout emptyBox;
    private final TextView emptyTitle;
    private final TextView emptySub;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private RecyclerView.OnScrollListener navScrollListener;
    private String lastSignature = "";
    private volatile boolean hasActiveDownloads = false;
    private int filterMode = FILTER_ALL;
    private int countDone, countActive, countPending;

    private final DownloadManager.Listener downloadListener = new DownloadManager.Listener() {
        @Override public void onDownloadChanged(DownloadManager dm, Download d, Exception e) {
            App.app().main.post(DownloadsScreen.this::refreshSafe);
        }
        @Override public void onDownloadRemoved(DownloadManager dm, Download d) {
            App.app().main.post(DownloadsScreen.this::refreshSafe);
        }
    };

    private final Runnable update = new Runnable() {
        @Override public void run() {
            refreshSafe();
            handler.postDelayed(this, hasActiveDownloads ? 450 : 2500);
        }
    };

    public DownloadsScreen(Activity a) {
        super(a);
        this.activity = a;
        this.hub = App.app().downloads();
        setOrientation(VERTICAL);
        setBackgroundColor(Color.TRANSPARENT);

        int padH = Ui.dp(a, 16);

        summaryCard = Ui.column(a);
        summaryCard.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
        LinearLayout topRow = Ui.row(a);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        summaryIconWrap = new FrameLayout(a);
        summaryIcon = new ImageView(a);
        summaryIcon.setImageResource(R.drawable.ic_v_download);
        int ip = Ui.dp(a, 9);
        summaryIcon.setPadding(ip, ip, ip, ip);
        summaryIconWrap.addView(summaryIcon, new FrameLayout.LayoutParams(-1, -1));
        topRow.addView(summaryIconWrap, Ui.lp(a, 40, 40));

        LinearLayout infoCol = Ui.column(a);
        infoCol.setPadding(Ui.dp(a, 12), 0, 0, 0);
        summarySize = Ui.text(a, "0 Б", 15, TsuyuTheme.TEXT, true);
        infoCol.addView(summarySize);
        Ui.space(infoCol, 2);
        summaryMeta = Ui.text(a, "Офлайн-библиотека пуста", 11, TsuyuTheme.MUTED, false);
        summaryMeta.setMaxLines(2);
        infoCol.addView(summaryMeta);
        topRow.addView(infoCol, new LinearLayout.LayoutParams(0, -2, 1f));
        summaryCard.addView(topRow, new LinearLayout.LayoutParams(-1, -2));

        summaryBar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        summaryBar.setMax(100);
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 4));
        sbp.topMargin = Ui.dp(a, 10);
        summaryBar.setVisibility(GONE);
        summaryCard.addView(summaryBar, sbp);

        LinearLayout.LayoutParams scp = new LinearLayout.LayoutParams(-1, -2);
        scp.setMargins(padH, Ui.dp(a, 12), padH, Ui.dp(a, 6));
        addView(summaryCard, scp);

        HorizontalScrollView chipScroll = new HorizontalScrollView(a);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setOverScrollMode(OVER_SCROLL_NEVER);
        chipScroll.setClipToPadding(false);
        chipScroll.setPadding(padH, Ui.dp(a, 4), padH, Ui.dp(a, 8));
        chipsRow = Ui.row(a);
        chipsRow.setGravity(Gravity.CENTER_VERTICAL);
        chipScroll.addView(chipsRow, new FrameLayout.LayoutParams(-2, -2));
        addView(chipScroll, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout frame = new FrameLayout(a);
        recycler = new RecyclerView(a);
        recycler.setLayoutManager(new LinearLayoutManager(a));
        recycler.setClipToPadding(false);
        recycler.setOverScrollMode(OVER_SCROLL_NEVER);
        recycler.setItemAnimator(null);
        recycler.setPadding(padH, Ui.dp(a, 2), padH, Ui.dp(a, 92));
        adapter = new Adapter();
        recycler.setAdapter(adapter);
        frame.addView(recycler, new FrameLayout.LayoutParams(-1, -1));

        emptyBox = Ui.column(a);
        emptyBox.setGravity(Gravity.CENTER);
        emptyBox.setPadding(Ui.dp(a, 32), Ui.dp(a, 32), Ui.dp(a, 32), Ui.dp(a, 72));
        ImageView emptyIcon = new ImageView(a);
        emptyIcon.setImageResource(R.drawable.ic_v_download);
        emptyIcon.setImageTintList(ColorStateList.valueOf(TsuyuTheme.MUTED));
        emptyBox.addView(emptyIcon, Ui.lp(a, 52, 52));
        Ui.space(emptyBox, 14);
        emptyTitle = Ui.text(a, "Нет скачанных серий", 18, TsuyuTheme.TEXT, true);
        emptyTitle.setGravity(Gravity.CENTER);
        emptyBox.addView(emptyTitle);
        Ui.space(emptyBox, 8);
        emptySub = Ui.text(a, "Сохраняйте серии для просмотра без интернета — они появятся здесь.", 13, TsuyuTheme.MUTED, false);
        emptySub.setGravity(Gravity.CENTER);
        emptyBox.addView(emptySub);
        emptyBox.setVisibility(GONE);
        frame.addView(emptyBox, new FrameLayout.LayoutParams(-1, -1));

        addView(frame, new LinearLayout.LayoutParams(-1, 0, 1f));
        applyTheme();
        TsuyuTheme.applyCustomFont(this);
    }

    public void attachNavController(TsuyuChrome.NavController nav) {
        if (navScrollListener != null) recycler.removeOnScrollListener(navScrollListener);
        if (nav != null) {
            navScrollListener = TsuyuChrome.autoHideScrollListener(nav);
            recycler.addOnScrollListener(navScrollListener);
        }
    }

    public void applyTheme() {
        int accent = TsuyuTheme.accent();
        int soft = TsuyuTheme.accentSoft(accent);
        int link = TsuyuTheme.accentLink(accent);
        summaryCard.setBackground(TsuyuTheme.box(activity, TsuyuTheme.surfaceColor(), TsuyuTheme.lineColor(), 16f, 0.9f));
        summaryIconWrap.setBackground(TsuyuTheme.box(activity, soft, 0, 12f, 0f));
        summaryIcon.setImageTintList(ColorStateList.valueOf(link));
        summaryBar.setProgressTintList(ColorStateList.valueOf(accent));
        summaryBar.setProgressBackgroundTintList(ColorStateList.valueOf(TsuyuTheme.lineColor()));
        rebuildChips();
        adapter.notifyDataSetChanged();
    }

    private void rebuildChips() {
        int total = countDone + countActive + countPending;
        chipsRow.removeAllViews();
        chipsRow.setVisibility(total > 0 ? VISIBLE : GONE);
        if (total <= 0) return;
        int accent = TsuyuTheme.accent();
        int surface = TsuyuTheme.surfaceColor();
        int line = TsuyuTheme.lineColor();
        addChip("Все", FILTER_ALL, total, accent, surface, line);
        if (countDone > 0 || filterMode == FILTER_DONE) addChip("Готовые", FILTER_DONE, countDone, accent, surface, line);
        if (countActive > 0 || filterMode == FILTER_ACTIVE) addChip("В работе", FILTER_ACTIVE, countActive, accent, surface, line);
        if (countPending > 0 || filterMode == FILTER_PLANNED) addChip("Очередь", FILTER_PLANNED, countPending, accent, surface, line);
    }

    private void addChip(String label, int mode, int count, int accent, int surface, int line) {
        boolean active = filterMode == mode;
        TextView chip = Ui.text(activity, count > 0 ? label + " · " + count : label, 12, active ? TsuyuTheme.onAccent(accent) : TsuyuTheme.TEXT_SEC, active);
        chip.setPadding(Ui.dp(activity, 13), Ui.dp(activity, 7), Ui.dp(activity, 13), Ui.dp(activity, 7));
        chip.setBackground(TsuyuTheme.box(activity, active ? accent : surface, active ? accent : line, 18f, active ? 0f : 0.85f));
        TsuyuMotion.ripplePress(chip);
        chip.setOnClickListener(v -> {
            if (filterMode == mode) return;
            TsuyuMotion.hapticTick(v);
            filterMode = mode;
            rebuildChips();
            applyFilter();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.dp(activity, 8);
        chipsRow.addView(chip, lp);
    }

    private void applyFilter() {
        visibleRows.clear();
        for (Entry e : allRows) {
            if (filterMode == FILTER_ALL) visibleRows.add(e);
            else if (filterMode == FILTER_PLANNED && e.plan != null) visibleRows.add(e);
            else if (filterMode == FILTER_DONE && e.download != null && e.download.state == Download.STATE_COMPLETED) visibleRows.add(e);
            else if (filterMode == FILTER_ACTIVE && e.download != null && e.download.state != Download.STATE_COMPLETED) visibleRows.add(e);
        }
        boolean empty = visibleRows.isEmpty();
        recycler.setVisibility(empty ? GONE : VISIBLE);
        emptyBox.setVisibility(empty ? VISIBLE : GONE);
        if (empty) {
            boolean filtered = filterMode != FILTER_ALL && !allRows.isEmpty();
            emptyTitle.setText(filtered ? "В этом фильтре пусто" : "Нет скачанных серий");
            emptySub.setText(filtered
                    ? "Переключитесь на «Все», чтобы увидеть остальные загрузки."
                    : "Сохраняйте серии для просмотра без интернета — они появятся здесь.");
        }
        adapter.notifyDataSetChanged();
    }

    private static final class Entry {
        final Download download;
        final ScheduledDownloads.Plan plan;
        String url = "";
        JSONObject meta;
        Anime anime;
        double episode;

        Entry(Download value) {
            download = value;
            plan = null;
        }

        Entry(ScheduledDownloads.Plan value) {
            download = null;
            plan = value;
        }
    }

    private boolean attached, refreshing;
    private int generation;
    private Future<?> refreshFuture;

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        hub.manager.addListener(downloadListener);
        handler.post(update);
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        generation++;
        refreshing = false;
        hub.manager.removeListener(downloadListener);
        if (refreshFuture != null) refreshFuture.cancel(true);
        handler.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }

    public void refreshNow() {
        lastSignature = "";
        refreshSafe();
    }

    private void refreshSafe() {
        if (!attached || refreshing) return;
        refreshing = true;
        int gen = generation;
        refreshFuture = App.app().io.submit(() -> {
            try {
                ArrayList<Download> downloads = new ArrayList<>(hub.all());
                List<ScheduledDownloads.Plan> plans;
                try (ScheduledDownloads store = new ScheduledDownloads(activity)) {
                    plans = store.all();
                }
                ArrayList<Entry> fresh = new ArrayList<>();
                HashSet<String> ids = new HashSet<>();
                StringBuilder signature = new StringBuilder();
                int complete = 0, active = 0, pending = 0;
                boolean anyActive = false;
                for (Download d : downloads) {
                    if (d == null || d.request == null) continue;
                    ids.add(d.request.id);
                    fresh.add(new Entry(d));
                    if (d.state == Download.STATE_COMPLETED) complete++;
                    else {
                        active++;
                        if (d.state == Download.STATE_DOWNLOADING || d.state == Download.STATE_QUEUED || d.state == Download.STATE_RESTARTING) {
                            anyActive = true;
                        }
                    }
                    signature.append(d.request.id).append(':').append(d.state).append(':').append(d.getBytesDownloaded()).append(':').append((int) d.getPercentDownloaded()).append('|');
                }
                hasActiveDownloads = anyActive;
                for (ScheduledDownloads.Plan plan : plans) {
                    if (!DownloadListRules.showPlan("queued".equals(plan.state), ids.contains(plan.downloadId()))) continue;
                    fresh.add(new Entry(plan));
                    pending++;
                    signature.append(plan.id).append(':').append(plan.state).append(':').append(plan.message).append(':').append(plan.due).append('|');
                }
                resolvePreviews(fresh);
                for (Entry e : fresh) signature.append(e.url.isEmpty() ? "~" : e.url.length()).append(';');
                String bytesText = Ui.bytes(App.app().mediaCache.offlineBytes());
                int total = complete + active + pending;
                String metaText = total == 0
                        ? "Офлайн-библиотека пуста"
                        : "Готово: " + complete + " · в работе: " + active + " · очередь: " + pending;
                String next = signature.toString();
                int fDone = complete, fActive = active, fPending = pending;
                App.app().main.post(() -> {
                    if (!attached || gen != generation) return;
                    refreshing = false;
                    countDone = fDone;
                    countActive = fActive;
                    countPending = fPending;
                    summarySize.setText(bytesText);
                    summaryMeta.setText(metaText);
                    int dlTotal = fDone + fActive;
                    if (dlTotal > 0) {
                        summaryBar.setVisibility(VISIBLE);
                        summaryBar.setProgress(Math.round(100f * fDone / dlTotal));
                    } else {
                        summaryBar.setVisibility(GONE);
                    }
                    if (!next.equals(lastSignature)) {
                        lastSignature = next;
                        allRows.clear();
                        allRows.addAll(fresh);
                        rebuildChips();
                        applyFilter();
                    } else if (allRows.isEmpty()) {
                        applyFilter();
                    }
                });
            } catch (Exception e) {
                App.app().main.post(() -> {
                    if (!attached || gen != generation) return;
                    refreshing = false;
                    summaryMeta.setText("Не удалось обновить список. Повторим проверку");
                });
            }
        });
        if (refreshFuture.isCancelled()) {
            refreshing = false;
        }
    }

    private void resolvePreviews(ArrayList<Entry> rows) {
        LinkedHashMap<String, List<Entry>> groups = new LinkedHashMap<>();
        for (Entry e : rows) {
            if (e.download == null || e.download.state != Download.STATE_COMPLETED) continue;
            JSONObject m = DownloadHub.metadata(e.download);
            e.meta = m;
            e.anime = Anime.from(m.optJSONObject("anime"));
            e.episode = m.optDouble("episode", 1);
            String k = e.anime.key();
            List<Entry> list = groups.get(k);
            if (list == null) {
                list = new ArrayList<>();
                groups.put(k, list);
            }
            list.add(e);
        }
        for (Map.Entry<String, List<Entry>> g : groups.entrySet()) {
            List<Entry> list = g.getValue();
            Anime a = list.get(0).anime;
            String posterUrl = Anime.valid(a) ? ApiRepository.safeUrl(a.poster) : "";
            HashMap<String, Integer> counts = new HashMap<>();
            boolean need = false;
            for (Entry e : list) {
                String u = ApiRepository.safeUrl(e.meta.optString("episodePoster", ""));
                if (u.isEmpty()) {
                    need = true;
                    break;
                }
                counts.put(u, counts.getOrDefault(u, 0) + 1);
            }
            if (!need) {
                for (Integer c : counts.values()) {
                    if (c >= 2) {
                        need = true;
                        break;
                    }
                }
            }
            HashMap<Long, String> shots = new HashMap<>();
            if (need && Anime.valid(a)) {
                try { shots = App.app().api.episodeShots(a); } catch (Exception ignored) {}
            }
            for (Entry e : list) {
                String u = ApiRepository.safeUrl(e.meta.optString("episodePoster", ""));
                if (!u.isEmpty() && u.equals(posterUrl)) u = "";
                if (u.isEmpty() || counts.getOrDefault(u, 0) >= 2) {
                    String alt = shots.get(Math.round(e.episode));
                    if (alt != null && !alt.isEmpty()) u = alt;
                }
                if (u.isEmpty() && Anime.valid(a) && a.screenshots.size() >= 2) {
                    u = a.screenshots.get(Math.abs((int) Math.floor(e.episode) - 1) % a.screenshots.size());
                }
                if (u.isEmpty() && !posterUrl.isEmpty()) u = posterUrl;
                e.url = u;
            }
        }
    }

    private void cancelPlan(ScheduledDownloads.Plan plan) {
        Ui.confirm(activity, "Отменить будущее скачивание?", plan.label(), "Отменить скачивание", () -> App.app().io.execute(() -> {
            try (ScheduledDownloads store = new ScheduledDownloads(activity)) {
                store.remove(plan.id);
                ScheduledDownloads.schedule(activity);
            } catch (Exception e) {
                App.app().main.post(() -> {
                    if (attached) Ui.toast(activity, "Не удалось отменить задание");
                });
                return;
            }
            App.app().main.post(() -> {
                if (attached) {
                    lastSignature = "";
                    refreshSafe();
                }
            });
        }), "Назад");
    }

    private void openCompleted(Download d, Anime a, JSONObject meta) {
        double ep = meta.optDouble("episode", 1);
        JSONObject prog = App.app().store.progress(a, ep);
        long seekMs = prog == null ? 0L : prog.optLong("time", 0) * 1000L;
        Ui.openOffline(activity, d.request.id, a, ep, seekMs);
    }

    private void actions(Download d) {
        if (d == null || d.request == null) {
            Ui.toast(activity, "Эта запись загрузки повреждена");
            return;
        }
        JSONObject meta = DownloadHub.metadata(d);
        Anime a = Anime.from(meta.optJSONObject("anime"));
        String voice = ApiRepository.voiceTitle(meta.optString("voice", ""));
        String title = (a.title == null || a.title.isEmpty() ? "Загрузка" : a.title)
                + " · серия " + Ui.number(meta.optDouble("episode", 1))
                + (voice.isEmpty() ? "" : " · " + voice);
        ArrayList<String> choices = new ArrayList<>();
        if (d.state == Download.STATE_COMPLETED) {
            choices.add("Смотреть в Tsuyu");
            if (OfflineExporter.canExport(d)) {
                choices.add("Сохранить через проводник");
                choices.add("Сохранить в Видео / Tsuyu");
                choices.add("Поделиться файлом");
            }
            choices.add("Информация");
        } else if (d.state == Download.STATE_STOPPED) choices.add("Продолжить");
        else if (d.state == Download.STATE_FAILED) choices.add("Обновить и повторить");
        else if (d.state != Download.STATE_REMOVING) choices.add("Пауза");
        choices.add("Удалить загрузку");
        Ui.choices(activity, title, choices.toArray(new String[0]), which -> handle(d, a, meta, choices.get(which)));
    }

    private void handle(Download d, Anime a, JSONObject meta, String choice) {
        try {
            if ("Смотреть в Tsuyu".equals(choice)) openCompleted(d, a, meta);
            else if ("Сохранить через проводник".equals(choice)) OfflineExporter.saveWithPicker(activity, d);
            else if ("Сохранить в Видео / Tsuyu".equals(choice)) OfflineExporter.saveToMovies(activity, d);
            else if ("Поделиться файлом".equals(choice)) OfflineExporter.share(activity, d);
            else if ("Информация".equals(choice)) Ui.message(activity, "Информация", OfflineExporter.details(d));
            else if ("Продолжить".equals(choice)) hub.resume(d.request.id);
            else if ("Пауза".equals(choice)) hub.pause(d.request.id);
            else if ("Обновить и повторить".equals(choice)) hub.retry(d.request.id);
            else confirmDelete(d);
        } catch (Throwable e) {
            Ui.toast(activity, "Действие загрузки не выполнено");
        }
    }

    private void confirmDelete(Download d) {
        Ui.confirm(activity, "Удалить загрузку?", "Удалить скачанные файлы этой серии?", "Удалить", () -> {
            hub.remove(d.request.id);
            refreshNow();
        }, "Отмена");
    }

    private final class Adapter extends RecyclerView.Adapter<RowVH> {
        @NonNull
        @Override
        public RowVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new RowVH();
        }

        @Override
        public void onBindViewHolder(@NonNull RowVH h, int position) {
            Entry entry = visibleRows.get(position);
            if (entry.plan != null) h.bindPlan(entry.plan);
            else h.bind(entry.download, entry.url);
        }

        @Override
        public int getItemCount() {
            return visibleRows.size();
        }
    }

    private final class RowVH extends RecyclerView.ViewHolder {
        final LinearLayout card;
        final FrameLayout preview;
        final ImageView poster;
        final TextView placeholder;
        final FrameLayout playBadge;
        final TextView epBadge;
        final TextView title;
        final TextView meta;
        final TextView state;
        final ProgressBar progress;
        final LinearLayout actionRow;
        final TextView actionBtn;
        final ImageView moreBtn;
        String imageKey = "";

        RowVH() {
            super(new FrameLayout(activity));
            FrameLayout outer = (FrameLayout) itemView;
            outer.setPadding(0, 0, 0, Ui.dp(activity, 10));
            outer.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));

            card = Ui.row(activity);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 10), Ui.dp(activity, 8), Ui.dp(activity, 10));
            outer.addView(card, new FrameLayout.LayoutParams(-1, -2));

            preview = new FrameLayout(activity);
            preview.setClipToOutline(true);
            poster = new ImageView(activity);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            preview.addView(poster, new FrameLayout.LayoutParams(-1, -1));

            placeholder = Ui.text(activity, "", 12, TsuyuTheme.MUTED, true);
            placeholder.setGravity(Gravity.CENTER);
            preview.addView(placeholder, new FrameLayout.LayoutParams(-1, -1));

            View shade = new View(activity);
            shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x11000000, 0xbb07080a}));
            preview.addView(shade, new FrameLayout.LayoutParams(-1, -1));

            playBadge = new FrameLayout(activity);
            ImageView playIc = new ImageView(activity);
            playIc.setImageResource(R.drawable.ic_v_play_filled);
            playIc.setImageTintList(ColorStateList.valueOf(Color.WHITE));
            int pp = Ui.dp(activity, 8);
            playIc.setPadding(pp, pp, pp, pp);
            playBadge.addView(playIc, new FrameLayout.LayoutParams(-1, -1));
            preview.addView(playBadge, new FrameLayout.LayoutParams(Ui.dp(activity, 32), Ui.dp(activity, 32), Gravity.CENTER));

            epBadge = Ui.text(activity, "", 9, Color.WHITE, true);
            epBadge.setPadding(Ui.dp(activity, 5), Ui.dp(activity, 2), Ui.dp(activity, 5), Ui.dp(activity, 2));
            FrameLayout.LayoutParams ebp = new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.BOTTOM);
            ebp.setMargins(Ui.dp(activity, 5), 0, 0, Ui.dp(activity, 5));
            preview.addView(epBadge, ebp);

            card.addView(preview, new LinearLayout.LayoutParams(Ui.dp(activity, 124), Ui.dp(activity, 74)));

            LinearLayout info = Ui.column(activity);
            info.setPadding(Ui.dp(activity, 12), 0, Ui.dp(activity, 4), 0);

            title = Ui.text(activity, "", 13, TsuyuTheme.TEXT, true);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(title);

            meta = Ui.text(activity, "", 11, TsuyuTheme.MUTED, false);
            meta.setMaxLines(1);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
            mlp.topMargin = Ui.dp(activity, 3);
            info.addView(meta, mlp);

            state = Ui.text(activity, "", 10, TsuyuTheme.MUTED, false);
            state.setMaxLines(1);
            state.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(-1, -2);
            stp.topMargin = Ui.dp(activity, 3);
            info.addView(state, stp);

            progress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            progress.setMax(100);
            LinearLayout.LayoutParams prp = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 4));
            prp.topMargin = Ui.dp(activity, 6);
            info.addView(progress, prp);

            actionRow = Ui.row(activity);
            actionRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams arp = new LinearLayout.LayoutParams(-1, -2);
            arp.topMargin = Ui.dp(activity, 6);
            actionBtn = Ui.text(activity, "", 11, TsuyuTheme.TEXT, true);
            actionBtn.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 4), Ui.dp(activity, 10), Ui.dp(activity, 4));
            actionRow.addView(actionBtn, new LinearLayout.LayoutParams(-2, -2));
            info.addView(actionRow, arp);

            card.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

            moreBtn = new ImageView(activity);
            moreBtn.setImageResource(R.drawable.ic_v_more_vert);
            moreBtn.setImageTintList(ColorStateList.valueOf(TsuyuTheme.TEXT_SEC));
            moreBtn.setBackgroundResource(R.drawable.bg_ripple_round_10);
            int mp = Ui.dp(activity, 8);
            moreBtn.setPadding(mp, mp, mp, mp);
            LinearLayout.LayoutParams mbp = new LinearLayout.LayoutParams(Ui.dp(activity, 36), Ui.dp(activity, 36));
            mbp.gravity = Gravity.TOP;
            card.addView(moreBtn, mbp);

            TsuyuMotion.ripplePress(card);
        }

        private void bindImage(String url, String key, String fallbackText) {
            placeholder.setText(fallbackText);
            poster.setVisibility(url.isEmpty() ? GONE : VISIBLE);
            placeholder.setVisibility(url.isEmpty() ? VISIBLE : GONE);
            if (!key.equals(imageKey)) {
                imageKey = key;
                if (!url.isEmpty()) App.app().images.load(poster, url, key);
                else poster.setImageDrawable(null);
            }
        }

        void bindPlan(ScheduledDownloads.Plan plan) {
            int accent = TsuyuTheme.accent();
            card.setBackground(TsuyuTheme.box(activity, TsuyuTheme.surfaceColor(), TsuyuTheme.lineColor(), 14f, 0.85f));
            preview.setBackground(TsuyuTheme.box(activity, TsuyuTheme.cardColor(), 0, 10f, 0f));
            epBadge.setBackground(TsuyuTheme.box(activity, 0xcc0a0d14, 0, 5f, 0f));
            epBadge.setText("С. " + Ui.number(plan.episode));
            playBadge.setVisibility(GONE);

            title.setText(YoruBrain.title(plan.anime));
            String q = plan.quality == QualityPlus.BEST ? "Макс." : QualityPlus.streamLabel(plan.quality);
            meta.setText(q + (plan.voice.isEmpty() ? "" : " · " + plan.voice));
            String date = "";
            if (plan.due > 0) {
                SimpleDateFormat df = new SimpleDateFormat("dd.MM HH:mm", new Locale("ru"));
                df.setTimeZone(TimeZone.getTimeZone("Europe/Moscow"));
                date = df.format(new Date(plan.due)) + " МСК · ";
            }
            state.setVisibility(VISIBLE);
            state.setText(date + plan.message);
            state.setTextColor(TsuyuTheme.accentLink(accent));
            progress.setVisibility(GONE);
            actionRow.setVisibility(GONE);

            String url = ApiRepository.safeUrl(plan.anime == null ? "" : plan.anime.poster);
            bindImage(url, "plan:" + plan.id + "|" + url, "С. " + Ui.number(plan.episode));

            card.setOnClickListener(v -> cancelPlan(plan));
            moreBtn.setOnClickListener(v -> cancelPlan(plan));
        }

        void bind(Download d, String resolved) {
            int accent = TsuyuTheme.accent();
            JSONObject metadata = DownloadHub.metadata(d);
            Anime anime = Anime.from(metadata.optJSONObject("anime"));
            double episode = metadata.optDouble("episode", 1);
            int quality = metadata.optInt("quality", 0);
            String voice = ApiRepository.voiceTitle(metadata.optString("voice", ""));

            card.setBackground(TsuyuTheme.box(activity, TsuyuTheme.surfaceColor(), TsuyuTheme.lineColor(), 14f, 0.85f));
            preview.setBackground(TsuyuTheme.box(activity, TsuyuTheme.cardColor(), 0, 10f, 0f));
            epBadge.setBackground(TsuyuTheme.box(activity, 0xcc0a0d14, 0, 5f, 0f));
            epBadge.setText("С. " + Ui.number(episode) + (quality > 0 ? " · " + QualityPlus.streamLabel(quality) : ""));

            boolean completed = d.state == Download.STATE_COMPLETED;
            boolean active = d.state == Download.STATE_DOWNLOADING || d.state == Download.STATE_QUEUED || d.state == Download.STATE_RESTARTING;
            playBadge.setVisibility(completed ? VISIBLE : GONE);
            if (completed) {
                playBadge.setBackground(TsuyuTheme.circle(activity, 0xcc0a84ff, 0, 0f));
                playBadge.setBackgroundTintList(ColorStateList.valueOf((accent & 0x00ffffff) | 0xd8000000));
            }

            title.setText(Anime.valid(anime) ? YoruBrain.title(anime) : "Загрузка");
            String sizeText = Ui.bytes(d.getBytesDownloaded())
                    + (d.contentLength > 0 && d.contentLength != d.getBytesDownloaded() ? " / " + Ui.bytes(d.contentLength) : "");
            meta.setText((voice.isEmpty() ? "" : voice + " · ") + sizeText);

            if (completed) {
                state.setVisibility(VISIBLE);
                state.setText("Готово к просмотру");
                state.setTextColor(0xff4ade80);
            } else {
                state.setVisibility(VISIBLE);
                String st = DownloadHub.status(d);
                if (active && d.getPercentDownloaded() >= 0) {
                    st = st + " · " + Math.round(d.getPercentDownloaded()) + "%";
                }
                state.setText(st);
                state.setTextColor(d.state == Download.STATE_FAILED ? 0xfff87171 : TsuyuTheme.accentLink(accent));
            }

            progress.setVisibility(active ? VISIBLE : GONE);
            if (active) {
                float pct = d.getPercentDownloaded();
                progress.setIndeterminate(pct < 0);
                progress.setProgress(pct < 0 ? 0 : Math.round(pct));
                progress.setProgressTintList(ColorStateList.valueOf(accent));
                progress.setProgressBackgroundTintList(ColorStateList.valueOf(TsuyuTheme.lineColor()));
            }

            if (completed || d.state == Download.STATE_REMOVING) {
                actionRow.setVisibility(GONE);
            } else {
                actionRow.setVisibility(VISIBLE);
                String label = d.state == Download.STATE_STOPPED ? "Продолжить" : (d.state == Download.STATE_FAILED ? "Повторить" : "Пауза");
                actionBtn.setText(label);
                actionBtn.setBackground(TsuyuTheme.box(activity, TsuyuTheme.accentSoft(accent), 0, 8f, 0f));
                actionBtn.setTextColor(TsuyuTheme.accentLink(accent));
                actionBtn.setOnClickListener(v -> {
                    TsuyuMotion.hapticTick(v);
                    if (d.state == Download.STATE_STOPPED) hub.resume(d.request.id);
                    else if (d.state == Download.STATE_FAILED) hub.retry(d.request.id);
                    else hub.pause(d.request.id);
                    refreshSafe();
                });
            }

            String url = resolved != null && !resolved.isEmpty() ? resolved : ApiRepository.safeUrl(metadata.optString("episodePoster", ""));
            if (url.isEmpty() && Anime.valid(anime)) {
                if (anime.screenshots.size() >= 2) {
                    url = anime.screenshots.get(Math.abs((int) Math.floor(episode) - 1) % anime.screenshots.size());
                } else {
                    url = ApiRepository.safeUrl(anime.poster);
                }
            }
            bindImage(url, d.request.id + "|" + url, "С. " + Ui.number(episode));

            card.setOnClickListener(v -> {
                if (completed) openCompleted(d, anime, metadata);
                else actions(d);
            });
            card.setOnLongClickListener(v -> {
                TsuyuMotion.haptic(v);
                actions(d);
                return true;
            });
            moreBtn.setOnClickListener(v -> actions(d));
        }
    }
}
