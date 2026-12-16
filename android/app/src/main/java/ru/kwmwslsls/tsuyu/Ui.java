package ru.kwmwslsls.tsuyu;

import android.animation.Animator;
import android.animation.AnimatorInflater;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

public final class Ui {
    public static final int BG = Color.rgb(8, 10, 13);
    public static final int SURFACE = Color.rgb(16, 19, 24);
    public static final int RAISED = Color.rgb(23, 27, 33);
    public static final int BLUE = Color.rgb(20, 127, 251);
    public static final int WHITE = Color.rgb(244, 246, 248);
    public static final int SECONDARY = Color.rgb(161, 168, 179);
    public static final int MUTED = Color.rgb(111, 120, 133);
    public static final int LINE = Color.rgb(41, 46, 54);
    private Ui() { }

    public static int dp(Context c, float value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    public static TextView text(Context c, String value, float size, int color, boolean medium) {
        TextView view = new TextView(c);
        view.setText(value == null ? "" : value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        view.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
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

    public static Drawable rippleBackground(Drawable content, float radiusDp, Context c) {
        return new RippleDrawable(ColorStateList.valueOf(0x26FFFFFF), content, shape(Color.WHITE, radiusDp, c));
    }

    public static TextView chip(Context c, String label, boolean selected) {
        TextView chip = text(c, label, 12, selected ? WHITE : SECONDARY, true);
        chip.setGravity(android.view.Gravity.CENTER);
        chip.setPadding(dp(c, 14), dp(c, 9), dp(c, 14), dp(c, 9));
        chip.setBackground(rippleBackground(strokeShape(selected ? BLUE : RAISED, 12, selected ? BLUE : LINE, c), 12, c));
        chip.setClickable(true);
        chip.setFocusable(true);
        return chip;
    }

    public static TextView button(Context c, String label, boolean primary) {
        TextView button = text(c, label, 13, WHITE, true);
        button.setGravity(android.view.Gravity.CENTER);
        button.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        button.setBackground(rippleBackground(strokeShape(primary ? BLUE : RAISED, 10, primary ? BLUE : LINE, c), 10, c));
        button.setClickable(true);
        button.setFocusable(true);
        return button;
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

    public static void animateEntrance(View view, long delayMs) {
        if (view == null) return;
        view.setAlpha(0f);
        view.setScaleX(0.94f);
        view.setScaleY(0.94f);
        Animator animator = AnimatorInflater.loadAnimator(view.getContext(), R.animator.card_entrance);
        animator.setTarget(view);
        animator.setStartDelay(Math.max(0, delayMs));
        animator.start();
    }

    public static void tap(View view) {
        if (view == null) return;
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        view.animate().cancel();
        cancelSpring(view, R.id.ui_scale_x_spring);
        cancelSpring(view, R.id.ui_scale_y_spring);
        view.setScaleX(0.93f);
        view.setScaleY(0.93f);
        SpringForce force = new SpringForce(1f)
                .setDampingRatio(SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY)
                .setStiffness(SpringForce.STIFFNESS_MEDIUM);
        SpringAnimation x = new SpringAnimation(view, DynamicAnimation.SCALE_X, 1f);
        x.setSpring(force);
        SpringAnimation y = new SpringAnimation(view, DynamicAnimation.SCALE_Y, 1f);
        y.setSpring(new SpringForce(1f)
                .setDampingRatio(SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY)
                .setStiffness(SpringForce.STIFFNESS_MEDIUM));
        view.setTag(R.id.ui_scale_x_spring, x);
        view.setTag(R.id.ui_scale_y_spring, y);
        x.start();
        y.start();
    }

    private static void cancelSpring(View view, int tagId) {
        Object tagged = view.getTag(tagId);
        if (tagged instanceof SpringAnimation) {
            ((SpringAnimation) tagged).cancel();
            view.setTag(tagId, null);
        }
    }

    public static void toast(Context c, String message) {
        Toast.makeText(c, message, Toast.LENGTH_SHORT).show();
    }
}
