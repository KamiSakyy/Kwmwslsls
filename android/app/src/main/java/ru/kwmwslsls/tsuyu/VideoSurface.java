package ru.kwmwslsls.tsuyu;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;

/** 16:9 player or 2:3 poster, without hard-coded pixel heights. */
public final class VideoSurface extends FrameLayout {
    private float ratio = 16f / 9f;
    private boolean enforceRatio = true;
    private int maxHeightPx;

    public VideoSurface(Context context) { super(context); }

    public VideoSurface(Context context, AttributeSet attrs) {
        super(context, attrs);
        if (attrs != null) {
            TypedArray values = context.obtainStyledAttributes(attrs, R.styleable.VideoSurface);
            ratio = values.getFloat(R.styleable.VideoSurface_tsuyuAspectRatio, ratio);
            values.recycle();
        }
    }

    public VideoSurface(Context context, AttributeSet attrs, int defStyleAttr) { this(context, attrs); }

    public void setAspectRatio(float value) {
        if (value <= 0 || Float.isNaN(value) || Float.isInfinite(value)) return;
        if (Math.abs(ratio - value) > 0.001f) { ratio = value; requestLayout(); }
    }

    public void setEnforceRatio(boolean enforce) {
        if (enforceRatio == enforce) return;
        enforceRatio = enforce;
        requestLayout();
    }

    public void setMaxHeightPx(int max) {
        if (maxHeightPx == max) return;
        maxHeightPx = Math.max(0, max);
        requestLayout();
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthMode = View.MeasureSpec.getMode(widthMeasureSpec);
        int heightMode = View.MeasureSpec.getMode(heightMeasureSpec);
        if (enforceRatio && ratio > 0 && widthMode == View.MeasureSpec.EXACTLY && heightMode != View.MeasureSpec.EXACTLY) {
            int width = View.MeasureSpec.getSize(widthMeasureSpec);
            int height = Math.round(width / ratio);
            if (maxHeightPx > 0) height = Math.min(height, maxHeightPx);
            if (heightMode == View.MeasureSpec.AT_MOST) height = Math.min(height, View.MeasureSpec.getSize(heightMeasureSpec));
            heightMeasureSpec = View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }
}
