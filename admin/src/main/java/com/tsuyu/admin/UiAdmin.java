package com.tsuyu.admin;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Build;
import android.util.TypedValue;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.util.*;

public final class UiAdmin {
    public static final int BG = 0xff0d0b12;
    public static final int CARD = 0xff1c1724;
    public static final int CARD_ACCENT = 0xff251e30;
    public static final int SURFACE = 0xff15111c;
    public static final int NAV = 0xff15111c;
    public static final int PURPLE = 0xffc8a7ff;
    public static final int PURPLE_DARK = 0xff21152f;
    public static final int PURPLE_LIGHT = 0xffe2ccff;
    public static final int LINE = 0xff352a43;
    public static final int TEXT = 0xfff7f0ff;
    public static final int MUTED = 0xffa99bb8;
    public static final int GREEN = 0xff88e0a0;
    public static final int RED = 0xffff6b81;
    public static final int GOLD = 0xffffcf70;
    public static final int AMBER = 0xfff59e0b;
    public static final int CYAN = 0xff80d4ff;

    private static final Typeface SANS_NORMAL = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface SANS_BOLD = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private UiAdmin() {}

    public static int dp(Context c, float v) {
        float d = c.getResources().getDisplayMetrics().density;
        return (int) (v * (d > 0f ? d : 2f) + 0.5f);
    }

    public static LinearLayout.LayoutParams lp(Context c, int w, int h) {
        return new LinearLayout.LayoutParams(w < 0 ? w : dp(c, w), h < 0 ? h : dp(c, h));
    }

    public static void space(LinearLayout host, int height) {
        View v = new View(host.getContext());
        host.addView(v, lp(host.getContext(), 1, height));
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static GradientDrawable shape(int color, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static GradientDrawable stroke(int color, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(dp(c, 1), LINE);
        return g;
    }

    public static GradientDrawable gradient(int top, int bottom, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static void press(View v) {
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnTouchListener((view, e) -> {
            if (!view.isEnabled()) return false;
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.965f).scaleY(0.965f).alpha(0.88f).setDuration(60).setInterpolator(new DecelerateInterpolator()).start();
            } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(120).setInterpolator(new DecelerateInterpolator()).start();
            }
            return false;
        });
    }

    public static TextView text(Context c, String val, int sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(val);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(bold ? SANS_BOLD : SANS_NORMAL);
        t.setIncludeFontPadding(false);
        return t;
    }

    public static TextView label(Context c, String val) {
        TextView t = text(c, val, 10, MUTED, true);
        t.setLetterSpacing(0.08f);
        return t;
    }

    public static TextView button(Context c, String title, boolean primary, Runnable action) {
        TextView t = text(c, title, 13, primary ? PURPLE_DARK : TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10));
        t.setMinHeight(dp(c, 42));
        t.setBackground(primary ? gradient(0xffe2ccff, PURPLE, 14, c) : stroke(CARD, 14, c));
        press(t);
        if (action != null) t.setOnClickListener(v -> action.run());
        return t;
    }

    public static TextView dangerButton(Context c, String title, Runnable action) {
        TextView t = text(c, title, 13, 0xffffffff, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10));
        t.setMinHeight(dp(c, 42));
        t.setBackground(gradient(0xffff8090, RED, 14, c));
        press(t);
        if (action != null) t.setOnClickListener(v -> action.run());
        return t;
    }

    public static TextView chip(Context c, String title, boolean selected, Runnable action) {
        TextView t = text(c, title, 12, selected ? PURPLE_DARK : MUTED, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 14), dp(c, 7), dp(c, 14), dp(c, 7));
        t.setMinHeight(dp(c, 34));
        t.setBackground(selected ? gradient(0xffe2ccff, PURPLE, 12, c) : stroke(SURFACE, 12, c));
        press(t);
        if (action != null) t.setOnClickListener(v -> action.run());
        return t;
    }

    public static void toast(Context c, String msg) {
        Toast toast = new Toast(c.getApplicationContext());
        TextView t = text(c, msg, 12, TEXT, true);
        t.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        t.setBackground(stroke(0xf021192d, 18, c));
        toast.setView(t);
        toast.setDuration(Toast.LENGTH_SHORT);
        toast.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, dp(c, 76));
        toast.show();
    }

    public static void confirm(Context c, String title, String msg, String okText, Runnable onOk) {
        Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = column(c);
        box.setPadding(dp(c, 22), dp(c, 20), dp(c, 22), dp(c, 20));
        box.setBackground(stroke(CARD, 20, c));

        TextView tvTitle = text(c, title, 16, TEXT, true);
        box.addView(tvTitle);
        space(box, 8);

        TextView tvMsg = text(c, msg, 13, MUTED, false);
        box.addView(tvMsg);
        space(box, 18);

        LinearLayout row = row(c);
        row.setGravity(Gravity.END);

        TextView cancelBtn = button(c, "Отмена", false, d::dismiss);
        row.addView(cancelBtn);

        TextView okBtn = button(c, okText, true, () -> {
            d.dismiss();
            if (onOk != null) onOk.run();
        });
        LinearLayout.LayoutParams op = lp(c, -2, -2);
        op.leftMargin = dp(c, 8);
        row.addView(okBtn, op);

        box.addView(row, lp(c, -1, -2));
        d.setContentView(box);

        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            d.getWindow().setDimAmount(0.65f);
            d.getWindow().setLayout(Math.min(c.getResources().getDisplayMetrics().widthPixels - dp(c, 36), dp(c, 400)), WindowManager.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    public static final class Progress {
        private final Dialog dialog;
        private final TextView text;

        public Progress(Activity a, String msg) {
            dialog = new Dialog(a);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            LinearLayout box = column(a);
            box.setPadding(dp(a, 24), dp(a, 20), dp(a, 24), dp(a, 20));
            box.setGravity(Gravity.CENTER_HORIZONTAL);
            box.setBackground(stroke(CARD, 24, a));

            ProgressBar bar = new ProgressBar(a);
            box.addView(bar, lp(a, 40, 40));
            space(box, 14);

            text = text(a, msg, 13, TEXT, true);
            text.setGravity(Gravity.CENTER);
            box.addView(text);

            dialog.setContentView(box);
            dialog.setCancelable(false);
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                dialog.getWindow().setDimAmount(0.65f);
                dialog.getWindow().setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels - dp(a, 36), dp(a, 380)), WindowManager.LayoutParams.WRAP_CONTENT);
            }
            dialog.show();
        }

        public void setMessage(String s) { text.setText(s); }
        public void dismiss() { try { dialog.dismiss(); } catch (Throwable ignored) {} }
    }

    public static final class Icon extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private String kind;
        public int color = MUTED;

        public Icon(Context c, String type) {
            super(c);
            kind = type;
        }

        public void setKind(String type) {
            kind = type;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            c.save();
            float size = Math.min(getWidth(), getHeight()) * 0.62f;
            c.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
            c.scale(size / 24f, size / 24f);

            p.setColor(color);
            p.setStrokeWidth(2.0f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);

            Path path = new Path();
            switch (kind) {
                case "stats":
                case "online": // Analytics chart icon
                    c.drawLine(3, 20, 21, 20, p);
                    c.drawLine(6, 20, 6, 14, p);
                    c.drawLine(11, 20, 11, 8, p);
                    c.drawLine(16, 20, 16, 4, p);
                    path.moveTo(5, 12);
                    path.lineTo(11, 7);
                    path.lineTo(16, 3);
                    path.lineTo(20, 5);
                    c.drawPath(path, p);
                    break;
                case "users": // Users group icon
                    c.drawCircle(12, 7, 3.8f, p);
                    path.moveTo(5, 19);
                    path.cubicTo(5, 14.5f, 8.5f, 13.5f, 12, 13.5f);
                    path.cubicTo(15.5f, 13.5f, 19, 14.5f, 19, 19);
                    c.drawPath(path, p);
                    break;
                case "reviews": // Heart / Chat review icon
                    path.moveTo(12, 20);
                    path.cubicTo(-3, 10, 4, 0, 12, 6);
                    path.cubicTo(20, 0, 27, 10, 12, 20);
                    c.drawPath(path, p);
                    break;
                case "rooms":
                case "room":
                    path.addRoundRect(new RectF(3, 4, 21, 16), 2.5f, 2.5f, Path.Direction.CW);
                    c.drawPath(path, p);
                    c.drawLine(8, 20, 16, 20, p);
                    c.drawLine(12, 16, 12, 20, p);
                    break;
                case "upload": // Cloud upload APK icon
                    c.drawLine(12, 17, 12, 7, p);
                    c.drawLine(7, 11, 12, 7, p);
                    c.drawLine(17, 11, 12, 7, p);
                    path.moveTo(4, 17);
                    path.lineTo(4, 21);
                    path.lineTo(20, 21);
                    path.lineTo(20, 17);
                    c.drawPath(path, p);
                    break;
                case "refresh":
                    c.drawArc(5, 5, 19, 19, 35, 285, false, p);
                    path.moveTo(18, 5);
                    path.lineTo(20, 11);
                    path.lineTo(14, 9);
                    c.drawPath(path, p);
                    break;
                case "check":
                    path.moveTo(4, 12);
                    path.lineTo(9, 17);
                    path.lineTo(20, 6);
                    c.drawPath(path, p);
                    break;
                case "close":
                case "trash":
                    c.drawLine(6, 6, 18, 18, p);
                    c.drawLine(18, 6, 6, 18, p);
                    break;
                case "search":
                    c.drawCircle(10, 10, 6.3f, p);
                    c.drawLine(15, 15, 21, 21, p);
                    break;
                default:
                    c.drawCircle(12, 12, 8, p);
                    break;
            }
            c.restore();
        }
    }

    public static final class ActivityChartView extends View {
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotInner = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final List<String> labels = new ArrayList<>();
        private final List<Integer> values = new ArrayList<>();
        private int selectedIndex = -1;

        public ActivityChartView(Context c) {
            super(c);
            linePaint.setColor(PURPLE);
            linePaint.setStrokeWidth(dp(c, 2.8f));
            linePaint.setStyle(Paint.Style.STROKE);
            linePaint.setStrokeCap(Paint.Cap.ROUND);
            linePaint.setStrokeJoin(Paint.Join.ROUND);

            dotPaint.setColor(PURPLE);
            dotPaint.setStyle(Paint.Style.FILL);

            dotInner.setColor(0xffffffff);
            dotInner.setStyle(Paint.Style.FILL);

            textPaint.setColor(MUTED);
            textPaint.setTextSize(dp(c, 10));
            textPaint.setTypeface(SANS_NORMAL);

            gridPaint.setColor(0x33352a43);
            gridPaint.setStrokeWidth(dp(c, 1));
            gridPaint.setStyle(Paint.Style.STROKE);
        }

        public void setData(List<String> lbls, List<Integer> vals) {
            labels.clear();
            values.clear();
            if (lbls != null) labels.addAll(lbls);
            if (vals != null) values.addAll(vals);
            selectedIndex = values.size() - 1;
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getAction() == MotionEvent.ACTION_DOWN || event.getAction() == MotionEvent.ACTION_MOVE) {
                if (values.size() <= 1) return true;
                float x = event.getX();
                int padLeft = dp(getContext(), 14);
                int padRight = dp(getContext(), 14);
                float step = (getWidth() - padLeft - padRight) / (float) (values.size() - 1);
                int idx = Math.round((x - padLeft) / step);
                idx = Math.max(0, Math.min(idx, values.size() - 1));
                if (idx != selectedIndex) {
                    selectedIndex = idx;
                    invalidate();
                }
                return true;
            }
            return super.onTouchEvent(event);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0 || values.isEmpty()) return;

            int padLeft = dp(getContext(), 18);
            int padRight = dp(getContext(), 18);
            int padTop = dp(getContext(), 28);
            int padBottom = dp(getContext(), 24);

            int plotW = w - padLeft - padRight;
            int plotH = h - padTop - padBottom;

            int maxVal = 1;
            for (int v : values) if (v > maxVal) maxVal = v;
            maxVal = (int) Math.ceil(maxVal * 1.15);

            // Draw horizontal grid lines
            for (int i = 0; i <= 3; i++) {
                float y = padTop + plotH * (i / 3.0f);
                canvas.drawLine(padLeft, y, w - padRight, y, gridPaint);
            }

            int n = values.size();
            float[] px = new float[n];
            float[] py = new float[n];
            for (int i = 0; i < n; i++) {
                px[i] = padLeft + (n > 1 ? (plotW * (float) i / (n - 1)) : (plotW / 2.0f));
                py[i] = padTop + plotH * (1.0f - (float) values.get(i) / maxVal);
            }

            // Draw smooth gradient fill under curve
            Path fillPath = new Path();
            fillPath.moveTo(px[0], padTop + plotH);
            fillPath.lineTo(px[0], py[0]);
            for (int i = 0; i < n - 1; i++) {
                float mx = (px[i] + px[i + 1]) / 2f;
                fillPath.cubicTo(mx, py[i], mx, py[i + 1], px[i + 1], py[i + 1]);
            }
            fillPath.lineTo(px[n - 1], padTop + plotH);
            fillPath.close();

            fillPaint.setShader(new LinearGradient(0, padTop, 0, padTop + plotH, 0x4dc8a7ff, 0x00c8a7ff, Shader.TileMode.CLAMP));
            canvas.drawPath(fillPath, fillPaint);

            // Draw curve line
            Path linePath = new Path();
            linePath.moveTo(px[0], py[0]);
            for (int i = 0; i < n - 1; i++) {
                float mx = (px[i] + px[i + 1]) / 2f;
                linePath.cubicTo(mx, py[i], mx, py[i + 1], px[i + 1], py[i + 1]);
            }
            canvas.drawPath(linePath, linePaint);

            // Draw points and X-axis labels
            for (int i = 0; i < n; i++) {
                // X label
                if (i < labels.size()) {
                    String lbl = labels.get(i);
                    float tw = textPaint.measureText(lbl);
                    canvas.drawText(lbl, px[i] - tw / 2f, h - dp(getContext(), 6), textPaint);
                }

                // Dot
                boolean isSel = (i == selectedIndex);
                float radius = dp(getContext(), isSel ? 5.5f : 3.5f);
                canvas.drawCircle(px[i], py[i], radius, dotPaint);
                canvas.drawCircle(px[i], py[i], dp(getContext(), isSel ? 3.0f : 1.8f), dotInner);

                // Highlight tooltip above selected
                if (isSel) {
                    String valText = String.valueOf(values.get(i)) + " акт.";
                    float vtw = textPaint.measureText(valText);
                    RectF pill = new RectF(px[i] - vtw / 2f - dp(getContext(), 7),
                                           py[i] - dp(getContext(), 22),
                                           px[i] + vtw / 2f + dp(getContext(), 7),
                                           py[i] - dp(getContext(), 6));
                    Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                    pillPaint.setColor(0xff2d233a);
                    canvas.drawRoundRect(pill, dp(getContext(), 6), dp(getContext(), 6), pillPaint);
                    Paint valPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                    valPaint.setColor(TEXT);
                    valPaint.setTextSize(dp(getContext(), 10));
                    valPaint.setTypeface(SANS_BOLD);
                    canvas.drawText(valText, px[i] - vtw / 2f, py[i] - dp(getContext(), 10), valPaint);
                }
            }
        }
    }

    public static String bytes(long n) {
        if (n < 0) return "—";
        if (n >= 1024L * 1024 * 1024) return String.format(Locale.US, "%.2f ГБ", n / (1024.0 * 1024 * 1024));
        if (n >= 1024L * 1024) return String.format(Locale.US, "%.2f МБ", n / (1024.0 * 1024));
        if (n >= 1024) return String.format(Locale.US, "%.0f КБ", n / 1024.0);
        return n + " Б";
    }
}
