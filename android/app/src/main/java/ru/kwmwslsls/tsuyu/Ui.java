package ru.kwmwslsls.tsuyu;

import android.animation.AnimatorInflater;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.provider.Settings;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

public final class Ui {
    public static final int BG = Color.rgb(8, 10, 13);
    public static final int SURFACE = Color.rgb(16, 19, 24);
    public static final int RAISED = Color.rgb(25, 30, 37);
    public static final int BLUE = Color.rgb(38, 136, 255);
    public static final int WHITE = Color.rgb(244, 246, 248);
    public static final int SECONDARY = Color.rgb(168, 175, 187);
    public static final int MUTED = Color.rgb(126, 137, 152);
    public static final int LINE = Color.rgb(43, 49, 59);
    private Ui() { }

    public static int dp(Context c, float value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    public static int dimen(Context c, int id) { return c.getResources().getDimensionPixelSize(id); }

    public static int widthDp(Context c) { return c.getResources().getConfiguration().screenWidthDp; }

    public static int heightDp(Context c) { return c.getResources().getConfiguration().screenHeightDp; }

    public static int gridColumns(Context c, int availablePx, int minimum, int maximum, int minDimen) {
        int availableDp = Math.round(availablePx / c.getResources().getDisplayMetrics().density);
        int minDp = Math.round(dimen(c, minDimen) / c.getResources().getDisplayMetrics().density);
        return AdaptiveLayout.columns(availableDp, minDp, minimum, maximum);
    }

    public static TextView text(Context c, String value, float size, int color, boolean medium) {
        TextView view = new TextView(c);
        view.setText(value == null ? "" : value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        view.setTypeface(medium ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.create("sans-serif", Typeface.NORMAL));
        return view;
    }

    public static GradientDrawable shape(int color, float radiusDp, Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    public static GradientDrawable strokeShape(int color, float radiusDp, int stroke, Context c) {
        GradientDrawable d = shape(color, radiusDp, c);
        d.setStroke(dp(c, 1), stroke);
        return d;
    }

    public static TextView chip(Context c, String label, boolean selected) {
        TextView chip = text(c, label, 12, selected ? WHITE : SECONDARY, true);
        chip.setGravity(android.view.Gravity.CENTER);
        chip.setPadding(dp(c, 14), dp(c, 9), dp(c, 14), dp(c, 9));
        chip.setBackground(strokeShape(selected ? BLUE : RAISED, 8, selected ? BLUE : LINE, c));
        interactive(chip);
        return chip;
    }

    public static TextView button(Context c, String label, boolean primary) {
        TextView button = text(c, label, 13, WHITE, true);
        button.setGravity(android.view.Gravity.CENTER);
        button.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        button.setBackground(strokeShape(primary ? BLUE : RAISED, 9, primary ? BLUE : LINE, c));
        interactive(button);
        return button;
    }

    public static void interactive(View view) {
        if (view == null) return;
        view.setClickable(true);
        view.setFocusable(true);
        if (view.getForeground() == null) view.setForeground(new RippleDrawable(ColorStateList.valueOf(0x40A4C9FF), null, null));
        if (view.getStateListAnimator() == null) {
            try { view.setStateListAnimator(AnimatorInflater.loadStateListAnimator(view.getContext(), R.animator.press_scale)); }
            catch (Exception ignored) { }
        }
    }

    public static LinearLayout row(Context c) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        return row;
    }

    public static LinearLayout column(Context c) {
        LinearLayout column = new LinearLayout(c);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    public static TextView sectionTitle(Context c, String label) {
        TextView t = text(c, label, 18, WHITE, true);
        t.setPadding(0, dp(c, 20), 0, dp(c, 11));
        return t;
    }

    public static void margin(View view, int left, int top, int right, int bottom) {
        ViewGroup.LayoutParams raw = view.getLayoutParams();
        if (raw instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) raw;
            lp.setMargins(left, top, right, bottom);
            view.setLayoutParams(lp);
        }
    }

    public static boolean motionEnabled(Context context) {
        if (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()) return false;
        try { return Settings.Global.getFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f; }
        catch (Exception ignored) { return true; }
    }

    public static void tap(View view) {
        if (view == null) return;
        try { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); } catch (Exception ignored) { }
    }

    public static void pop(View view) {
        if (view == null) return;
        if (!motionEnabled(view.getContext())) return;
        try {
            view.animate().cancel();
            view.setScaleX(0.88f);
            view.setScaleY(0.88f);
            new SpringAnimation(view, DynamicAnimation.SCALE_X).setSpring(new SpringForce(1f).setDampingRatio(SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY).setStiffness(SpringForce.STIFFNESS_MEDIUM)).start();
            new SpringAnimation(view, DynamicAnimation.SCALE_Y).setSpring(new SpringForce(1f).setDampingRatio(SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY).setStiffness(SpringForce.STIFFNESS_MEDIUM)).start();
        } catch (Exception ignored) { view.setScaleX(1f); view.setScaleY(1f); }
    }

    public static void reveal(View view) {
        if (view == null) return;
        if (!motionEnabled(view.getContext())) { view.setAlpha(1f); view.setTranslationY(0); return; }
        view.animate().cancel();
        view.setAlpha(0f);
        view.setTranslationY(dp(view.getContext(), 8));
        view.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(new DecelerateInterpolator()).start();
    }

    public static void swap(ViewGroup parent, View next) {
        if (parent == null || next == null) return;
        if (parent.getChildCount() == 1 && parent.getChildAt(0) == next) return;
        if (motionEnabled(parent.getContext()) && parent.getChildCount() > 0) {
            try {
                AutoTransition transition = new AutoTransition();
                transition.setDuration(220);
                TransitionManager.beginDelayedTransition(parent, transition);
            } catch (Exception ignored) { }
        }
        parent.removeAllViews();
        parent.addView(next, new FrameLayoutParams());
    }

    public static void change(ViewGroup parent) {
        if (parent == null || !motionEnabled(parent.getContext())) return;
        try {
            AutoTransition transition = new AutoTransition();
            transition.setDuration(190);
            TransitionManager.beginDelayedTransition(parent, transition);
        } catch (Exception ignored) { }
    }

    public static void edgeToEdge(Activity activity, View root) {
        WindowCompat.setDecorFitsSystemWindows(activity.getWindow(), false);
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(activity.getWindow(), activity.getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);
        if (root == null) return;
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(root);
    }

    public static void fullscreenBars(Activity activity, boolean hide) {
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(activity.getWindow(), activity.getWindow().getDecorView());
        controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (hide) controller.hide(WindowInsetsCompat.Type.systemBars());
        else controller.show(WindowInsetsCompat.Type.systemBars());
    }

    public static void toast(Context c, String message) {
        Toast.makeText(c, message, Toast.LENGTH_SHORT).show();
    }

    private static final class FrameLayoutParams extends android.widget.FrameLayout.LayoutParams {
        FrameLayoutParams() { super(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); }
    }
}
