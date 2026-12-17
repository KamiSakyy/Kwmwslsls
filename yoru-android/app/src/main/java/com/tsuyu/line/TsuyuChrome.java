package com.tsuyu.line;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.shape.CornerFamily;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.tsuyu.line.databinding.IncludeBottomNavBinding;
import com.tsuyu.line.databinding.IncludeNavRailBinding;
import com.tsuyu.line.databinding.ItemCompactVideoBinding;
import com.tsuyu.line.databinding.ItemFeedCardBinding;
import com.tsuyu.line.databinding.ItemGridVideoBinding;
import com.tsuyu.line.databinding.ItemNotificationRowBinding;
import com.tsuyu.line.databinding.ItemPosterCardBinding;
import com.tsuyu.line.databinding.ItemSheetRowBinding;
import com.tsuyu.line.databinding.ItemWallTileBinding;
import com.tsuyu.line.databinding.SheetChannelWallBinding;
import com.tsuyu.line.databinding.SheetTsuyuBinding;
import com.tsuyu.line.databinding.ViewSectionHeaderBinding;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

public final class TsuyuChrome {
    public static final int NAV_HOME = 0;
    public static final int NAV_CLIPS = 1;
    public static final int NAV_ARTS = 2;
    public static final int NAV_CALENDAR = 3;
    public static final int NAV_SUBS = 4;
    public static final int NAV_ME = 5;
    private static final int NAV_COUNT = 6;

    private static final int[] ICON_OUTLINE = {
            R.drawable.ic_v_home, R.drawable.ic_v_clips, R.drawable.ic_v_photos,
            R.drawable.ic_v_calendar, R.drawable.ic_v_subscriptions, R.drawable.ic_v_user
    };
    private static final int[] ICON_FILLED = {
            R.drawable.ic_v_home_filled, R.drawable.ic_v_clips_filled, R.drawable.ic_v_photos_filled,
            R.drawable.ic_v_calendar_filled, R.drawable.ic_v_subscriptions_filled, R.drawable.ic_v_user_filled
    };

    public interface NavListener {
        void onSelect(int index);
    }

    private TsuyuChrome() {}

    public static final class NavController {
        private final IncludeBottomNavBinding bottom;
        private final IncludeNavRailBinding rail;
        private final View[] navItems;
        private final ImageView[] navIcons;
        private final TextView[] navLabels;
        private final View[] railItems;
        private final ImageView[] railIcons;
        private final TextView[] railLabels;
        private int active = -2;
        private boolean hiddenByScroll;
        private boolean railMode;

        public NavController(IncludeBottomNavBinding bottom, IncludeNavRailBinding rail, NavListener listener) {
            this.bottom = bottom;
            this.rail = rail;
            if (bottom != null) {
                navItems = new View[]{bottom.navItem0, bottom.navItem1, bottom.navItem2, bottom.navItem3, bottom.navItem4, bottom.navItem5};
                navIcons = new ImageView[]{bottom.navIcon0, bottom.navIcon1, bottom.navIcon2, bottom.navIcon3, bottom.navIcon4, bottom.navIcon5};
                navLabels = new TextView[]{bottom.navLabel0, bottom.navLabel1, bottom.navLabel2, bottom.navLabel3, bottom.navLabel4, bottom.navLabel5};
                for (int i = 0; i < NAV_COUNT; i++) {
                    final int idx = i;
                    TsuyuMotion.ripplePress(navItems[i]);
                    navItems[i].setOnClickListener(v -> {
                        TsuyuMotion.springPop(navIcons[idx], 0.86f);
                        if (listener != null) listener.onSelect(idx);
                    });
                }
                bottom.getRoot().setTag(R.id.tsuyu_nav_controller, this);
            } else {
                navItems = null;
                navIcons = null;
                navLabels = null;
            }
            if (rail != null) {
                railItems = new View[]{rail.railItem0, rail.railItem1, rail.railItem2, rail.railItem3, rail.railItem4, rail.railItem5};
                railIcons = new ImageView[]{rail.railIcon0, rail.railIcon1, rail.railIcon2, rail.railIcon3, rail.railIcon4, rail.railIcon5};
                railLabels = new TextView[]{rail.railLabel0, rail.railLabel1, rail.railLabel2, rail.railLabel3, rail.railLabel4, rail.railLabel5};
                for (int i = 0; i < NAV_COUNT; i++) {
                    final int idx = i;
                    TsuyuMotion.ripplePress(railItems[i]);
                    railItems[i].setOnClickListener(v -> {
                        TsuyuMotion.springPop(railIcons[idx], 0.86f);
                        if (listener != null) listener.onSelect(idx);
                    });
                }
            } else {
                railItems = null;
                railIcons = null;
                railLabels = null;
            }
        }

        public void syncMode(Context c) {
            boolean useRail = rail != null && TsuyuMotion.useNavRail(c);
            railMode = useRail;
            if (bottom != null) {
                bottom.getRoot().setVisibility(useRail ? View.GONE : View.VISIBLE);
                bottom.getRoot().setBackgroundColor(TsuyuTheme.navColor());
                bottom.bottomNavDivider.setBackgroundColor(TsuyuTheme.lineColor());
            }
            if (rail != null) {
                rail.getRoot().setVisibility(useRail ? View.VISIBLE : View.GONE);
                rail.getRoot().setBackgroundColor(TsuyuTheme.navColor());
            }
        }

        public boolean isRailMode() {
            return railMode;
        }

        public void update(int activeIndex, boolean hasUnreadSubs) {
            boolean changed = active != activeIndex && active != -2;
            active = activeIndex;
            int accent = TsuyuTheme.accent();
            int accentLink = TsuyuTheme.accentLink(accent);
            if (bottom != null) {
                applyRow(navIcons, navLabels, bottom.navSubsDot, activeIndex, hasUnreadSubs, accent, accentLink, changed);
                bottom.getRoot().setBackgroundColor(TsuyuTheme.navColor());
            }
            if (rail != null) {
                applyRow(railIcons, railLabels, rail.railSubsDot, activeIndex, hasUnreadSubs, accent, accentLink, changed);
                rail.getRoot().setBackgroundColor(TsuyuTheme.navColor());
            }
        }

        private void applyRow(ImageView[] icons, TextView[] labels, View dot, int activeIndex, boolean hasUnreadSubs, int accent, int accentLink, boolean animate) {
            for (int i = 0; i < NAV_COUNT; i++) {
                boolean on = i == activeIndex;
                Object prevTag = icons[i].getTag(R.id.tsuyu_nav_active);
                boolean wasOn = Boolean.TRUE.equals(prevTag);
                icons[i].setTag(R.id.tsuyu_nav_active, on);
                icons[i].setImageResource(on ? ICON_FILLED[i] : ICON_OUTLINE[i]);
                icons[i].setImageTintList(ColorStateList.valueOf(on ? accent : TsuyuTheme.MUTED));
                labels[i].setTypeface(Ui.typeface(labels[i].getContext(), on));
                if (animate && on != wasOn) {
                    TsuyuMotion.animateTextColor(labels[i], on ? accentLink : TsuyuTheme.MUTED);
                    if (on) TsuyuMotion.springPop(icons[i], 0.80f);
                } else {
                    labels[i].setTextColor(on ? accentLink : TsuyuTheme.MUTED);
                }
            }
            if (dot != null) {
                boolean show = hasUnreadSubs && activeIndex != NAV_SUBS;
                dot.setVisibility(show ? View.VISIBLE : View.GONE);
            }
        }

        public void setHiddenByScroll(boolean hidden) {
            if (bottom == null || railMode) return;
            if (hiddenByScroll == hidden) return;
            hiddenByScroll = hidden;
            View root = bottom.getRoot();
            root.animate().cancel();
            float targetY = hidden ? Math.max(root.getHeight(), Ui.dp(root.getContext(), 76)) : 0f;
            if (!TsuyuMotion.animationsEnabled(root.getContext())) {
                root.setTranslationY(targetY);
                return;
            }
            root.animate().translationY(targetY).setDuration(145L).setInterpolator(TsuyuMotion.FAST_OUT_SLOW_IN).start();
        }
    }

    public static RecyclerView.OnScrollListener autoHideScrollListener(NavController nav) {
        return new RecyclerView.OnScrollListener() {
            private int accum;
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (nav == null) return;
                if (dy > 0) {
                    accum = Math.max(0, accum) + dy;
                    if (accum > Ui.dp(rv.getContext(), 32)) nav.setHiddenByScroll(true);
                } else if (dy < 0) {
                    accum = Math.min(0, accum) + dy;
                    if (accum < -Ui.dp(rv.getContext(), 20)) nav.setHiddenByScroll(false);
                }
                if (!rv.canScrollVertically(-1)) nav.setHiddenByScroll(false);
            }
        };
    }

    public static LinearLayout buildBottomNav(Activity a, int activeIndex, boolean hasUnreadSubs, NavListener listener) {
        IncludeBottomNavBinding b = IncludeBottomNavBinding.inflate(LayoutInflater.from(a));
        NavController ctrl = new NavController(b, null, listener);
        ctrl.syncMode(a);
        ctrl.update(activeIndex, hasUnreadSubs);
        TsuyuTheme.applyCustomFont(b.getRoot());
        return b.getRoot();
    }

    public static void updateBottomNav(LinearLayout wrap, int activeIndex, boolean hasUnreadSubs) {
        if (wrap == null) return;
        Object tag = wrap.getTag(R.id.tsuyu_nav_controller);
        if (tag instanceof NavController) {
            ((NavController) tag).update(activeIndex, hasUnreadSubs);
        }
    }

    public static void navigateFromSecondary(Activity a, int navIndex) {
        if (!Ui.isAlive(a)) return;
        if (navIndex == NAV_CALENDAR) {
            openMainTab(a, 4);
            return;
        }
        if (navIndex == NAV_CLIPS) {
            if (a instanceof A5) return;
            a.startActivity(new Intent(a, A5.class));
            if (a instanceof A6) a.finish();
            TsuyuMotion.applyEnterTransition(a);
            return;
        }
        if (navIndex == NAV_ARTS) {
            if (a instanceof A6) return;
            a.startActivity(new Intent(a, A6.class));
            if (a instanceof A5) a.finish();
            TsuyuMotion.applyEnterTransition(a);
            return;
        }
        int targetTab = navIndex == NAV_SUBS ? 5 : (navIndex == NAV_ME ? 6 : 0);
        openMainTab(a, targetTab);
    }

    public static void openMainTab(Activity a, int tab) {
        Intent i = new Intent(a, A1.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("openTab", tab);
        a.startActivity(i);
        if (!(a instanceof A1)) {
            a.finish();
            TsuyuMotion.applyExitTransition(a);
        }
    }

    public static void openMainProfile(Activity a) {
        Intent i = new Intent(a, A1.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("openSettings", true);
        a.startActivity(i);
        if (!(a instanceof A1)) {
            a.finish();
            TsuyuMotion.applyExitTransition(a);
        }
    }

    public static void openMainAppearance(Activity a) {
        Intent i = new Intent(a, A1.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("openAppearance", true);
        a.startActivity(i);
        if (!(a instanceof A1)) {
            a.finish();
            TsuyuMotion.applyExitTransition(a);
        }
    }

    public static void bindBellBadge(TextView badge, int count) {
        if (badge == null) return;
        int prev = badge.getTag() instanceof Integer ? (Integer) badge.getTag() : 0;
        badge.setTag(count);
        if (count > 0) {
            badge.setText(count > 99 ? "99+" : String.valueOf(count));
            boolean appeared = badge.getVisibility() != View.VISIBLE || count > prev;
            badge.setVisibility(View.VISIBLE);
            if (appeared && badge.isAttachedToWindow() && badge.getWidth() > 0 && badge.getHeight() > 0) {
                TsuyuMotion.animateBadgePop(badge);
            } else {
                badge.setScaleX(1f);
                badge.setScaleY(1f);
            }
        } else {
            badge.setVisibility(View.GONE);
        }
    }

    public static FrameLayout bellButton(Context c, int count, boolean circularBg, Runnable onClick) {
        FrameLayout wrap = new FrameLayout(c);
        int size = Ui.dp(c, circularBg ? 42 : 40);
        wrap.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        wrap.setBackgroundResource(circularBg ? R.drawable.bg_circle_card : R.drawable.bg_ripple_borderless);
        ImageView bell = new ImageView(c);
        bell.setImageResource(R.drawable.ic_v_bell);
        bell.setImageTintList(ColorStateList.valueOf(TsuyuTheme.TEXT));
        int ic = Ui.dp(c, circularBg ? 21 : 24);
        wrap.addView(bell, new FrameLayout.LayoutParams(ic, ic, Gravity.CENTER));
        TextView badge = Ui.text(c, "", 9, Color.WHITE, true);
        badge.setBackgroundResource(R.drawable.bg_badge_red);
        badge.setGravity(Gravity.CENTER);
        badge.setMinWidth(Ui.dp(c, 17));
        badge.setPadding(Ui.dp(c, 4), 0, Ui.dp(c, 4), 0);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(c, 17), Gravity.TOP | Gravity.END);
        bp.topMargin = Ui.dp(c, circularBg ? 0 : 2);
        bp.rightMargin = Ui.dp(c, 0);
        wrap.addView(badge, bp);
        bindBellBadge(badge, count);
        TsuyuMotion.ripplePress(wrap);
        wrap.setOnClickListener(v -> { if (onClick != null) onClick.run(); });
        return wrap;
    }

    public static void bindSectionHeader(ViewSectionHeaderBinding b, String title, String action, Runnable onAction) {
        if (b == null) return;
        b.sectionTitle.setText(title == null ? "" : title);
        b.sectionTitle.setTypeface(Ui.typeface(b.getRoot().getContext(), true));
        if (action != null && !action.isEmpty()) {
            boolean hasArrow = action.endsWith(">") || action.endsWith("›");
            String clean = hasArrow ? action.substring(0, action.length() - 1).trim() : action;
            b.sectionActionWrap.setVisibility(View.VISIBLE);
            b.sectionAction.setText(clean);
            int link = TsuyuTheme.accentLink(TsuyuTheme.accent());
            b.sectionAction.setTextColor(link);
            b.sectionChevron.setVisibility(hasArrow ? View.VISIBLE : View.GONE);
            b.sectionChevron.setImageTintList(ColorStateList.valueOf(link));
            TsuyuMotion.ripplePress(b.sectionActionWrap);
            b.sectionActionWrap.setOnClickListener(v -> { if (onAction != null) onAction.run(); });
        } else {
            b.sectionActionWrap.setVisibility(View.GONE);
            b.sectionActionWrap.setOnClickListener(null);
        }
    }

    public static LinearLayout sectionHeader(Context c, String title, String action, Runnable onAction) {
        ViewSectionHeaderBinding b = ViewSectionHeaderBinding.inflate(LayoutInflater.from(c));
        bindSectionHeader(b, title, action, onAction);
        return b.getRoot();
    }

    public static BottomSheetDialog showBottomSheet(Activity a, String title, View body) {
        return showBottomSheet(a, title, null, body, null, null);
    }

    public static BottomSheetDialog showBottomSheet(Activity a, String title, String subtitle, View body, String actionText, Runnable onAction) {
        if (!Ui.isAlive(a)) return null;
        BottomSheetDialog d = new BottomSheetDialog(a, R.style.TsuyuBottomSheetDialog);
        d.setCancelable(true);
        d.setCanceledOnTouchOutside(true);
        d.setDismissWithAnimation(true);
        SheetTsuyuBinding b = SheetTsuyuBinding.inflate(LayoutInflater.from(a));
        boolean hasTitle = title != null && !title.isEmpty();
        boolean hasSub = subtitle != null && !subtitle.isEmpty();
        boolean hasAction = actionText != null && !actionText.isEmpty();
        if (hasTitle || hasSub || hasAction) {
            b.sheetHeader.setVisibility(View.VISIBLE);
            if (hasTitle) {
                b.sheetTitle.setText(title);
                b.sheetTitle.setTypeface(Ui.typeface(a, true));
            } else {
                b.sheetTitle.setVisibility(View.GONE);
            }
            if (hasSub) {
                b.sheetSubtitle.setText(subtitle);
                b.sheetSubtitle.setVisibility(View.VISIBLE);
            }
            if (hasAction) {
                b.sheetAction.setText(actionText);
                b.sheetAction.setTextColor(TsuyuTheme.accentLink(TsuyuTheme.accent()));
                b.sheetAction.setVisibility(View.VISIBLE);
                TsuyuMotion.ripplePress(b.sheetAction);
                b.sheetAction.setOnClickListener(v -> {
                    TsuyuMotion.hapticTick(v);
                    if (onAction != null) {
                        try { onAction.run(); } catch (Throwable ignored) {}
                    }
                });
            }
        }
        b.sheetProgress.setIndicatorColor(TsuyuTheme.accent());
        if (body != null) {
            ViewParent p = body.getParent();
            if (p instanceof ViewGroup) ((ViewGroup) p).removeView(body);
            b.sheetBody.addView(body, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        final int baseBottom = b.sheetRoot.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(b.sheetRoot, (v, insets) -> {
            int bot = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime()).bottom;
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), baseBottom + bot);
            return insets;
        });
        TsuyuTheme.applyCustomFont(b.getRoot());
        d.setContentView(b.getRoot());
        d.setOnShowListener(ev -> {
            if (!Ui.isAlive(a)) return;
            View sheet = d.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                try {
                    float topR = Ui.dp(a, TsuyuTheme.radius(a, 24f));
                    ShapeAppearanceModel model = ShapeAppearanceModel.builder()
                            .setTopLeftCorner(CornerFamily.ROUNDED, topR)
                            .setTopRightCorner(CornerFamily.ROUNDED, topR)
                            .build();
                    MaterialShapeDrawable bg = new MaterialShapeDrawable(model);
                    bg.setFillColor(ColorStateList.valueOf(TsuyuTheme.surfaceColor()));
                    bg.setStroke(Math.max(1, Ui.dp(a, 0.8f)), TsuyuTheme.lineColor());
                    sheet.setBackground(bg);
                } catch (Throwable ignored) {}
                sheet.post(() -> {
                    if (!Ui.isAlive(a) || !d.isShowing()) return;
                    try {
                        BottomSheetBehavior<?> behavior = BottomSheetBehavior.from(sheet);
                        int screenW = a.getResources().getDisplayMetrics().widthPixels;
                        int screenH = a.getResources().getDisplayMetrics().heightPixels;
                        int maxW = Ui.dp(a, 540);
                        if (screenW > maxW) behavior.setMaxWidth(maxW);
                        behavior.setMaxHeight((int) (screenH * 0.88f));
                        behavior.setDraggable(true);
                        behavior.setHideable(true);
                        behavior.setSkipCollapsed(true);
                        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                    } catch (Throwable ignored) {}
                });
            }
            ViewCompat.requestApplyInsets(b.sheetRoot);
        });
        try {
            d.show();
        } catch (Throwable ignored) {
            return null;
        }
        return d;
    }

    private static View sheetRow(Activity a, int iconRes, String title, String sub, boolean accent, Runnable onClick) {
        ItemSheetRowBinding b = ItemSheetRowBinding.inflate(LayoutInflater.from(a));
        b.srIcon.setImageResource(iconRes);
        int ac = TsuyuTheme.accent();
        if (accent) {
            b.srCircle.setBackgroundTintList(ColorStateList.valueOf(TsuyuTheme.accentSoft(ac)));
            b.srIcon.setImageTintList(ColorStateList.valueOf(TsuyuTheme.accentLink(ac)));
        } else {
            b.srCircle.setBackgroundTintList(ColorStateList.valueOf(TsuyuTheme.cardColor()));
            b.srIcon.setImageTintList(ColorStateList.valueOf(TsuyuTheme.TEXT));
        }
        b.srTitle.setText(title);
        if (sub != null && !sub.isEmpty()) {
            b.srSub.setVisibility(View.VISIBLE);
            b.srSub.setText(sub);
        }
        TsuyuMotion.ripplePress(b.getRoot());
        b.getRoot().setOnClickListener(v -> { if (onClick != null) onClick.run(); });
        return b.getRoot();
    }

    public static void showAnimeMenu(Activity a, Anime anime, Runnable onChanged) {
        if (a == null || anime == null) return;
        LinearLayout col = Ui.column(a);
        final Dialog[] ref = new Dialog[1];
        Runnable close = () -> Ui.safeDismiss(ref[0]);
        JSONObject prog = App.app().store.progress(anime);
        double ep = prog != null && prog.length() > 0 ? prog.optDouble("episode", 1) : 1;
        long seekMs = prog != null ? prog.optLong("time", 0) * 1000L : -1;
        String playLabel = prog != null && prog.length() > 0 ? "Продолжить · Серия " + Ui.number(ep) : "Начать просмотр";
        col.addView(sheetRow(a, R.drawable.ic_v_play_filled, playLabel, TsuyuTheme.statsLine(anime), true, () -> {
            close.run();
            Ui.openPlayer(a, anime, "auto", ep, seekMs);
        }));
        col.addView(sheetRow(a, R.drawable.ic_v_grid, "Страница аниме", "Серии, описание, кадры и похожие тайтлы", false, () -> {
            close.run();
            Ui.openDetails(a, anime);
        }));
        boolean inQueue = TsuyuTheme.isInWatchLater(anime);
        col.addView(sheetRow(a, R.drawable.ic_v_clock, inQueue ? "Убрать из «Смотреть позже»" : "Смотреть позже", inQueue ? "Удалить из очереди просмотра" : "Сохранить в список в разделе «Моё»", false, () -> {
            close.run();
            TsuyuTheme.toggleWatchLater(a, anime);
            if (onChanged != null) onChanged.run();
        }));
        String b = App.app().store.bucket(anime);
        String bLabel = TsuyuTheme.bucketTitle(b);
        col.addView(sheetRow(a, R.drawable.ic_v_bookmark, bLabel.isEmpty() ? "Добавить в коллекцию" : "В коллекции: " + bLabel, "Изменить статус или разложить по папкам", false, () -> {
            close.run();
            Ui.bucketDialog(a, anime, onChanged);
        }));
        col.addView(sheetRow(a, R.drawable.ic_v_share, "Поделиться", YoruBrain.title(anime), false, () -> {
            close.run();
            shareAnime(a, anime);
        }));
        ref[0] = showBottomSheet(a, YoruBrain.title(anime), col);
    }

    public static void shareAnime(Context c, Anime anime) {
        if (c == null || anime == null) return;
        try {
            String text = YoruBrain.title(anime);
            String meta = TsuyuTheme.statsLine(anime);
            if (!meta.isEmpty()) text += "\n" + meta;
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, text + "\nСмотрю в Tsuyu");
            c.startActivity(Intent.createChooser(i, "Поделиться"));
        } catch (Exception ignored) {}
    }

    public static void showNotificationsSheet(Activity a) {
        LinearLayout col = Ui.column(a);
        final BottomSheetDialog[] ref = new BottomSheetDialog[1];
        List<TsuyuTheme.AlertItem> alerts = TsuyuTheme.episodeAlerts(a);
        int unreadCount = 0;
        for (TsuyuTheme.AlertItem it : alerts) if (it.unread) unreadCount++;
        final boolean[] hadUnread = {unreadCount > 0};
        final boolean[] markedAll = {false};

        List<ApiRepository.AiringItem> today = new ArrayList<>();
        try {
            if (App.app().cache != null) {
                JSONArray arr = App.app().cache.schedule(24L * 60 * 60 * 1000L);
                if (arr != null) {
                    long now = System.currentTimeMillis();
                    for (ApiRepository.AiringItem item : ApiRepository.airingFromJson(arr)) {
                        if (item != null && item.anime != null && Math.abs(item.time - now) <= 24L * 60 * 60 * 1000L) {
                            today.add(item);
                            if (today.size() >= 10) break;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        LinearLayout list = Ui.column(a);

        if (!alerts.isEmpty()) {
            list.addView(Ui.text(a, unreadCount > 0 ? "НОВЫЕ СЕРИИ · " + unreadCount : "НОВЫЕ СЕРИИ", 11, TsuyuTheme.MUTED, true));
            Ui.space(list, 8);
            for (TsuyuTheme.AlertItem item : alerts) {
                String sub = "Серия " + item.episode;
                String timeText = item.timeMs > 0 ? relativeTime(item.timeMs) : null;
                Runnable open = () -> {
                    TsuyuTheme.markAlertRead(a, item.key, item.episode);
                    if (ref[0] != null) ref[0].dismiss();
                    if (item.anime != null) Ui.openDetails(a, item.anime);
                };
                Runnable watch = item.anime == null ? null : () -> {
                    TsuyuTheme.markAlertRead(a, item.key, item.episode);
                    if (ref[0] != null) ref[0].dismiss();
                    Ui.openPlayer(a, item.anime, "auto", item.episode);
                };
                list.addView(notificationCard(a, list, item.anime, item.title, sub, timeText, item.unread, open, watch));
            }
        }

        if (!today.isEmpty()) {
            if (!alerts.isEmpty()) Ui.space(list, 8);
            list.addView(Ui.text(a, "СЕГОДНЯ В РАСПИСАНИИ", 11, TsuyuTheme.MUTED, true));
            Ui.space(list, 8);
            for (ApiRepository.AiringItem item : today) {
                String sub = item.episode > 0 ? "Серия " + item.episode : "Онгоинг";
                String timeText = item.time > 0 ? formatClock(item.time) : null;
                list.addView(notificationCard(a, list, item.anime, YoruBrain.title(item.anime), sub, timeText, false, () -> {
                    if (ref[0] != null) ref[0].dismiss();
                    Ui.openDetails(a, item.anime);
                }, null));
            }
        }

        if (alerts.isEmpty() && today.isEmpty()) {
            LinearLayout empty = Ui.column(a);
            empty.setGravity(Gravity.CENTER_HORIZONTAL);
            empty.setPadding(Ui.dp(a, 16), Ui.dp(a, 28), Ui.dp(a, 16), Ui.dp(a, 24));
            FrameLayout circle = new FrameLayout(a);
            circle.setBackgroundResource(R.drawable.bg_circle_accent_soft);
            circle.setBackgroundTintList(ColorStateList.valueOf(TsuyuTheme.accentSoft(TsuyuTheme.accent())));
            ImageView iv = new ImageView(a);
            iv.setImageResource(R.drawable.ic_v_bell);
            iv.setImageTintList(ColorStateList.valueOf(TsuyuTheme.accentLink(TsuyuTheme.accent())));
            circle.addView(iv, new FrameLayout.LayoutParams(Ui.dp(a, 24), Ui.dp(a, 24), Gravity.CENTER));
            empty.addView(circle, Ui.lp(a, 54, 54));
            Ui.space(empty, 12);
            TextView et = Ui.text(a, "Всё прочитано", 16, TsuyuTheme.TEXT, true);
            et.setGravity(Gravity.CENTER);
            empty.addView(et);
            Ui.space(empty, 4);
            TextView es = Ui.text(a, "Здесь появятся уведомления, когда выйдут новые серии из вашей коллекции", 13, TsuyuTheme.MUTED, false);
            es.setGravity(Gravity.CENTER);
            empty.addView(es);
            list.addView(empty);
        }

        col.addView(Ui.wrapChoiceList(a, list, 420));
        Ui.space(col, 12);
        LinearLayout actions = Ui.row(a);
        TextView cal = Ui.button(a, "Календарь", false, () -> {
            Ui.safeDismiss(ref[0]);
            if (a instanceof A1) ((A1) a).openTab(4);
            else openMainTab(a, 4);
        });
        TextView check = Ui.button(a, "Проверить", true, () -> {
            R1.checkNow(a);
            Ui.toast(a, "Проверка новых серий запущена");
            Ui.safeDismiss(ref[0]);
        });
        actions.addView(cal, new LinearLayout.LayoutParams(0, Ui.dp(a, 44), 1));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, Ui.dp(a, 44), 1.15f);
        cp.leftMargin = Ui.dp(a, 8);
        actions.addView(check, cp);
        col.addView(actions, Ui.lp(a, -1, -2));

        String subtitle = unreadCount > 0 ? "Непрочитанных: " + unreadCount : (alerts.isEmpty() ? null : "Новых непрочитанных нет");
        String actionText = unreadCount > 0 ? "Прочитать все" : null;
        ref[0] = showBottomSheet(a, "Уведомления", subtitle, col, actionText, () -> {
            markedAll[0] = true;
            TsuyuTheme.markAllAlertsRead(a);
            Ui.toast(a, "Все уведомления прочитаны");
            Ui.safeDismiss(ref[0]);
        });
        if (ref[0] != null) {
            ref[0].setOnDismissListener(d -> {
                if (hadUnread[0] && !markedAll[0]) {
                    TsuyuTheme.markAllAlertsRead(a);
                }
            });
        }
    }

    private static String relativeTime(long timeMs) {
        long diff = Math.max(0L, System.currentTimeMillis() - timeMs);
        long min = diff / 60000L;
        if (min < 2) return "только что";
        if (min < 60) return min + " мин назад";
        long hrs = min / 60L;
        if (hrs < 24) return hrs + " ч назад";
        long days = hrs / 24L;
        return days + " дн назад";
    }

    private static String formatClock(long timeMs) {
        try {
            return new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(new java.util.Date(timeMs));
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static View notificationCard(Context c, ViewGroup parent, Anime a, String title, String subtitle, String timeText, boolean unread, Runnable onClick, Runnable onWatch) {
        ItemNotificationRowBinding b = ItemNotificationRowBinding.inflate(LayoutInflater.from(c), parent, false);
        int acc = TsuyuTheme.accent();
        int link = TsuyuTheme.accentLink(acc);
        b.nrCard.setCardBackgroundColor(unread ? TsuyuTheme.accentSoft(acc) : TsuyuTheme.cardColor());
        b.nrCard.setStrokeColor(unread ? TsuyuTheme.accentBorder(acc) : TsuyuTheme.lineColor());
        if (a != null) {
            App.app().images.load(b.nrPoster, a);
        } else {
            b.nrPoster.setImageResource(R.drawable.ic_tsuyu);
        }
        b.nrUnreadDot.setVisibility(unread ? View.VISIBLE : View.GONE);
        b.nrUnreadDot.setBackgroundTintList(ColorStateList.valueOf(acc));
        b.nrBadge.setVisibility(unread ? View.VISIBLE : View.GONE);
        b.nrBadge.setBackground(TsuyuTheme.box(c, TsuyuTheme.accentSoft(acc), TsuyuTheme.accentBorder(acc), 6f, 0.8f));
        b.nrBadge.setPadding(Ui.dp(c, 6), Ui.dp(c, 1.5f), Ui.dp(c, 6), Ui.dp(c, 1.5f));
        b.nrBadge.setTextColor(link);
        b.nrTitle.setText(title == null ? "" : title);
        if (subtitle != null && !subtitle.isEmpty()) {
            b.nrSub.setVisibility(View.VISIBLE);
            b.nrSub.setText(subtitle);
            b.nrSub.setTextColor(unread ? link : TsuyuTheme.MUTED);
        }
        if (timeText != null && !timeText.isEmpty()) {
            b.nrTime.setVisibility(View.VISIBLE);
            b.nrTime.setText(timeText);
        }
        if (onWatch != null) {
            b.nrPlay.setVisibility(View.VISIBLE);
            b.nrPlay.setBackgroundTintList(ColorStateList.valueOf(unread ? acc : TsuyuTheme.accentSoft(acc)));
            b.nrPlay.setImageTintList(ColorStateList.valueOf(unread ? TsuyuTheme.onAccent(acc) : link));
            b.nrPlay.setOnClickListener(v -> {
                TsuyuMotion.haptic(v);
                onWatch.run();
            });
        }
        TsuyuMotion.ripplePress(b.nrCard);
        b.nrCard.setOnClickListener(v -> {
            TsuyuMotion.haptic(v);
            if (onClick != null) onClick.run();
        });
        return b.getRoot();
    }

    public static void showChannelWallSheet(Activity a, String channel, List<Anime> titles, Runnable onSubChanged) {
        if (a == null || channel == null || channel.isEmpty()) return;
        List<Anime> list = titles == null ? new ArrayList<>() : TsuyuTheme.uniqueByKey(titles);
        SheetChannelWallBinding b = SheetChannelWallBinding.inflate(LayoutInflater.from(a));
        b.wallName.setText(channel);
        b.wallVerified.setImageTintList(ColorStateList.valueOf(TsuyuTheme.accent()));
        b.wallMeta.setText(list.size() + " тайтлов · Медиастена");
        if (!list.isEmpty()) {
            App.app().images.load(b.wallAvatar, list.get(0));
        }
        TsuyuMotion.animateSubscribe(b.wallSubscribe, TsuyuTheme.isSubscribed(a, channel), false);
        b.wallSubscribe.setOnClickListener(v -> {
            boolean now = TsuyuTheme.toggleSubscription(a, channel);
            TsuyuMotion.animateSubscribe(b.wallSubscribe, now, true);
            Ui.toast(a, now ? "Подписка на «" + channel + "»" : "Отписка от «" + channel + "»");
            if (onSubChanged != null) onSubChanged.run();
        });
        final Dialog[] ref = new Dialog[1];
        b.wallGrid.setLayoutManager(new GridLayoutManager(a, TsuyuMotion.wallSpan(a)));
        b.wallGrid.setAdapter(new RecyclerView.Adapter<WallHolder>() {
            @NonNull
            @Override
            public WallHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                return new WallHolder(ItemWallTileBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
            }
            @Override
            public void onBindViewHolder(@NonNull WallHolder holder, int position) {
                Anime item = list.get(position);
                holder.b.wtTitle.setText(YoruBrain.title(item));
                App.app().images.load(holder.b.wtThumb, item);
                TsuyuMotion.ripplePress(holder.b.wtRoot);
                holder.b.wtRoot.setOnClickListener(v -> {
                    if (ref[0] != null) ref[0].dismiss();
                    Ui.openDetails(a, item, holder.b.wtThumb);
                });
            }
            @Override
            public int getItemCount() {
                return list.size();
            }
        });
        b.wallGrid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            private boolean subHidden;
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                boolean hide = dy > 6 && rv.canScrollVertically(-1);
                boolean show = dy < -4 || !rv.canScrollVertically(-1);
                if (hide && !subHidden) {
                    subHidden = true;
                    b.wallSubscribe.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f).setDuration(160L).start();
                    b.wallSubscribe.setEnabled(false);
                } else if (show && subHidden) {
                    subHidden = false;
                    b.wallSubscribe.setEnabled(true);
                    b.wallSubscribe.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180L).start();
                }
            }
        });
        ref[0] = showBottomSheet(a, null, b.getRoot());
    }

    private static final class WallHolder extends RecyclerView.ViewHolder {
        final ItemWallTileBinding b;
        WallHolder(ItemWallTileBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }

    public static LinearLayout buildUnderlineTabs(Context c, String[] titles, int activeIndex, NavListener onPick) {
        LinearLayout bar = Ui.row(c);
        bar.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), 0);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < titles.length; i++) {
            final int idx = i;
            LinearLayout tab = Ui.column(c);
            tab.setGravity(Gravity.CENTER_HORIZONTAL);
            tab.setPadding(Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10), 0);
            TextView tv = Ui.text(c, titles[i], 14, i == activeIndex ? TsuyuTheme.accentLink(TsuyuTheme.accent()) : TsuyuTheme.MUTED, i == activeIndex);
            tv.setSingleLine(true);
            tab.addView(tv);
            View ind = new View(c);
            ind.setBackground(TsuyuTheme.pill(c, TsuyuTheme.accent()));
            LinearLayout.LayoutParams ip = Ui.lp(c, 28, 3);
            ip.topMargin = Ui.dp(c, 8);
            ind.setScaleX(i == activeIndex ? 1f : 0f);
            ind.setAlpha(i == activeIndex ? 1f : 0f);
            tab.addView(ind, ip);
            TsuyuMotion.ripplePress(tab);
            tab.setOnClickListener(v -> { if (onPick != null) onPick.onSelect(idx); });
            bar.addView(tab);
        }
        return bar;
    }

    public static void updateUnderlineTabs(LinearLayout bar, int activeIndex) {
        if (bar == null) return;
        int accent = TsuyuTheme.accent();
        int link = TsuyuTheme.accentLink(accent);
        for (int i = 0; i < bar.getChildCount(); i++) {
            View child = bar.getChildAt(i);
            if (!(child instanceof LinearLayout)) continue;
            LinearLayout tab = (LinearLayout) child;
            if (tab.getChildCount() < 2) continue;
            boolean on = i == activeIndex;
            if (tab.getChildAt(0) instanceof TextView) {
                TextView tv = (TextView) tab.getChildAt(0);
                tv.setTypeface(Ui.typeface(tv.getContext(), on));
                TsuyuMotion.animateTextColor(tv, on ? link : TsuyuTheme.MUTED);
            }
            View ind = tab.getChildAt(1);
            ind.setBackground(TsuyuTheme.pill(ind.getContext(), accent));
            if (TsuyuMotion.animationsEnabled(ind.getContext())) {
                ind.animate().scaleX(on ? 1f : 0f).alpha(on ? 1f : 0f).setDuration(200L).setInterpolator(TsuyuMotion.FAST_OUT_SLOW_IN).start();
            } else {
                ind.setScaleX(on ? 1f : 0f);
                ind.setAlpha(on ? 1f : 0f);
            }
        }
    }

    public static void bindFeedCard(ItemFeedCardBinding b, Activity a, Anime anime, Runnable onChanged, int position) {
        Context c = b.getRoot().getContext();
        b.feedCard.setCardBackgroundColor(TsuyuTheme.surfaceColor());
        b.feedCard.setStrokeColor(TsuyuTheme.lineColor());
        TsuyuMotion.applyCardRadius(b.feedCard, c, 14f);
        TsuyuMotion.applyAvatarShape(b.feedAvatar, c);
        TsuyuTheme.loadWideThumb(b.feedThumb, anime);
        App.app().images.load(b.feedAvatar, anime);
        String dur = TsuyuTheme.durationBadge(anime);
        b.feedDuration.setText(dur);
        b.feedDuration.setVisibility(dur.isEmpty() ? View.GONE : View.VISIBLE);
        b.feedTitle.setText(YoruBrain.title(anime));
        b.feedChannel.setText(TsuyuTheme.channelLine(anime));
        String stats = TsuyuTheme.statsLine(anime);
        b.feedStats.setText(stats);
        b.feedStats.setVisibility(stats.isEmpty() ? View.GONE : View.VISIBLE);
        float frac = TsuyuTheme.progressFraction(anime);
        TsuyuMotion.animateProgress(b.feedProgressFill, b.feedProgressTrack, frac, false);
        TsuyuMotion.ripplePress(b.feedCard);
        b.feedCard.setOnClickListener(v -> Ui.openDetails(a != null ? a : c, anime, b.feedThumb));
        b.feedCard.setOnLongClickListener(v -> {
            if (a != null) {
                TsuyuMotion.haptic(v);
                showAnimeMenu(a, anime, onChanged);
                return true;
            }
            return false;
        });
        b.feedMore.setOnClickListener(v -> {
            TsuyuMotion.haptic(v);
            if (a != null) showAnimeMenu(a, anime, onChanged);
        });
        if (position >= 0) TsuyuMotion.staggerItem(b.feedCard, position);
    }

    public static void bindCompactVideo(ItemCompactVideoBinding b, Activity a, Anime anime, Runnable onChanged) {
        Context c = b.getRoot().getContext();
        TsuyuMotion.applyImageRadius(b.cvThumb, c, 10f);
        TsuyuTheme.loadWideThumb(b.cvThumb, anime);
        String dur = TsuyuTheme.durationBadge(anime);
        b.cvDuration.setText(dur);
        b.cvDuration.setVisibility(dur.isEmpty() ? View.GONE : View.VISIBLE);
        b.cvTitle.setText(YoruBrain.title(anime));
        b.cvChannel.setText(TsuyuTheme.channelName(anime));
        b.cvVerified.setImageTintList(ColorStateList.valueOf(TsuyuTheme.accent()));
        String stats = TsuyuTheme.statsLine(anime);
        b.cvStats.setText(stats);
        b.cvStats.setVisibility(stats.isEmpty() ? View.GONE : View.VISIBLE);
        TsuyuMotion.ripplePress(b.cvRoot);
        b.cvRoot.setOnClickListener(v -> Ui.openDetails(a != null ? a : c, anime, b.cvThumb));
        b.cvMore.setOnClickListener(v -> {
            TsuyuMotion.haptic(v);
            if (a != null) showAnimeMenu(a, anime, onChanged);
        });
    }

    public static void bindGridVideo(ItemGridVideoBinding b, Activity a, Anime anime, String query) {
        Context c = b.getRoot().getContext();
        TsuyuMotion.applyImageRadius(b.gridThumb, c, 10f);
        TsuyuTheme.loadWideThumb(b.gridThumb, anime);
        String dur = TsuyuTheme.durationBadge(anime);
        b.gridDuration.setText(dur);
        b.gridDuration.setVisibility(dur.isEmpty() ? View.GONE : View.VISIBLE);
        b.gridTitle.setText(TsuyuTheme.highlightQuery(YoruBrain.title(anime), query, TsuyuTheme.accent()));
        b.gridChannel.setText(TsuyuTheme.channelName(anime));
        b.gridVerified.setImageTintList(ColorStateList.valueOf(TsuyuTheme.accent()));
        String stats = TsuyuTheme.statsLine(anime);
        b.gridStats.setText(stats);
        b.gridStats.setVisibility(stats.isEmpty() ? View.GONE : View.VISIBLE);
        TsuyuMotion.ripplePress(b.gridCard);
        b.gridCard.setOnClickListener(v -> Ui.openDetails(a != null ? a : c, anime, b.gridThumb));
        b.gridCard.setOnLongClickListener(v -> {
            if (a != null) {
                TsuyuMotion.haptic(v);
                showAnimeMenu(a, anime, null);
                return true;
            }
            return false;
        });
    }

    public static void bindPosterCard(ItemPosterCardBinding b, Activity a, Anime anime) {
        Context c = b.getRoot().getContext();
        TsuyuMotion.applyImageRadius(b.posterImage, c, 12f);
        App.app().images.load(b.posterImage, anime);
        if (anime.score > 0) {
            b.posterScoreWrap.setVisibility(View.VISIBLE);
            b.posterScore.setText(String.format(java.util.Locale.US, "%.1f", anime.score));
        } else {
            b.posterScoreWrap.setVisibility(View.GONE);
        }
        b.posterTitle.setText(YoruBrain.title(anime));
        TsuyuMotion.ripplePress(b.posterCardRoot);
        b.posterCardRoot.setOnClickListener(v -> Ui.openDetails(a != null ? a : c, anime, b.posterImage));
    }

    public static View buildFeedCard(Activity a, Anime anime, Runnable onChanged) {
        ItemFeedCardBinding b = ItemFeedCardBinding.inflate(LayoutInflater.from(a));
        bindFeedCard(b, a, anime, onChanged, -1);
        return b.getRoot();
    }

    public static View buildCompactVideoRow(Activity a, Anime anime, Runnable onChanged) {
        ItemCompactVideoBinding b = ItemCompactVideoBinding.inflate(LayoutInflater.from(a));
        bindCompactVideo(b, a, anime, onChanged);
        return b.getRoot();
    }

    public static View buildGridVideoCard(Activity a, Anime anime, int cardWidthPx) {
        ItemGridVideoBinding b = ItemGridVideoBinding.inflate(LayoutInflater.from(a));
        bindGridVideo(b, a, anime, "");
        if (cardWidthPx > 0) {
            b.getRoot().setLayoutParams(new LinearLayout.LayoutParams(cardWidthPx, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return b.getRoot();
    }

    public static View buildPosterCard(Activity a, Anime anime, int widthDp, int heightDp) {
        ItemPosterCardBinding b = ItemPosterCardBinding.inflate(LayoutInflater.from(a));
        bindPosterCard(b, a, anime);
        if (widthDp > 0) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, widthDp), ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(a, 10);
            b.getRoot().setLayoutParams(lp);
        }
        return b.getRoot();
    }
}
