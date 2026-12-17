package com.tsuyu.line;

import android.animation.ArgbEvaluator;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.transition.AutoTransition;
import androidx.transition.TransitionManager;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.shape.CornerFamily;
import com.google.android.material.shape.RelativeCornerSize;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.google.android.material.tabs.TabLayout;

public final class TsuyuMotion {
    public static final Interpolator FAST_OUT_SLOW_IN = new PathInterpolator(0.4f, 0f, 0.2f, 1f);
    public static final DecelerateInterpolator DECEL = new DecelerateInterpolator(1.8f);
    public static final OvershootInterpolator OVERSHOOT = new OvershootInterpolator(1.4f);

    private TsuyuMotion() {}

    public static boolean animationsEnabled(Context c) {
        try {
            if (!ValueAnimator.areAnimatorsEnabled()) return false;
            App app = App.app();
            if (app != null && app.store != null && app.store.ready() && app.store.liteMode()) {
                return false;
            }
        } catch (Throwable ignored) {}
        return true;
    }

    public static void haptic(View v) {
        if (v == null) return;
        try {
            ViewCompat.performHapticFeedback(v, HapticFeedbackConstants.CONTEXT_CLICK);
        } catch (Throwable ignored) {}
    }

    public static void hapticTick(View v) {
        if (v == null) return;
        try {
            ViewCompat.performHapticFeedback(v, HapticFeedbackConstants.CLOCK_TICK);
        } catch (Throwable ignored) {}
    }

    public static void hapticConfirm(View v) {
        if (v == null) return;
        try {
            int code = Build.VERSION.SDK_INT >= 30
                    ? HapticFeedbackConstants.CONFIRM
                    : HapticFeedbackConstants.CONTEXT_CLICK;
            ViewCompat.performHapticFeedback(v, code);
        } catch (Throwable ignored) {}
    }

    public static void springPop(View v, float startScale) {
        if (v == null) return;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            v.post(() -> springPop(v, startScale));
            return;
        }
        cancelSprings(v);
        if (!animationsEnabled(v.getContext()) || !v.isAttachedToWindow()) {
            v.setScaleX(1f);
            v.setScaleY(1f);
            return;
        }
        try {
            v.animate().cancel();
            v.setScaleX(startScale);
            v.setScaleY(startScale);
            SpringAnimation sx = new SpringAnimation(v, DynamicAnimation.SCALE_X, 1f);
            SpringAnimation sy = new SpringAnimation(v, DynamicAnimation.SCALE_Y, 1f);
            SpringForce fx = new SpringForce(1f).setStiffness(540f).setDampingRatio(0.78f);
            SpringForce fy = new SpringForce(1f).setStiffness(540f).setDampingRatio(0.78f);
            sx.setSpring(fx);
            sy.setSpring(fy);
            v.setTag(R.id.tsuyu_spring_x, sx);
            v.setTag(R.id.tsuyu_spring_y, sy);
            sx.start();
            sy.start();
        } catch (Throwable ignored) {
            v.setScaleX(1f);
            v.setScaleY(1f);
        }
    }

    private static void cancelSprings(View v) {
        try {
            Object ox = v.getTag(R.id.tsuyu_spring_x);
            if (ox instanceof SpringAnimation) ((SpringAnimation) ox).cancel();
            Object oy = v.getTag(R.id.tsuyu_spring_y);
            if (oy instanceof SpringAnimation) ((SpringAnimation) oy).cancel();
        } catch (Throwable ignored) {}
    }

    public static void ripplePress(View v) {
        if (v == null) return;
        v.setClickable(true);
        if (Boolean.TRUE.equals(v.getTag(R.id.tsuyu_ripple_applied))) return;
        v.setTag(R.id.tsuyu_ripple_applied, Boolean.TRUE);
        if (!(v instanceof MaterialCardView) && !(v instanceof MaterialButton)) {
            Drawable fg = v.getForeground();
            Drawable bg = v.getBackground();
            if (!(fg instanceof RippleDrawable) && !(bg instanceof RippleDrawable)) {
                try {
                    ColorStateList maskColor = ColorStateList.valueOf(0x28ffffff);
                    if (bg != null) {
                        v.setBackground(new RippleDrawable(maskColor, bg, null));
                    } else {
                        GradientDrawable mask = new GradientDrawable();
                        mask.setColor(Color.WHITE);
                        mask.setCornerRadius(Ui.dp(v.getContext(), 12));
                        v.setForeground(new RippleDrawable(maskColor, null, mask));
                    }
                } catch (Throwable ignored) {}
            }
        }
        v.setOnTouchListener((view, e) -> {
            if (!view.isEnabled()) return false;
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                cancelSprings(view);
                if (animationsEnabled(view.getContext())) {
                    view.animate().cancel();
                    view.animate().scaleX(0.968f).scaleY(0.968f).setDuration(60L).setInterpolator(DECEL).start();
                }
            } else if (act == MotionEvent.ACTION_UP) {
                haptic(view);
                if (animationsEnabled(view.getContext())) {
                    springPop(view, view.getScaleX());
                }
            } else if (act == MotionEvent.ACTION_CANCEL) {
                if (animationsEnabled(view.getContext())) {
                    view.animate().cancel();
                    view.animate().scaleX(1f).scaleY(1f).setDuration(110L).setInterpolator(DECEL).start();
                } else {
                    view.setScaleX(1f);
                    view.setScaleY(1f);
                }
            }
            return false;
        });
    }

    public static void fadeIn(View v, long durationMs) {
        if (v == null) return;
        v.animate().cancel();
        if (v.getVisibility() != View.VISIBLE) {
            v.setAlpha(0f);
            v.setVisibility(View.VISIBLE);
        }
        if (!animationsEnabled(v.getContext()) || durationMs <= 0L) {
            v.setAlpha(1f);
            return;
        }
        v.animate().alpha(1f).setDuration(durationMs).setInterpolator(DECEL).start();
    }

    public static void fadeOut(View v, long durationMs, Runnable end) {
        if (v == null) return;
        v.animate().cancel();
        if (v.getVisibility() != View.VISIBLE) {
            if (end != null) end.run();
            return;
        }
        if (!animationsEnabled(v.getContext()) || durationMs <= 0L) {
            v.setAlpha(0f);
            v.setVisibility(View.GONE);
            if (end != null) end.run();
            return;
        }
        v.animate().alpha(0f).setDuration(durationMs).setInterpolator(FAST_OUT_SLOW_IN)
                .withEndAction(() -> {
                    v.setVisibility(View.GONE);
                    if (end != null) end.run();
                }).start();
    }

    public static void crossfadeEnter(View in) {
        if (in == null) return;
        in.animate().cancel();
        in.setVisibility(View.VISIBLE);
        if (!animationsEnabled(in.getContext())) {
            in.setAlpha(1f);
            in.setTranslationY(0f);
            return;
        }
        in.setAlpha(0f);
        in.setTranslationY(Ui.dp(in.getContext(), 5));
        in.animate().alpha(1f).translationY(0f).setDuration(130L).setInterpolator(FAST_OUT_SLOW_IN).start();
    }

    public static void staggerItem(View v, int position) {
        if (v == null) return;
        if (Boolean.TRUE.equals(v.getTag(R.id.tsuyu_anim_bound))) return;
        v.setTag(R.id.tsuyu_anim_bound, Boolean.TRUE);
        if (!animationsEnabled(v.getContext()) || position < 0 || position > 4) return;
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(Ui.dp(v.getContext(), 9));
        v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(position * 14L)
                .setDuration(140L)
                .setInterpolator(FAST_OUT_SLOW_IN)
                .start();
    }

    public static void animateProgress(View fill, View track, float fraction, boolean animate) {
        if (fill == null || track == null) return;
        float clamped = Math.max(0f, Math.min(1f, fraction));
        if (clamped <= 0f) {
            track.setVisibility(View.GONE);
            return;
        }
        track.setVisibility(View.VISIBLE);
        fill.setBackgroundColor(TsuyuTheme.accent());
        Object prevObj = fill.getTag(R.id.tsuyu_progress_anim);
        if (prevObj instanceof ValueAnimator) {
            ((ValueAnimator) prevObj).cancel();
            fill.setTag(R.id.tsuyu_progress_anim, null);
        }
        fill.animate().cancel();
        ViewGroup.LayoutParams lp = fill.getLayoutParams();
        if (lp != null && lp.width != ViewGroup.LayoutParams.MATCH_PARENT) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            fill.setLayoutParams(lp);
        }
        fill.setPivotX(0f);
        float targetScale = Math.max(0.02f, clamped);
        if (!animate || !animationsEnabled(track.getContext())) {
            fill.setScaleX(targetScale);
            return;
        }
        fill.setScaleX(0f);
        fill.animate().scaleX(targetScale).setDuration(210L).setInterpolator(FAST_OUT_SLOW_IN).start();
    }

    public static void animateBadgePop(View badge) {
        if (badge == null || badge.getVisibility() != View.VISIBLE) return;
        springPop(badge, 1.48f);
    }

    public static void heartBurst(ViewGroup host, float x, float y) {
        if (host == null) return;
        Context c = host.getContext();
        hapticConfirm(host);
        int size = Ui.dp(c, 88);
        ImageView iv = new ImageView(c);
        iv.setImageResource(R.drawable.ic_v_heart_filled);
        iv.setImageTintList(ColorStateList.valueOf(TsuyuTheme.BADGE_RED));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size);
        lp.leftMargin = Math.round(x - size * 0.5f);
        lp.topMargin = Math.round(y - size * 0.5f);
        host.addView(iv, lp);
        iv.setRotation((float) ((Math.random() - 0.5) * 24.0));
        if (!animationsEnabled(c)) {
            host.postDelayed(() -> host.removeView(iv), 260L);
            return;
        }
        iv.setScaleX(0.15f);
        iv.setScaleY(0.15f);
        iv.setAlpha(0f);
        iv.animate().scaleX(1.22f).scaleY(1.22f).alpha(1f).setDuration(150L).setInterpolator(OVERSHOOT)
                .withEndAction(() -> iv.animate()
                        .scaleX(1.0f).scaleY(1.0f)
                        .translationYBy(-Ui.dp(c, 34))
                        .alpha(0f)
                        .setStartDelay(120L)
                        .setDuration(260L)
                        .setInterpolator(FAST_OUT_SLOW_IN)
                        .withEndAction(() -> host.removeView(iv))
                        .start())
                .start();
    }

    public static void animateSubscribe(MaterialButton btn, boolean subscribed, boolean animate) {
        if (btn == null) return;
        Context c = btn.getContext();
        int accent = TsuyuTheme.accent();
        if (animate && animationsEnabled(c) && btn.getParent() instanceof ViewGroup) {
            AutoTransition tr = new AutoTransition();
            tr.setDuration(130L);
            tr.setInterpolator(FAST_OUT_SLOW_IN);
            tr.addTarget(btn);
            TransitionManager.beginDelayedTransition((ViewGroup) btn.getParent(), tr);
        }
        btn.setCornerRadius(Ui.dp(c, TsuyuTheme.radius(c, 14f)));
        if (subscribed) {
            btn.setText("Вы подписаны");
            btn.setBackgroundTintList(ColorStateList.valueOf(TsuyuTheme.cardColor()));
            btn.setTextColor(TsuyuTheme.TEXT);
            btn.setStrokeColor(ColorStateList.valueOf(TsuyuTheme.lineColor()));
            btn.setStrokeWidth(Math.max(1, Ui.dp(c, 1)));
        } else {
            btn.setText("Подписаться");
            btn.setBackgroundTintList(ColorStateList.valueOf(accent));
            btn.setTextColor(TsuyuTheme.onAccent(accent));
            btn.setStrokeWidth(0);
        }
        if (animate) {
            haptic(btn);
            springPop(btn, 0.92f);
        }
    }

    public static void animateTextColor(TextView tv, int toColor) {
        if (tv == null) return;
        Object prev = tv.getTag(R.id.tsuyu_text_anim);
        if (prev instanceof ValueAnimator) {
            ((ValueAnimator) prev).cancel();
            tv.setTag(R.id.tsuyu_text_anim, null);
        }
        int from = tv.getCurrentTextColor();
        if (from == toColor || !animationsEnabled(tv.getContext())) {
            tv.setTextColor(toColor);
            return;
        }
        ValueAnimator va = ValueAnimator.ofObject(new ArgbEvaluator(), from, toColor);
        va.setDuration(120L);
        va.setInterpolator(FAST_OUT_SLOW_IN);
        va.addUpdateListener(a -> tv.setTextColor((int) a.getAnimatedValue()));
        tv.setTag(R.id.tsuyu_text_anim, va);
        va.start();
    }

    public static void animateFloat(View v) {
        if (v == null) return;
        Object prev = v.getTag(R.id.tsuyu_float_anim);
        if (prev instanceof ObjectAnimator) {
            ((ObjectAnimator) prev).cancel();
            v.setTag(R.id.tsuyu_float_anim, null);
        }
        if (!animationsEnabled(v.getContext())) {
            v.setTranslationY(0f);
            return;
        }
        ObjectAnimator oa = ObjectAnimator.ofFloat(v, View.TRANSLATION_Y, 0f, -Ui.dp(v.getContext(), 6), 0f);
        oa.setDuration(2200L);
        oa.setRepeatCount(ValueAnimator.INFINITE);
        oa.setInterpolator(FAST_OUT_SLOW_IN);
        v.setTag(R.id.tsuyu_float_anim, oa);
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {}
            @Override public void onViewDetachedFromWindow(View view) {
                Object cur = view.getTag(R.id.tsuyu_float_anim);
                if (cur instanceof ObjectAnimator) ((ObjectAnimator) cur).cancel();
                view.setTag(R.id.tsuyu_float_anim, null);
                view.removeOnAttachStateChangeListener(this);
            }
        });
        oa.start();
    }

    public static void applyEnterTransition(Activity a) {
        if (a == null || !animationsEnabled(a)) return;
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                a.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, R.anim.tsuyu_enter, R.anim.tsuyu_exit);
            } else {
                a.overridePendingTransition(R.anim.tsuyu_enter, R.anim.tsuyu_exit);
            }
        } catch (Throwable ignored) {}
    }

    public static void applyExitTransition(Activity a) {
        if (a == null || !animationsEnabled(a)) return;
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                a.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, R.anim.tsuyu_pop_enter, R.anim.tsuyu_pop_exit);
            } else {
                a.overridePendingTransition(R.anim.tsuyu_pop_enter, R.anim.tsuyu_pop_exit);
            }
        } catch (Throwable ignored) {}
    }

    public static int windowWidthDp(Context c) {
        if (c == null) return 360;
        Configuration cfg = c.getResources().getConfiguration();
        int w = cfg.screenWidthDp;
        if (w > 0) return w;
        float d = c.getResources().getDisplayMetrics().density;
        return d > 0f ? Math.round(c.getResources().getDisplayMetrics().widthPixels / d) : 360;
    }

    public static boolean useNavRail(Context c) {
        return windowWidthDp(c) >= 600;
    }

    public static boolean isExpanded(Context c) {
        return windowWidthDp(c) >= 840;
    }

    public static boolean useTwoPanePlayer(Context c) {
        return windowWidthDp(c) >= 760;
    }

    public static int feedSpan(Context c) {
        return feedSpanForWidth(windowWidthDp(c));
    }

    public static int feedSpanForWidth(int widthDp) {
        if (widthDp >= 840) return 3;
        if (widthDp >= 600) return 2;
        return 1;
    }

    public static int gridSpan(Context c) {
        return gridSpanForWidth(windowWidthDp(c));
    }

    public static int gridSpanForWidth(int widthDp) {
        return Math.max(2, Math.min(6, Math.round(widthDp / 190f)));
    }

    public static int posterSpan(Context c) {
        int cs = 100;
        try { cs = ThemeManager.getCardScale(c); } catch (Throwable ignored) {}
        return posterSpanForWidth(windowWidthDp(c), cs);
    }

    public static int posterSpanForWidth(int widthDp, int cardScale) {
        float scale = Math.max(0.70f, Math.min(1.30f, cardScale / 100f));
        float tile = 162f * scale;
        return Math.max(2, Math.min(6, Math.round(widthDp / tile)));
    }

    public static int wallSpan(Context c) {
        int w = windowWidthDp(c);
        if (w >= 840) return 5;
        if (w >= 600) return 4;
        return 3;
    }

    public static void applyEdgeToEdge(Activity a) {
        if (a == null) return;
        Window w = a.getWindow();
        if (w == null) return;
        WindowCompat.setDecorFitsSystemWindows(w, false);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        WindowInsetsControllerCompat ctrl = WindowCompat.getInsetsController(w, w.getDecorView());
        if (ctrl != null) {
            ctrl.setAppearanceLightStatusBars(false);
            ctrl.setAppearanceLightNavigationBars(false);
        }
    }

    public static void applySystemInsetsPadding(View v, boolean left, boolean top, boolean right, boolean bottom) {
        if (v == null) return;
        final int pl = v.getPaddingLeft();
        final int pt = v.getPaddingTop();
        final int pr = v.getPaddingRight();
        final int pb = v.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(v, (view, insets) -> {
            androidx.core.graphics.Insets sb = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(
                    left ? pl + sb.left : pl,
                    top ? pt + sb.top : pt,
                    right ? pr + sb.right : pr,
                    bottom ? pb + sb.bottom : pb
            );
            return insets;
        });
        ViewCompat.requestApplyInsets(v);
    }

    public static void applySurfaceTheme(Activity a, ImageView wallpaper, View tint, View root) {
        if (a == null) return;
        boolean wp = ThemeManager.hasCustomWallpaper(a);
        if (wallpaper != null && tint != null) {
            if (wp) {
                int blur = ThemeManager.getBlur(a);
                boolean useBlur = blur > 0 && animationsEnabled(a);
                int trans = ThemeManager.getTransparency(a);
                int alpha = Math.max(40, (int) (255 * (100 - trans) / 100f * 0.82f));
                tint.setBackgroundColor(Color.argb(alpha, 7, 8, 10));
                tint.setVisibility(View.VISIBLE);
                Bitmap cached = ThemeManager.getCachedWallpaperBitmap(a, useBlur);
                if (cached != null) {
                    wallpaper.setImageBitmap(cached);
                    wallpaper.setVisibility(View.VISIBLE);
                } else {
                    wallpaper.setVisibility(View.INVISIBLE);
                    Context appCtx = a.getApplicationContext();
                    int token = (useBlur ? 1 : 0) * 31 + blur;
                    wallpaper.setTag(R.id.tsuyu_wide_key, token);
                    App app = App.app();
                    if (app != null && app.io != null) {
                        app.io.execute(() -> {
                            Bitmap decoded = ThemeManager.getWallpaperBitmap(appCtx, useBlur);
                            app.main.post(() -> {
                                if (!Ui.isAlive(a)) return;
                                Object cur = wallpaper.getTag(R.id.tsuyu_wide_key);
                                if (!(cur instanceof Integer) || (Integer) cur != token) return;
                                if (decoded != null && !decoded.isRecycled()) {
                                    wallpaper.setImageBitmap(decoded);
                                    wallpaper.setVisibility(View.VISIBLE);
                                } else {
                                    wallpaper.setVisibility(View.GONE);
                                }
                            });
                        });
                    }
                }
            } else {
                wallpaper.setTag(R.id.tsuyu_wide_key, null);
                wallpaper.setImageDrawable(null);
                wallpaper.setVisibility(View.GONE);
                tint.setVisibility(View.GONE);
            }
        }
        if (root != null) {
            root.setBackgroundColor(wp ? Color.TRANSPARENT : TsuyuTheme.bgColor());
        }
    }

    public static void applyAvatarShape(ShapeableImageView v, Context c) {
        if (v == null) return;
        ShapeAppearanceModel.Builder b = ShapeAppearanceModel.builder();
        if (TsuyuTheme.isSquareStyle(c)) {
            b.setAllCorners(CornerFamily.ROUNDED, Ui.dp(c, 8));
        } else {
            b.setAllCornerSizes(new RelativeCornerSize(0.5f));
        }
        v.setShapeAppearanceModel(b.build());
    }

    public static void applyCardRadius(MaterialCardView v, Context c, float normalDp) {
        if (v == null) return;
        v.setRadius(Ui.dp(c, TsuyuTheme.radius(c, normalDp)));
    }

    public static void applyImageRadius(ShapeableImageView v, Context c, float normalDp) {
        if (v == null) return;
        float r = Ui.dp(c, TsuyuTheme.radius(c, normalDp));
        v.setShapeAppearanceModel(ShapeAppearanceModel.builder().setAllCorners(CornerFamily.ROUNDED, r).build());
    }

    public static void applyButtonRadius(MaterialButton v, Context c, float normalDp) {
        if (v == null) return;
        v.setCornerRadius(Ui.dp(c, TsuyuTheme.radius(c, normalDp)));
    }

    public static void applyChipRadius(com.google.android.material.chip.Chip v, Context c, float normalDp) {
        if (v == null) return;
        v.setChipCornerRadius(Ui.dp(c, TsuyuTheme.radius(c, normalDp)));
    }

    public static void styleTabLayout(TabLayout tl, int accent, boolean onVideo) {
        if (tl == null) return;
        tl.setSelectedTabIndicatorColor(accent);
        if (onVideo) {
            tl.setTabTextColors(0xbfffffff, Color.WHITE);
        } else {
            tl.setTabTextColors(TsuyuTheme.MUTED, TsuyuTheme.accentLink(accent));
        }
    }

    public static void updateSlidingIndicator(View indicator, View target, boolean animate) {
        if (indicator == null || target == null) return;
        Runnable move = () -> {
            float toX = target.getX();
            int toW = target.getWidth();
            if (toW <= 0) return;
            indicator.animate().cancel();
            Object prev = indicator.getTag(R.id.tsuyu_indicator_anim);
            if (prev instanceof ValueAnimator) {
                ((ValueAnimator) prev).cancel();
                indicator.setTag(R.id.tsuyu_indicator_anim, null);
            }
            int baseW = indicator.getWidth();
            if (baseW <= 0) {
                ViewGroup.LayoutParams lp = indicator.getLayoutParams();
                if (lp != null) {
                    lp.width = toW;
                    indicator.setLayoutParams(lp);
                }
                indicator.setPivotX(0f);
                indicator.setScaleX(1f);
                indicator.setX(toX);
                return;
            }
            indicator.setPivotX(0f);
            float targetScale = Math.max(0.05f, toW / (float) baseW);
            if (!animate || !animationsEnabled(indicator.getContext())) {
                indicator.setX(toX);
                indicator.setScaleX(targetScale);
                return;
            }
            indicator.animate()
                    .x(toX)
                    .scaleX(targetScale)
                    .setDuration(150L)
                    .setInterpolator(FAST_OUT_SLOW_IN)
                    .start();
        };
        if (target.getWidth() > 0) move.run();
        else target.post(move);
    }

    public static void installBackBridge(Activity a) {
        if (!(a instanceof ComponentActivity)) return;
        ComponentActivity ca = (ComponentActivity) a;
        final OnBackPressedCallback[] holder = new OnBackPressedCallback[1];
        holder[0] = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                setEnabled(false);
                try {
                    ca.onBackPressed();
                } finally {
                    if (!ca.isFinishing() && !ca.isDestroyed()) {
                        setEnabled(true);
                    }
                }
            }
        };
        ca.getOnBackPressedDispatcher().addCallback(ca, holder[0]);
    }
}
