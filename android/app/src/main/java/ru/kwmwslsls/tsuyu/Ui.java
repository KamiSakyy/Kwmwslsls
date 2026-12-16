package ru.kwmwslsls.tsuyu;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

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
        view.setTypeface(Typeface.create("sans-serif", medium ? Typeface.NORMAL : Typeface.NORMAL));
        if (medium) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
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
        chip.setBackground(strokeShape(selected ? BLUE : RAISED, 18, selected ? BLUE : LINE, c));
        chip.setClickable(true);
        chip.setFocusable(true);
        return chip;
    }

    public static TextView button(Context c, String label, boolean primary) {
        TextView button = text(c, label, 13, WHITE, true);
        button.setGravity(android.view.Gravity.CENTER);
        button.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        button.setBackground(strokeShape(primary ? BLUE : RAISED, 10, primary ? BLUE : LINE, c));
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

    public static void tap(View view) {
        if (view != null) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }

    public static void toast(Context c, String message) {
        Toast.makeText(c, message, Toast.LENGTH_SHORT).show();
    }
}
