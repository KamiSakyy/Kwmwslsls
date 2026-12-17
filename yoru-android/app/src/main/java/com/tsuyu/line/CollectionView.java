package com.tsuyu.line;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

public final class CollectionView extends LinearLayout {
    private static final String[] SORT_LABELS = {"По названию (А–Я)", "По рейтингу", "Сначала новые", "Сначала старые"};
    private static final String[] SORT_SHORT = {"А–Я", "Рейтинг", "Новые", "Старые"};

    private final Activity activity;
    private final Runnable onOpenCatalog;
    private final LinearLayout statsRow;
    private final LinearLayout chipsRow;
    private final LinearLayout searchWrap;
    private final EditText searchInput;
    private final ImageView searchClear;
    private final LinearLayout sortBtn;
    private final TextView sortLabel;
    private final TextView countLabel;
    private final RecyclerView recycler;
    private final GridLayoutManager layoutManager;
    private final CardAdapter adapter;
    private final LinearLayout emptyBox;
    private final TextView emptyTitle;
    private final TextView emptySub;
    private final TextView emptyBtn;
    private RecyclerView.OnScrollListener navScrollListener;

    private String selectedBucket = "";
    private String searchQuery = "";
    private int sortMode = 0;

    public CollectionView(Activity a, Runnable onOpenCatalog) {
        super(a);
        this.activity = a;
        this.onOpenCatalog = onOpenCatalog;
        setOrientation(VERTICAL);
        setBackgroundColor(Color.TRANSPARENT);

        int padH = Ui.dp(a, 16);

        statsRow = Ui.row(a);
        statsRow.setPadding(padH, Ui.dp(a, 12), padH, Ui.dp(a, 4));
        addView(statsRow, new LinearLayout.LayoutParams(-1, -2));

        HorizontalScrollView chipScroll = new HorizontalScrollView(a);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setOverScrollMode(OVER_SCROLL_NEVER);
        chipScroll.setClipToPadding(false);
        chipScroll.setPadding(padH, Ui.dp(a, 8), padH, Ui.dp(a, 8));
        chipsRow = Ui.row(a);
        chipsRow.setGravity(Gravity.CENTER_VERTICAL);
        chipScroll.addView(chipsRow, new FrameLayout.LayoutParams(-2, -2));
        addView(chipScroll, new LinearLayout.LayoutParams(-1, -2));

        searchWrap = Ui.row(a);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 8), 0);
        ImageView sIcon = new ImageView(a);
        sIcon.setImageResource(R.drawable.ic_v_search);
        sIcon.setImageTintList(ColorStateList.valueOf(TsuyuTheme.MUTED));
        searchWrap.addView(sIcon, Ui.lp(a, 18, 18));

        searchInput = new EditText(a);
        searchInput.setBackground(null);
        searchInput.setHint("Фильтр по названию…");
        searchInput.setHintTextColor(TsuyuTheme.MUTED);
        searchInput.setTextColor(TsuyuTheme.TEXT);
        searchInput.setTextSize(13.5f);
        searchInput.setSingleLine(true);
        searchInput.setPadding(Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 6), Ui.dp(a, 8));
        LinearLayout.LayoutParams sip = new LinearLayout.LayoutParams(0, -2, 1f);
        searchWrap.addView(searchInput, sip);

        searchClear = new ImageView(a);
        searchClear.setImageResource(R.drawable.ic_v_close);
        searchClear.setImageTintList(ColorStateList.valueOf(TsuyuTheme.MUTED));
        int cp = Ui.dp(a, 6);
        searchClear.setPadding(cp, cp, cp, cp);
        searchClear.setVisibility(GONE);
        searchClear.setOnClickListener(v -> searchInput.setText(""));
        searchWrap.addView(searchClear, Ui.lp(a, 30, 30));

        LinearLayout.LayoutParams swp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 42));
        swp.leftMargin = padH;
        swp.rightMargin = padH;
        swp.bottomMargin = Ui.dp(a, 6);
        searchWrap.setVisibility(GONE);
        addView(searchWrap, swp);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s == null ? "" : s.toString().trim();
                searchClear.setVisibility(searchQuery.isEmpty() ? GONE : VISIBLE);
                updateListOnly();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        LinearLayout toolbar = Ui.row(a);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(padH, Ui.dp(a, 2), padH, Ui.dp(a, 8));
        countLabel = Ui.text(a, "", 12, TsuyuTheme.MUTED, false);
        toolbar.addView(countLabel, new LinearLayout.LayoutParams(0, -2, 1f));

        sortBtn = Ui.row(a);
        sortBtn.setGravity(Gravity.CENTER_VERTICAL);
        sortBtn.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6));
        ImageView sortIcon = new ImageView(a);
        sortIcon.setImageResource(R.drawable.ic_v_sliders);
        sortIcon.setImageTintList(ColorStateList.valueOf(TsuyuTheme.TEXT_SEC));
        sortBtn.addView(sortIcon, Ui.lp(a, 15, 15));
        sortLabel = Ui.text(a, SORT_SHORT[0], 12, TsuyuTheme.TEXT_SEC, true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, -2);
        slp.leftMargin = Ui.dp(a, 6);
        sortBtn.addView(sortLabel, slp);
        TsuyuMotion.ripplePress(sortBtn);
        sortBtn.setOnClickListener(v -> showSortDialog());
        toolbar.addView(sortBtn, new LinearLayout.LayoutParams(-2, -2));
        addView(toolbar, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout host = new FrameLayout(a);
        int span = computeSpan();
        layoutManager = new GridLayoutManager(a, span);
        recycler = new RecyclerView(a);
        recycler.setLayoutManager(layoutManager);
        recycler.setClipToPadding(false);
        recycler.setOverScrollMode(OVER_SCROLL_NEVER);
        recycler.setItemAnimator(null);
        int gap = Ui.dp(a, 10);
        recycler.setPadding(padH - gap / 2, Ui.dp(a, 2), padH - gap / 2, Ui.dp(a, 92));
        recycler.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                int half = gap / 2;
                outRect.set(half, 0, half, Ui.dp(a, 14));
            }
        });
        adapter = new CardAdapter();
        recycler.setAdapter(adapter);
        host.addView(recycler, new FrameLayout.LayoutParams(-1, -1));

        emptyBox = Ui.column(a);
        emptyBox.setGravity(Gravity.CENTER);
        emptyBox.setPadding(Ui.dp(a, 32), Ui.dp(a, 32), Ui.dp(a, 32), Ui.dp(a, 72));
        ImageView emptyIcon = new ImageView(a);
        emptyIcon.setImageResource(R.drawable.ic_v_bookmark);
        emptyIcon.setImageTintList(ColorStateList.valueOf(TsuyuTheme.MUTED));
        emptyBox.addView(emptyIcon, Ui.lp(a, 52, 52));
        Ui.space(emptyBox, 14);
        emptyTitle = Ui.text(a, "Коллекция пока пуста", 18, TsuyuTheme.TEXT, true);
        emptyTitle.setGravity(Gravity.CENTER);
        emptyBox.addView(emptyTitle);
        Ui.space(emptyBox, 8);
        emptySub = Ui.text(a, "Добавляйте аниме в «Смотрю», «В планах» или «Просмотрено» на карточке тайтла.", 13, TsuyuTheme.MUTED, false);
        emptySub.setGravity(Gravity.CENTER);
        emptyBox.addView(emptySub);
        Ui.space(emptyBox, 18);
        emptyBtn = Ui.button(a, "Открыть каталог", true, () -> {
            if (this.onOpenCatalog != null) this.onOpenCatalog.run();
        });
        emptyBtn.setPadding(Ui.dp(a, 24), Ui.dp(a, 12), Ui.dp(a, 24), Ui.dp(a, 12));
        emptyBox.addView(emptyBtn, new LinearLayout.LayoutParams(-2, -2));
        emptyBox.setVisibility(GONE);
        host.addView(emptyBox, new FrameLayout.LayoutParams(-1, -1));

        addView(host, new LinearLayout.LayoutParams(-1, 0, 1f));
        TsuyuTheme.applyCustomFont(this);
        refresh();
    }

    public void attachNavController(TsuyuChrome.NavController nav) {
        if (navScrollListener != null) recycler.removeOnScrollListener(navScrollListener);
        if (nav != null) {
            navScrollListener = TsuyuChrome.autoHideScrollListener(nav);
            recycler.addOnScrollListener(navScrollListener);
        }
    }

    private int computeSpan() {
        int wDp = activity.getResources().getConfiguration().screenWidthDp;
        if (wDp >= 860) return 5;
        if (wDp >= 600) return 4;
        if (wDp < 340) return 2;
        return 3;
    }

    private void showSortDialog() {
        Ui.singleChoice(activity, "Сортировка", SORT_LABELS, sortMode, null, pos -> {
            if (pos >= 0 && pos < SORT_LABELS.length) {
                sortMode = pos;
                sortLabel.setText(SORT_SHORT[pos]);
                updateListOnly();
            }
        });
    }

    public void refresh() {
        int span = computeSpan();
        if (layoutManager.getSpanCount() != span) layoutManager.setSpanCount(span);
        int accent = TsuyuTheme.accent();
        int surface = TsuyuTheme.surfaceColor();
        int line = TsuyuTheme.lineColor();

        searchWrap.setBackground(TsuyuTheme.box(activity, surface, line, 12f, 0.9f));
        sortBtn.setBackground(TsuyuTheme.box(activity, surface, line, 10f, 0.85f));
        emptyBtn.setBackground(TsuyuTheme.box(activity, accent, 0, 12f, 0f));
        emptyBtn.setTextColor(TsuyuTheme.onAccent(accent));
        sortLabel.setText(SORT_SHORT[sortMode]);

        SecureStore store = App.app().store;
        List<Anime> all = new ArrayList<>();
        HashMap<String, Integer> counts = new HashMap<>();
        ArrayList<String> folders = new ArrayList<>();
        try {
            if (store != null) {
                all = TsuyuTheme.uniqueAnime(YoruBrain.visible(store.favorites("", "")));
                for (Anime a : all) {
                    String b = store.bucket(a);
                    counts.put(b, counts.getOrDefault(b, 0) + 1);
                }
                folders = store.libraryFolders();
            }
        } catch (Throwable ignored) {}

        int total = all.size();
        int watching = counts.getOrDefault("watching", 0);
        int completed = counts.getOrDefault("completed", 0);
        int planned = counts.getOrDefault("planned", 0);

        statsRow.removeAllViews();
        statsRow.setVisibility(total > 0 ? VISIBLE : GONE);
        if (total > 0) {
            addStatPill("Всего", String.valueOf(total), TsuyuTheme.TEXT, surface, line, true);
            addStatPill("Смотрю", String.valueOf(watching), TsuyuTheme.accentLink(accent), surface, line, true);
            addStatPill("В планах", String.valueOf(planned), TsuyuTheme.TEXT_SEC, surface, line, true);
            addStatPill("Готово", String.valueOf(completed), 0xff4ade80, surface, line, false);
        }

        searchWrap.setVisibility(total >= 6 ? VISIBLE : GONE);
        if (total < 6 && !searchQuery.isEmpty()) {
            searchQuery = "";
            searchInput.setText("");
        }

        chipsRow.removeAllViews();
        chipsRow.setVisibility(total > 0 || !folders.isEmpty() ? VISIBLE : GONE);
        addFilterChip("Все", "", total, accent, surface, line);
        for (int i = 0; i < SecureStore.BUCKETS.length; i++) {
            String key = SecureStore.BUCKETS[i];
            int c = counts.getOrDefault(key, 0);
            if (c > 0 || key.equals(selectedBucket) || "watching".equals(key) || "planned".equals(key) || "completed".equals(key)) {
                addFilterChip(SecureStore.BUCKET_LABELS[i], key, c, accent, surface, line);
            }
        }
        for (String folder : folders) {
            int fc = 0;
            try {
                if (store != null) fc = store.favorites("folder:" + folder, "").size();
            } catch (Throwable ignored) {}
            addFilterChip(folder, "folder:" + folder, fc, accent, surface, line);
        }

        updateListOnly();
    }

    private void addStatPill(String label, String value, int valueColor, int surface, int line, boolean addRightMargin) {
        LinearLayout pill = Ui.column(activity);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 8), Ui.dp(activity, 6), Ui.dp(activity, 8));
        pill.setBackground(TsuyuTheme.box(activity, surface, line, 12f, 0.85f));
        TextView tvVal = Ui.text(activity, value, 16, valueColor, true);
        tvVal.setGravity(Gravity.CENTER);
        pill.addView(tvVal);
        TextView tvLbl = Ui.text(activity, label, 10, TsuyuTheme.MUTED, false);
        tvLbl.setMaxLines(1);
        tvLbl.setEllipsize(TextUtils.TruncateAt.END);
        tvLbl.setGravity(Gravity.CENTER);
        pill.addView(tvLbl);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        if (addRightMargin) lp.rightMargin = Ui.dp(activity, 8);
        statsRow.addView(pill, lp);
    }

    private void addFilterChip(String title, String value, int count, int accent, int surface, int line) {
        boolean active = value.equals(selectedBucket);
        String text = count > 0 ? title + " · " + count : title;
        TextView chip = Ui.text(activity, text, 12, active ? TsuyuTheme.onAccent(accent) : TsuyuTheme.TEXT_SEC, active);
        chip.setMaxLines(1);
        chip.setPadding(Ui.dp(activity, 13), Ui.dp(activity, 7), Ui.dp(activity, 13), Ui.dp(activity, 7));
        chip.setBackground(TsuyuTheme.box(activity, active ? accent : surface, active ? accent : line, 18f, active ? 0f : 0.85f));
        TsuyuMotion.ripplePress(chip);
        chip.setOnClickListener(v -> {
            if (selectedBucket.equals(value)) return;
            TsuyuMotion.hapticTick(v);
            selectedBucket = value;
            refresh();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.dp(activity, 8);
        chipsRow.addView(chip, lp);
    }

    private void updateListOnly() {
        SecureStore store = App.app().store;
        ArrayList<Anime> rows = new ArrayList<>();
        try {
            if (store != null) {
                rows.addAll(TsuyuTheme.uniqueAnime(YoruBrain.visible(store.favorites(selectedBucket, searchQuery))));
            }
        } catch (Throwable ignored) {}

        rows.sort((a, b) -> {
            if (store != null) {
                int p = Boolean.compare(store.pinned(b), store.pinned(a));
                if (p != 0) return p;
            }
            if (sortMode == 1) {
                int sc = Double.compare(b.score, a.score);
                if (sc != 0) return sc;
            } else if (sortMode == 2) {
                int yc = Integer.compare(b.year, a.year);
                if (yc != 0) return yc;
            } else if (sortMode == 3) {
                int ay = a.year > 0 ? a.year : 9999;
                int by = b.year > 0 ? b.year : 9999;
                int yc = Integer.compare(ay, by);
                if (yc != 0) return yc;
            }
            return YoruBrain.title(a).compareToIgnoreCase(YoruBrain.title(b));
        });

        int n = rows.size();
        countLabel.setText(n > 0 ? pluralTitles(n) : "");
        sortBtn.setVisibility(n > 1 ? VISIBLE : GONE);

        if (rows.isEmpty()) {
            recycler.setVisibility(GONE);
            emptyBox.setVisibility(VISIBLE);
            boolean filtered = !selectedBucket.isEmpty() || !searchQuery.isEmpty();
            emptyTitle.setText(filtered ? "Ничего не найдено" : "Коллекция пока пуста");
            emptySub.setText(filtered
                    ? "Попробуйте выбрать другой раздел или очистить фильтр поиска."
                    : "Добавляйте аниме в «Смотрю», «В планах» или «Просмотрено» на карточке тайтла.");
            emptyBtn.setVisibility(filtered ? GONE : VISIBLE);
        } else {
            emptyBox.setVisibility(GONE);
            recycler.setVisibility(VISIBLE);
        }
        adapter.submit(rows);
    }

    private static String pluralTitles(int n) {
        int m = n % 10;
        int h = n % 100;
        if (m == 1 && h != 11) return n + " тайтл";
        if (m >= 2 && m <= 4 && (h < 12 || h > 14)) return n + " тайтла";
        return n + " тайтлов";
    }

    private static int bucketColor(String bucket, int accent) {
        if ("watching".equals(bucket)) return accent;
        if ("completed".equals(bucket)) return 0xff16a34a;
        if ("onhold".equals(bucket)) return 0xffd97706;
        if ("dropped".equals(bucket)) return 0xffdc2626;
        return 0xcc181c26;
    }

    private static String bucketShort(String bucket) {
        if ("watching".equals(bucket)) return "Смотрю";
        if ("completed".equals(bucket)) return "Готово";
        if ("planned".equals(bucket)) return "В планах";
        if ("onhold".equals(bucket)) return "Пауза";
        if ("dropped".equals(bucket)) return "Брошено";
        return "";
    }

    private final class CardAdapter extends RecyclerView.Adapter<CardVH> {
        private final ArrayList<Anime> items = new ArrayList<>();

        void submit(List<Anime> next) {
            items.clear();
            items.addAll(next);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public CardVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new CardVH();
        }

        @Override
        public void onBindViewHolder(@NonNull CardVH h, int position) {
            h.bind(items.get(position));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private final class CardVH extends RecyclerView.ViewHolder {
        final FrameLayout posterWrap;
        final ImageView poster;
        final TextView badgeStatus;
        final TextView badgeScore;
        final TextView badgeProgress;
        final View progressTrack;
        final View progressFill;
        final TextView title;
        final TextView meta;

        CardVH() {
            super(new LinearLayout(activity));
            LinearLayout root = (LinearLayout) itemView;
            root.setOrientation(VERTICAL);
            root.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));

            int wDp = activity.getResources().getConfiguration().screenWidthDp;
            int span = computeSpan();
            int cardWDp = Math.max(88, (wDp - 32 - (span - 1) * 10) / span);
            int posterH = Ui.dp(activity, cardWDp * 1.44f);

            posterWrap = new FrameLayout(activity);
            posterWrap.setClipToOutline(true);
            poster = new ImageView(activity);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            posterWrap.addView(poster, new FrameLayout.LayoutParams(-1, -1));

            View shade = new View(activity);
            GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0x22000000, 0xcc07080a});
            shade.setBackground(gd);
            FrameLayout.LayoutParams shp = new FrameLayout.LayoutParams(-1, Ui.dp(activity, 56), Gravity.BOTTOM);
            posterWrap.addView(shade, shp);

            badgeStatus = Ui.text(activity, "", 9, Color.WHITE, true);
            badgeStatus.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 3), Ui.dp(activity, 6), Ui.dp(activity, 3));
            badgeStatus.setMaxLines(1);
            FrameLayout.LayoutParams bsp = new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.TOP);
            bsp.setMargins(Ui.dp(activity, 6), Ui.dp(activity, 6), 0, 0);
            posterWrap.addView(badgeStatus, bsp);

            badgeScore = Ui.text(activity, "", 9, 0xfffef08a, true);
            badgeScore.setPadding(Ui.dp(activity, 5), Ui.dp(activity, 3), Ui.dp(activity, 5), Ui.dp(activity, 3));
            FrameLayout.LayoutParams bcp = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.TOP);
            bcp.setMargins(0, Ui.dp(activity, 6), Ui.dp(activity, 6), 0);
            posterWrap.addView(badgeScore, bcp);

            LinearLayout bottomBox = Ui.column(activity);
            bottomBox.setPadding(Ui.dp(activity, 7), 0, Ui.dp(activity, 7), Ui.dp(activity, 6));
            badgeProgress = Ui.text(activity, "", 10, 0xffe5e7eb, true);
            badgeProgress.setMaxLines(1);
            bottomBox.addView(badgeProgress);

            FrameLayout barFrame = new FrameLayout(activity);
            LinearLayout.LayoutParams bfp = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 3));
            bfp.topMargin = Ui.dp(activity, 3);
            progressTrack = new View(activity);
            progressTrack.setBackgroundColor(0x44ffffff);
            barFrame.addView(progressTrack, new FrameLayout.LayoutParams(-1, -1));
            progressFill = new View(activity);
            barFrame.addView(progressFill, new FrameLayout.LayoutParams(0, -1));
            bottomBox.addView(barFrame, bfp);
            posterWrap.addView(bottomBox, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

            root.addView(posterWrap, new LinearLayout.LayoutParams(-1, posterH));

            title = Ui.text(activity, "", 12, TsuyuTheme.TEXT, true);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
            tlp.topMargin = Ui.dp(activity, 6);
            root.addView(title, tlp);

            meta = Ui.text(activity, "", 10, TsuyuTheme.MUTED, false);
            meta.setMaxLines(1);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
            mlp.topMargin = Ui.dp(activity, 2);
            root.addView(meta, mlp);

            TsuyuMotion.ripplePress(root);
        }

        void bind(Anime a) {
            int accent = TsuyuTheme.accent();
            posterWrap.setBackground(TsuyuTheme.box(activity, TsuyuTheme.cardColor(), TsuyuTheme.lineColor(), 12f, 0.8f));
            App.app().images.load(poster, a);
            title.setText(YoruBrain.title(a));
            meta.setText(a.meta());

            SecureStore store = App.app().store;
            String bucket = store == null ? "" : store.bucket(a);
            boolean showStatus = selectedBucket.isEmpty() || selectedBucket.startsWith("folder:");
            String sText = bucketShort(bucket);
            if (showStatus && !sText.isEmpty()) {
                badgeStatus.setVisibility(VISIBLE);
                badgeStatus.setText(sText);
                int bg = bucketColor(bucket, accent);
                badgeStatus.setBackground(TsuyuTheme.box(activity, bg, 0, 6f, 0f));
                badgeStatus.setTextColor("watching".equals(bucket) ? TsuyuTheme.onAccent(accent) : Color.WHITE);
            } else {
                badgeStatus.setVisibility(GONE);
            }

            if (a.score > 0.1) {
                badgeScore.setVisibility(VISIBLE);
                badgeScore.setText(String.format(Locale.US, "★ %.1f", a.score));
                badgeScore.setBackground(TsuyuTheme.box(activity, 0xbb0b0d12, 0, 6f, 0f));
            } else {
                badgeScore.setVisibility(GONE);
            }

            double watchedEp = 0;
            try {
                if (store != null) {
                    JSONObject prog = store.progress(a);
                    if (prog != null) watchedEp = prog.optDouble("episode", 0);
                }
            } catch (Throwable ignored) {}
            int totalEp = Math.max(a.episodes, a.aired());
            if ("completed".equals(bucket) && totalEp > 0) watchedEp = totalEp;

            if (watchedEp > 0 || totalEp > 0) {
                String pText = totalEp > 0
                        ? Ui.number(watchedEp) + " / " + totalEp + " с."
                        : "Серия " + Ui.number(watchedEp);
                badgeProgress.setText(pText);
                badgeProgress.setVisibility(VISIBLE);
                float frac = totalEp > 0 ? Math.max(0f, Math.min(1f, (float) (watchedEp / totalEp))) : 0f;
                View parentBar = (View) progressTrack.getParent();
                if (frac > 0.01f) {
                    parentBar.setVisibility(VISIBLE);
                    progressFill.setBackgroundColor("completed".equals(bucket) ? 0xff4ade80 : accent);
                    posterWrap.post(() -> {
                        int w = progressTrack.getWidth();
                        if (w > 0) {
                            ViewGroup.LayoutParams lp = progressFill.getLayoutParams();
                            lp.width = Math.max(Ui.dp(activity, 4), Math.round(w * frac));
                            progressFill.setLayoutParams(lp);
                        }
                    });
                } else {
                    parentBar.setVisibility(GONE);
                }
            } else {
                badgeProgress.setVisibility(GONE);
                ((View) progressTrack.getParent()).setVisibility(GONE);
            }

            itemView.setOnClickListener(v -> Ui.openDetails(activity, a, poster));
            itemView.setOnLongClickListener(v -> {
                TsuyuMotion.haptic(v);
                TsuyuChrome.showAnimeMenu(activity, a, CollectionView.this::refresh);
                return true;
            });
        }
    }
}
