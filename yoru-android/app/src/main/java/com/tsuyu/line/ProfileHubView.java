package com.tsuyu.line;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Build;
import android.provider.MediaStore;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.media3.exoplayer.offline.Download;
import com.google.android.material.materialswitch.MaterialSwitch;
import org.json.JSONObject;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

public final class ProfileHubView extends ScrollView {
    private WeakReference<ImageView> editingAvatarPreview;
    private WeakReference<View> editingAvatarReset;
    private WeakReference<ImageView> headerAvatarView;

    public interface Host {
        void openSettings();
        void openAppearance();
        void openHistory();
        void openDownloads();
        void openCollection();
        void openCalendar();
        void openTelegram();
    }

    private final Activity activity;
    private final Host host;
    private final LinearLayout body;
    private TextView bellBadge;
    private final Runnable alertsListener = () -> post(this::updateBellBadge);

    public ProfileHubView(Activity a, Host host) {
        super(a);
        this.activity = a;
        this.host = host;
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        body = Ui.column(a);
        body.setClipToPadding(false);
        addView(body, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        refresh();
    }

    private void updateBellBadge() {
        if (bellBadge == null || activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        try {
            TsuyuChrome.bindBellBadge(bellBadge, TsuyuTheme.unreadAlertsCount());
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        try { TsuyuTheme.addAlertsListener(alertsListener); } catch (Throwable ignored) {}
        post(this::updateBellBadge);
    }

    @Override
    protected void onDetachedFromWindow() {
        try { TsuyuTheme.removeAlertsListener(alertsListener); } catch (Throwable ignored) {}
        super.onDetachedFromWindow();
    }

    public void refresh() {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        body.removeAllViews();
        bellBadge = null;

        int wDp = activity.getResources().getConfiguration().screenWidthDp;
        int padH = Ui.dp(activity, wDp < 340 ? 12 : (wDp >= 600 ? 24 : 16));
        body.setPadding(padH, Ui.dp(activity, 14), padH, Ui.dp(activity, 28));

        int accent = TsuyuTheme.accent();
        int link = TsuyuTheme.accentLink(accent);
        int surface = TsuyuTheme.surfaceColor();
        int card = TsuyuTheme.cardColor();
        int line = TsuyuTheme.lineColor();
        int cardW = wDp < 340 ? 176 : (wDp >= 600 ? 224 : 204);
        int thumbH = Math.round(cardW * 9f / 16f);

        try {
            body.addView(buildHeader(wDp, card, line, link), new LinearLayout.LayoutParams(-1, -2));
        } catch (Throwable ignored) {}

        Ui.space(body, 20);

        List<Anime> history = new ArrayList<>();
        try {
            App app = App.app();
            if (app != null && app.store != null && app.store.ready()) {
                List<Anime> raw = app.store.recent();
                if (raw != null) {
                    for (Anime item : raw) {
                        if (item != null && Anime.valid(item)) history.add(item);
                    }
                }
            }
        } catch (Throwable ignored) {}

        try {
            body.addView(buildSectionHeader("История просмотра", history.isEmpty() ? "" : "Показать все", link, () -> {
                if (host != null) host.openHistory();
            }), new LinearLayout.LayoutParams(-1, -2));
            Ui.space(body, 10);
            if (history.isEmpty()) {
                body.addView(buildEmptyCard("История пока пуста", "Открытые серии появятся здесь", surface, line), new LinearLayout.LayoutParams(-1, -2));
            } else {
                body.addView(buildHistoryRow(history, cardW, thumbH, surface, card, line, accent), new LinearLayout.LayoutParams(-1, -2));
            }
        } catch (Throwable ignored) {}

        Ui.space(body, 22);

        List<Download> downloads = new ArrayList<>();
        long offlineBytes = 0L;
        try {
            App app = App.app();
            if (app != null) {
                DownloadHub hub = app.downloads();
                if (hub != null) {
                    List<Download> all = hub.all();
                    if (all != null) downloads.addAll(all);
                }
                if (app.mediaCache != null) offlineBytes = app.mediaCache.offlineBytes();
            }
        } catch (Throwable ignored) {}

        try {
            body.addView(buildSectionHeader("Скачанное", downloads.isEmpty() ? "" : "Открыть все", link, () -> {
                if (host != null) host.openDownloads();
            }), new LinearLayout.LayoutParams(-1, -2));
            Ui.space(body, 10);
            body.addView(buildDownloadsCard(downloads, offlineBytes, surface, card, line, accent, link), new LinearLayout.LayoutParams(-1, -2));
        } catch (Throwable ignored) {}

        Ui.space(body, 22);

        List<Anime> watchLater = new ArrayList<>();
        try {
            App app = App.app();
            if (app != null && app.store != null && app.store.ready()) {
                List<Anime> q = app.store.watchQueue();
                if (q != null) {
                    for (Anime item : q) {
                        if (item != null && Anime.valid(item)) watchLater.add(item);
                    }
                }
                if (watchLater.isEmpty()) {
                    List<Anime> planned = app.store.favorites("planned", "");
                    if (planned != null) {
                        for (Anime item : planned) {
                            if (item != null && Anime.valid(item)) watchLater.add(item);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        try {
            body.addView(buildSectionHeader("Смотреть позже", watchLater.isEmpty() ? "" : "Показать все", link, () -> FeaturePanels.queue(activity)), new LinearLayout.LayoutParams(-1, -2));
            Ui.space(body, 10);
            if (watchLater.isEmpty()) {
                body.addView(buildEmptyCard("Список пуст", "Откладывайте тайтлы из карточки аниме", surface, line), new LinearLayout.LayoutParams(-1, -2));
            } else {
                body.addView(buildWatchLaterRow(watchLater, cardW, thumbH, surface, card, line, accent), new LinearLayout.LayoutParams(-1, -2));
            }
        } catch (Throwable ignored) {}

        Ui.space(body, 22);

        try {
            body.addView(buildLinksPanel(surface, line), new LinearLayout.LayoutParams(-1, -2));
        } catch (Throwable ignored) {}

        try {
            TsuyuTheme.applyCustomFont(body);
        } catch (Throwable ignored) {}
    }

    private View buildHeader(int wDp, int card, int line, int link) {
        LinearLayout row = Ui.row(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);

        int avSize = Ui.dp(activity, wDp < 340 ? 58 : (wDp >= 600 ? 74 : 66));
        FrameLayout avatarWrap = new FrameLayout(activity);
        if (TsuyuTheme.isSquareStyle(activity)) {
            avatarWrap.setBackground(TsuyuTheme.box(activity, card, line, 14f, 1f));
        } else {
            avatarWrap.setBackground(TsuyuTheme.circle(activity, card, line, 1f));
        }
        int inset = Math.max(1, Ui.dp(activity, 1));
        avatarWrap.setPadding(inset, inset, inset, inset);
        ImageView avatar = new ImageView(activity);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        TsuyuTheme.bindProfileAvatar(avatar, activity);
        avatar.setContentDescription("Профиль");
        if (TsuyuTheme.isSquareStyle(activity)) {
            avatar.setBackground(TsuyuTheme.box(activity, Color.TRANSPARENT, 0, 12f, 0f));
            avatar.setClipToOutline(true);
        } else {
            TsuyuTheme.clipCircle(avatar);
        }
        headerAvatarView = new WeakReference<>(avatar);
        avatarWrap.addView(avatar, new FrameLayout.LayoutParams(-1, -1));
        avatarWrap.setOnClickListener(v -> showEditProfileDialog());
        TsuyuMotion.ripplePress(avatarWrap);
        row.addView(avatarWrap, new LinearLayout.LayoutParams(avSize, avSize));

        LinearLayout info = Ui.column(activity);
        info.setPadding(Ui.dp(activity, 14), 0, Ui.dp(activity, 8), 0);
        TextView name = Ui.text(activity, TsuyuTheme.profileName(activity), wDp < 340 ? 20 : 22, TsuyuTheme.TEXT, true);
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setOnClickListener(v -> showEditProfileDialog());
        info.addView(name, new LinearLayout.LayoutParams(-1, -2));

        Ui.space(info, 3);

        LinearLayout editLink = Ui.row(activity);
        editLink.setGravity(Gravity.CENTER_VERTICAL);
        editLink.setBackgroundResource(R.drawable.bg_ripple_round_10);
        editLink.setPadding(0, Ui.dp(activity, 2), Ui.dp(activity, 4), Ui.dp(activity, 2));
        TextView editText = Ui.text(activity, "Настроить профиль", 13, link, true);
        editText.setMaxLines(1);
        editText.setEllipsize(TextUtils.TruncateAt.END);
        editLink.addView(editText, new LinearLayout.LayoutParams(-2, -2));
        ImageView chev = vecIcon(R.drawable.ic_v_chevron_right, 16, link);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Ui.dp(activity, 16), Ui.dp(activity, 16));
        clp.leftMargin = Ui.dp(activity, 2);
        editLink.addView(chev, clp);
        editLink.setOnClickListener(v -> showEditProfileDialog());
        info.addView(editLink, new LinearLayout.LayoutParams(-2, -2));
        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

        int btnSize = Ui.dp(activity, 42);
        FrameLayout bellWrap = new FrameLayout(activity);
        bellWrap.setBackgroundResource(R.drawable.bg_circle_card);
        bellWrap.setClickable(true);
        bellWrap.setFocusable(true);
        bellWrap.setContentDescription("Уведомления");
        ImageView bellIc = vecIcon(R.drawable.ic_v_bell, 21, TsuyuTheme.TEXT);
        bellWrap.addView(bellIc, new FrameLayout.LayoutParams(Ui.dp(activity, 21), Ui.dp(activity, 21), Gravity.CENTER));
        TextView badge = Ui.text(activity, "", 10, Color.WHITE, true);
        badge.setTextSize(9.5f);
        badge.setBackgroundResource(R.drawable.bg_badge_red);
        badge.setGravity(Gravity.CENTER);
        badge.setMinWidth(Ui.dp(activity, 17));
        badge.setPadding(Ui.dp(activity, 4), 0, Ui.dp(activity, 4), 0);
        badge.setVisibility(View.GONE);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-2, Ui.dp(activity, 17), Gravity.TOP | Gravity.END);
        blp.topMargin = Ui.dp(activity, 2);
        blp.rightMargin = Ui.dp(activity, 1);
        bellWrap.addView(badge, blp);
        bellBadge = badge;
        bellWrap.setOnClickListener(v -> {
            try { TsuyuChrome.showNotificationsSheet(activity); } catch (Throwable ignored) {}
        });
        LinearLayout.LayoutParams bellLp = new LinearLayout.LayoutParams(btnSize, btnSize);
        bellLp.rightMargin = Ui.dp(activity, 8);
        row.addView(bellWrap, bellLp);
        updateBellBadge();

        FrameLayout settingsWrap = new FrameLayout(activity);
        settingsWrap.setBackgroundResource(R.drawable.bg_circle_card);
        settingsWrap.setClickable(true);
        settingsWrap.setFocusable(true);
        settingsWrap.setContentDescription("Настройки");
        ImageView gearIc = vecIcon(R.drawable.ic_v_settings, 21, TsuyuTheme.TEXT);
        settingsWrap.addView(gearIc, new FrameLayout.LayoutParams(Ui.dp(activity, 21), Ui.dp(activity, 21), Gravity.CENTER));
        settingsWrap.setOnClickListener(v -> {
            if (host != null) host.openSettings();
        });
        row.addView(settingsWrap, new LinearLayout.LayoutParams(btnSize, btnSize));

        return row;
    }

    private View buildSectionHeader(String title, String action, int link, Runnable onAction) {
        LinearLayout row = Ui.row(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = Ui.text(activity, title, 18, TsuyuTheme.TEXT, true);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
        if (action != null && !action.isEmpty() && onAction != null) {
            LinearLayout wrap = Ui.row(activity);
            wrap.setGravity(Gravity.CENTER_VERTICAL);
            wrap.setBackgroundResource(R.drawable.bg_ripple_round_10);
            wrap.setPadding(Ui.dp(activity, 8), Ui.dp(activity, 4), Ui.dp(activity, 2), Ui.dp(activity, 4));
            TextView atv = Ui.text(activity, action, 13, link, true);
            atv.setMaxLines(1);
            wrap.addView(atv, new LinearLayout.LayoutParams(-2, -2));
            ImageView ch = vecIcon(R.drawable.ic_v_chevron_right, 16, link);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Ui.dp(activity, 16), Ui.dp(activity, 16));
            clp.leftMargin = Ui.dp(activity, 2);
            wrap.addView(ch, clp);
            wrap.setOnClickListener(v -> onAction.run());
            row.addView(wrap, new LinearLayout.LayoutParams(-2, -2));
        }
        return row;
    }

    private View buildHistoryRow(List<Anime> history, int cardW, int thumbH, int surface, int cardBg, int line, int accent) {
        HorizontalScrollView hsv = new HorizontalScrollView(activity);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setOverScrollMode(OVER_SCROLL_NEVER);
        LinearLayout strip = Ui.row(activity);
        int limit = Math.min(history.size(), 12);
        int gap = Ui.dp(activity, 10);
        int wPx = Ui.dp(activity, cardW);
        for (int i = 0; i < limit; i++) {
            Anime a = history.get(i);
            if (a == null) continue;
            try {
                View c = buildMiniCard(a, true, thumbH, surface, cardBg, line, accent);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(wPx, -2);
                if (i < limit - 1) lp.rightMargin = gap;
                strip.addView(c, lp);
            } catch (Throwable ignored) {}
        }
        hsv.addView(strip, new FrameLayout.LayoutParams(-2, -2));
        return hsv;
    }

    private View buildWatchLaterRow(List<Anime> items, int cardW, int thumbH, int surface, int cardBg, int line, int accent) {
        HorizontalScrollView hsv = new HorizontalScrollView(activity);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setOverScrollMode(OVER_SCROLL_NEVER);
        LinearLayout strip = Ui.row(activity);
        int limit = Math.min(items.size(), 12);
        int gap = Ui.dp(activity, 10);
        int wPx = Ui.dp(activity, cardW);
        for (int i = 0; i < limit; i++) {
            Anime a = items.get(i);
            if (a == null) continue;
            try {
                View c = buildMiniCard(a, false, thumbH, surface, cardBg, line, accent);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(wPx, -2);
                if (i < limit - 1) lp.rightMargin = gap;
                strip.addView(c, lp);
            } catch (Throwable ignored) {}
        }
        hsv.addView(strip, new FrameLayout.LayoutParams(-2, -2));
        return hsv;
    }

    private View buildMiniCard(Anime a, boolean isHistory, int thumbH, int surface, int cardBg, int line, int accent) {
        float r12 = TsuyuTheme.radius(activity, 12f);
        LinearLayout card = Ui.column(activity);
        card.setBackground(TsuyuTheme.box(activity, surface, line, r12, 0.8f));
        TsuyuTheme.clipRound(card, activity, r12);

        FrameLayout thumbBox = new FrameLayout(activity);
        thumbBox.setBackgroundColor(cardBg);
        ImageView img = new ImageView(activity);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        TsuyuTheme.loadWideThumb(img, a);
        thumbBox.addView(img, new FrameLayout.LayoutParams(-1, -1));

        if (isHistory) {
            String dur = TsuyuTheme.durationBadge(a);
            if (dur != null && !dur.isEmpty()) {
                TextView badge = Ui.text(activity, dur, 10, Color.WHITE, true);
                badge.setBackgroundResource(R.drawable.bg_pill_dark);
                badge.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 2), Ui.dp(activity, 6), Ui.dp(activity, 2));
                FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
                blp.rightMargin = Ui.dp(activity, 6);
                blp.bottomMargin = Ui.dp(activity, 7);
                thumbBox.addView(badge, blp);
            }
        } else {
            FrameLayout clockWrap = new FrameLayout(activity);
            clockWrap.setBackgroundResource(R.drawable.bg_circle_dark_sm);
            ImageView clockIc = vecIcon(R.drawable.ic_v_clock, 15, Color.WHITE);
            clockWrap.addView(clockIc, new FrameLayout.LayoutParams(Ui.dp(activity, 15), Ui.dp(activity, 15), Gravity.CENTER));
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(Ui.dp(activity, 28), Ui.dp(activity, 28), Gravity.TOP | Gravity.END);
            clp.topMargin = Ui.dp(activity, 7);
            clp.rightMargin = Ui.dp(activity, 7);
            thumbBox.addView(clockWrap, clp);
        }

        float frac = TsuyuTheme.progressFraction(a);
        if (isHistory && frac <= 0f) frac = 0.08f;
        if (frac > 0f) {
            float clamped = Math.max(0.04f, Math.min(1f, frac));
            LinearLayout track = Ui.row(activity);
            track.setBackgroundColor(0x55ffffff);
            track.setWeightSum(1f);
            View fill = new View(activity);
            fill.setBackgroundColor(accent);
            track.addView(fill, new LinearLayout.LayoutParams(0, -1, clamped));
            if (clamped < 1f) {
                View rest = new View(activity);
                track.addView(rest, new LinearLayout.LayoutParams(0, -1, 1f - clamped));
            }
            thumbBox.addView(track, new FrameLayout.LayoutParams(-1, Ui.dp(activity, 3), Gravity.BOTTOM));
        }

        card.addView(thumbBox, new LinearLayout.LayoutParams(-1, Ui.dp(activity, thumbH)));

        LinearLayout foot = Ui.column(activity);
        foot.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 8), Ui.dp(activity, 10), Ui.dp(activity, 10));
        TextView title = Ui.text(activity, YoruBrain.title(a), 14, TsuyuTheme.TEXT, true);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        foot.addView(title, new LinearLayout.LayoutParams(-1, -2));
        Ui.space(foot, 2);

        if (isHistory) {
            JSONObject prog = null;
            try {
                App app = App.app();
                if (app != null && app.store != null) prog = app.store.progress(a);
            } catch (Throwable ignored) {}
            double ep = prog != null ? prog.optDouble("episode", 1) : 1;
            long seekMs = prog != null ? prog.optLong("time", 0) * 1000L : -1;
            TextView sub = Ui.text(activity, "Серия " + Ui.number(ep), 12, TsuyuTheme.MUTED, false);
            sub.setMaxLines(1);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            foot.addView(sub, new LinearLayout.LayoutParams(-1, -2));
            card.setOnClickListener(v -> Ui.openPlayer(activity, a, "auto", ep, seekMs));
            card.setOnLongClickListener(v -> { Ui.openDetails(activity, a, img); return true; });
        } else {
            String subText = a.episodesLine();
            if (subText == null || subText.isEmpty()) subText = a.statusLabel();
            TextView sub = Ui.text(activity, subText == null ? "" : subText, 12, TsuyuTheme.MUTED, false);
            sub.setMaxLines(1);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            foot.addView(sub, new LinearLayout.LayoutParams(-1, -2));
            card.setOnClickListener(v -> Ui.openDetails(activity, a, img));
        }

        card.addView(foot, new LinearLayout.LayoutParams(-1, -2));
        TsuyuMotion.ripplePress(card);
        return card;
    }

    private View buildDownloadsCard(List<Download> downloads, long offlineBytes, int surface, int cardBg, int line, int accent, int link) {
        float r14 = TsuyuTheme.radius(activity, 14f);
        float r10 = TsuyuTheme.radius(activity, 10f);
        LinearLayout card = Ui.row(activity);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 10), Ui.dp(activity, 8), Ui.dp(activity, 10));
        card.setBackground(TsuyuTheme.box(activity, surface, line, r14, 0.8f));

        Anime latest = null;
        int completedCount = 0;
        for (Download d : downloads) {
            if (d == null) continue;
            if (d.state == Download.STATE_COMPLETED) completedCount++;
            if (latest == null) {
                try {
                    JSONObject meta = DownloadHub.metadata(d);
                    if (meta != null && meta.optJSONObject("anime") != null) {
                        latest = Anime.from(meta.optJSONObject("anime"));
                    }
                } catch (Throwable ignored) {}
            }
        }

        FrameLayout thumbBox = new FrameLayout(activity);
        thumbBox.setBackground(TsuyuTheme.box(activity, cardBg, 0, r10, 0f));
        TsuyuTheme.clipRound(thumbBox, activity, r10);
        if (latest != null) {
            ImageView img = new ImageView(activity);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            TsuyuTheme.loadWideThumb(img, latest);
            thumbBox.addView(img, new FrameLayout.LayoutParams(-1, -1));
        } else {
            ImageView ic = vecIcon(R.drawable.ic_v_download, 26, link);
            thumbBox.addView(ic, new FrameLayout.LayoutParams(Ui.dp(activity, 26), Ui.dp(activity, 26), Gravity.CENTER));
        }
        card.addView(thumbBox, Ui.lp(activity, 112, 66));

        LinearLayout info = Ui.column(activity);
        info.setPadding(Ui.dp(activity, 12), 0, Ui.dp(activity, 6), 0);
        TextView title = Ui.text(activity, latest != null ? YoruBrain.title(latest) : "Нет загрузок", 15, TsuyuTheme.TEXT, true);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(title, new LinearLayout.LayoutParams(-1, -2));
        Ui.space(info, 3);

        if (downloads.isEmpty()) {
            TextView metaTv = Ui.text(activity, "Сохраняйте серии для офлайна", 12, TsuyuTheme.MUTED, false);
            metaTv.setMaxLines(1);
            metaTv.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(metaTv, new LinearLayout.LayoutParams(-1, -2));
        } else {
            String meta = TsuyuTheme.seriesCountLabel(downloads.size());
            if (offlineBytes > 0) meta += " · " + Ui.bytes(offlineBytes);
            TextView metaTv = Ui.text(activity, meta, 12, TsuyuTheme.MUTED, false);
            metaTv.setMaxLines(1);
            metaTv.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(metaTv, new LinearLayout.LayoutParams(-1, -2));
            Ui.space(info, 4);
            LinearLayout status = Ui.row(activity);
            status.setGravity(Gravity.CENTER_VERTICAL);
            if (completedCount == downloads.size()) {
                ImageView chk = vecIcon(R.drawable.ic_v_check_circle, 15, accent);
                LinearLayout.LayoutParams ckp = new LinearLayout.LayoutParams(Ui.dp(activity, 15), Ui.dp(activity, 15));
                ckp.rightMargin = Ui.dp(activity, 5);
                status.addView(chk, ckp);
                status.addView(Ui.text(activity, "Скачано", 12, link, false));
            } else {
                status.addView(Ui.text(activity, "Загрузка (" + completedCount + "/" + downloads.size() + ")", 12, link, false));
            }
            info.addView(status, new LinearLayout.LayoutParams(-1, -2));
        }
        card.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageView more = vecIcon(R.drawable.ic_v_more_vert, 22, TsuyuTheme.MUTED);
        card.addView(more, Ui.lp(activity, 26, 26));

        TsuyuMotion.ripplePress(card);
        card.setOnClickListener(v -> {
            if (host != null) host.openDownloads();
        });
        return card;
    }

    private View buildEmptyCard(String title, String sub, int surface, int line) {
        float r14 = TsuyuTheme.radius(activity, 14f);
        LinearLayout box = Ui.column(activity);
        box.setBackground(TsuyuTheme.box(activity, surface, line, r14, 0.8f));
        box.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 16), Ui.dp(activity, 16), Ui.dp(activity, 16));
        box.addView(Ui.text(activity, title, 14, TsuyuTheme.TEXT, true));
        Ui.space(box, 3);
        box.addView(Ui.text(activity, sub, 12, TsuyuTheme.MUTED, false));
        return box;
    }

    private View buildLinksPanel(int surface, int line) {
        float r16 = TsuyuTheme.radius(activity, 16f);
        LinearLayout panel = Ui.column(activity);
        panel.setBackground(TsuyuTheme.box(activity, surface, line, r16, 0.8f));
        panel.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 4), Ui.dp(activity, 6), Ui.dp(activity, 4));

        int favCount = 0;
        try {
            App app = App.app();
            if (app != null && app.store != null) favCount = app.store.favoriteCount();
        } catch (Throwable ignored) {}

        addMenuRow(panel, R.drawable.ic_v_bookmark, "Моя коллекция", favCount > 0 ? String.valueOf(favCount) : "", () -> {
            if (host != null) host.openCollection();
        }, true);
        addMenuRow(panel, R.drawable.ic_v_sliders, "Оформление и темы", "", () -> {
            if (host != null) host.openAppearance();
        }, true);
        addMenuRow(panel, R.drawable.ic_v_settings, "Настройки приложения", "", () -> {
            if (host != null) host.openSettings();
        }, true);
        addMenuRow(panel, R.drawable.ic_v_telegram, "Telegram", "", () -> {
            if (host != null) host.openTelegram();
        }, false);

        return panel;
    }

    private void addMenuRow(LinearLayout panel, int iconRes, String title, String badge, Runnable onClick, boolean divider) {
        LinearLayout row = Ui.row(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(activity, 48));
        row.setBackgroundResource(R.drawable.bg_ripple_round_10);
        row.setClickable(true);
        row.setFocusable(true);
        row.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12));

        ImageView ic = vecIcon(iconRes, 22, TsuyuTheme.TEXT_SEC);
        row.addView(ic, Ui.lp(activity, 22, 22));

        TextView tv = Ui.text(activity, title, 14, TsuyuTheme.TEXT, false);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1f);
        tp.leftMargin = Ui.dp(activity, 14);
        row.addView(tv, tp);

        if (badge != null && !badge.isEmpty()) {
            TextView btv = Ui.text(activity, badge, 12, TsuyuTheme.MUTED, false);
            btv.setMaxLines(1);
            btv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.rightMargin = Ui.dp(activity, 6);
            row.addView(btv, bp);
        }

        ImageView chev = vecIcon(R.drawable.ic_v_chevron_right, 18, TsuyuTheme.SUBTLE);
        row.addView(chev, Ui.lp(activity, 18, 18));

        row.setOnClickListener(v -> {
            if (onClick != null) onClick.run();
        });
        panel.addView(row, new LinearLayout.LayoutParams(-1, -2));

        if (divider) {
            View sep = new View(activity);
            sep.setBackgroundColor(TsuyuTheme.DIVIDER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(activity, 0.7f)));
            lp.leftMargin = Ui.dp(activity, 44);
            panel.addView(sep, lp);
        }
    }

    private ImageView vecIcon(int resId, int sizeDp, int tint) {
        ImageView iv = new ImageView(activity);
        iv.setImageResource(resId);
        iv.setImageTintList(ColorStateList.valueOf(tint));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        iv.setLayoutParams(Ui.lp(activity, sizeDp, sizeDp));
        return iv;
    }

    public void onAvatarUpdated() {
        ImageView header = headerAvatarView == null ? null : headerAvatarView.get();
        if (header != null) TsuyuTheme.bindProfileAvatar(header, activity);
        ImageView preview = editingAvatarPreview == null ? null : editingAvatarPreview.get();
        if (preview != null) TsuyuTheme.bindProfileAvatar(preview, activity);
        View reset = editingAvatarReset == null ? null : editingAvatarReset.get();
        if (reset != null) reset.setVisibility(TsuyuTheme.hasCustomAvatar(activity) ? VISIBLE : GONE);
    }

    private void pickAvatarFromGallery() {
        if (!Ui.isAlive(activity)) return;
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                Intent pick = new Intent(MediaStore.ACTION_PICK_IMAGES);
                pick.setType("image/*");
                activity.startActivityForResult(pick, TsuyuTheme.REQ_PICK_AVATAR);
                return;
            }
        } catch (Throwable ignored) {}
        try {
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.setType("image/*");
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            activity.startActivityForResult(Intent.createChooser(pick, "Выберите фото для аватара"), TsuyuTheme.REQ_PICK_AVATAR);
            return;
        } catch (Throwable ignored) {}
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.setType("image/*");
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            activity.startActivityForResult(pick, TsuyuTheme.REQ_PICK_AVATAR);
        } catch (Throwable ignored) {
            Ui.toast(activity, "Не удалось открыть галерею");
        }
    }

    private void showEditProfileDialog() {
        int accent = TsuyuTheme.accent();
        LinearLayout col = Ui.column(activity);

        LinearLayout avatarRow = Ui.row(activity);
        avatarRow.setGravity(Gravity.CENTER_VERTICAL);
        int avSize = Ui.dp(activity, 72);
        FrameLayout avWrap = new FrameLayout(activity);
        avWrap.setBackground(TsuyuTheme.isSquareStyle(activity)
                ? TsuyuTheme.box(activity, TsuyuTheme.cardColor(), TsuyuTheme.lineColor(), 14f, 1.2f)
                : TsuyuTheme.circle(activity, TsuyuTheme.cardColor(), TsuyuTheme.lineColor(), 1.2f));
        int pad = Math.max(1, Ui.dp(activity, 2));
        avWrap.setPadding(pad, pad, pad, pad);
        ImageView preview = new ImageView(activity);
        TsuyuTheme.bindProfileAvatar(preview, activity);
        if (TsuyuTheme.isSquareStyle(activity)) {
            preview.setBackground(TsuyuTheme.box(activity, Color.TRANSPARENT, 0, 12f, 0f));
            preview.setClipToOutline(true);
        } else {
            TsuyuTheme.clipCircle(preview);
        }
        avWrap.addView(preview, new FrameLayout.LayoutParams(-1, -1));

        FrameLayout badge = new FrameLayout(activity);
        badge.setBackground(TsuyuTheme.circle(activity, accent, 0xff12161e, 1.5f));
        ImageView badgeIcon = new ImageView(activity);
        badgeIcon.setImageResource(R.drawable.ic_v_photos);
        badgeIcon.setImageTintList(ColorStateList.valueOf(TsuyuTheme.onAccent(accent)));
        int bp = Ui.dp(activity, 5);
        badgeIcon.setPadding(bp, bp, bp, bp);
        badge.addView(badgeIcon, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(Ui.dp(activity, 24), Ui.dp(activity, 24), Gravity.END | Gravity.BOTTOM);
        avWrap.addView(badge, badgeLp);
        avWrap.setOnClickListener(v -> {
            TsuyuMotion.haptic(v);
            pickAvatarFromGallery();
        });
        TsuyuMotion.ripplePress(avWrap);
        avatarRow.addView(avWrap, new LinearLayout.LayoutParams(avSize, avSize));

        LinearLayout avBtns = Ui.column(activity);
        avBtns.setPadding(Ui.dp(activity, 14), 0, 0, 0);
        avBtns.addView(Ui.text(activity, "Аватар профиля", 13, TsuyuTheme.TEXT, true));
        Ui.space(avBtns, 4);
        avBtns.addView(Ui.text(activity, "Google Фото или галерея", 11, TsuyuTheme.MUTED, false));
        Ui.space(avBtns, 8);
        LinearLayout btnLine = Ui.row(activity);
        btnLine.setGravity(Gravity.CENTER_VERTICAL);
        TextView chooseBtn = Ui.button(activity, "Выбрать фото", true, this::pickAvatarFromGallery);
        chooseBtn.setTextSize(12f);
        chooseBtn.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 8), Ui.dp(activity, 14), Ui.dp(activity, 8));
        btnLine.addView(chooseBtn, new LinearLayout.LayoutParams(-2, -2));
        TextView resetBtn = Ui.button(activity, "Сбросить", false, () -> {
            TsuyuTheme.clearCustomAvatar(activity);
            onAvatarUpdated();
            Ui.toast(activity, "Аватар сброшен");
        });
        resetBtn.setTextSize(12f);
        resetBtn.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8), Ui.dp(activity, 12), Ui.dp(activity, 8));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
        rlp.leftMargin = Ui.dp(activity, 8);
        resetBtn.setVisibility(TsuyuTheme.hasCustomAvatar(activity) ? VISIBLE : GONE);
        btnLine.addView(resetBtn, rlp);
        avBtns.addView(btnLine, new LinearLayout.LayoutParams(-1, -2));
        avatarRow.addView(avBtns, new LinearLayout.LayoutParams(0, -2, 1f));
        col.addView(avatarRow, new LinearLayout.LayoutParams(-1, -2));

        editingAvatarPreview = new WeakReference<>(preview);
        editingAvatarReset = new WeakReference<>(resetBtn);

        Ui.space(col, 16);
        col.addView(Ui.text(activity, "Имя в профиле", 12, TsuyuTheme.MUTED, false));
        Ui.space(col, 8);
        EditText edit = new EditText(activity);
        edit.setText(TsuyuTheme.profileName(activity));
        edit.setHint("Ваше имя");
        edit.setHintTextColor(TsuyuTheme.MUTED);
        edit.setTextColor(TsuyuTheme.TEXT);
        edit.setSingleLine(true);
        edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        edit.setBackground(TsuyuTheme.box(activity, TsuyuTheme.INPUT, TsuyuTheme.LINE, 12, 1f));
        edit.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 10), Ui.dp(activity, 14), Ui.dp(activity, 10));
        col.addView(edit, Ui.lp(activity, -1, 48));
        Ui.space(col, 10);
        boolean wasSquare = TsuyuTheme.isSquareStyle(activity);
        MaterialSwitch squareSwitch = Ui.switchRow(activity, col, "Строгая геометрия карточек", null, wasSquare);
        Ui.custom(activity, "Профиль", col, "Сохранить", () -> {
            String val = edit.getText() == null ? "" : edit.getText().toString().trim();
            boolean nowSquare = squareSwitch.isChecked();
            TsuyuTheme.setProfileName(activity, val);
            TsuyuTheme.setSquareStyle(activity, nowSquare);
            if (nowSquare != wasSquare && activity instanceof A1) {
                ((A1) activity).applyThemeLive(true);
            } else {
                refresh();
            }
            Ui.toast(activity, "Профиль обновлён");
        }, "Оформление", () -> {
            if (host != null) host.openAppearance();
        }, "Отмена");
    }
}
