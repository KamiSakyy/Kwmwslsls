package com.tsuyu.line;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;
import java.util.ArrayList;

public final class ShimmerView extends View {
    private static final ArrayList<ShimmerView> ACTIVE = new ArrayList<>();
    private static ValueAnimator sharedAnimator;
    private static float sharedPhase = -0.6f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final RectF bounds = new RectF();
    private LinearGradient shader;
    private boolean registered;
    private boolean circle;
    private float cornerDp = 8f;

    public ShimmerView(Context context) {
        super(context);
        init();
    }

    public ShimmerView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ShimmerView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        circle = "circle".equals(getTag());
        if (getId() == R.id.sk_thumb) {
            cornerDp = 0f;
        }
        paint.setColor(0xff171b24);
    }

    public void setCornerDp(float dp) {
        cornerDp = Math.max(0f, dp);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        bounds.set(0f, 0f, w, h);
        if (w > 0 && h > 0) {
            float span = Math.max(w * 0.85f, Ui.dp(getContext(), 96));
            shader = new LinearGradient(
                    -span, 0f, span, h * 0.35f,
                    new int[]{0xff151922, 0xff222836, 0xff151922},
                    new float[]{0f, 0.5f, 1f},
                    Shader.TileMode.CLAMP
            );
            paint.setShader(shader);
        } else {
            shader = null;
            paint.setShader(null);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (shader != null && TsuyuMotion.animationsEnabled(getContext())) {
            float travel = w * 1.9f;
            matrix.setTranslate(sharedPhase * travel, 0f);
            shader.setLocalMatrix(matrix);
            paint.setShader(shader);
        } else {
            paint.setShader(null);
        }
        if (circle && !TsuyuTheme.isSquareStyle(getContext())) {
            float r = Math.min(w, h) * 0.5f;
            canvas.drawCircle(w * 0.5f, h * 0.5f, r, paint);
        } else if (circle) {
            float r = Ui.dp(getContext(), 6f);
            canvas.drawRoundRect(bounds, r, r, paint);
        } else if (cornerDp <= 0f) {
            canvas.drawRect(bounds, paint);
        } else {
            float r = Ui.dp(getContext(), TsuyuTheme.radius(getContext(), cornerDp));
            canvas.drawRoundRect(bounds, r, r, paint);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        syncAnimator();
    }

    @Override
    protected void onDetachedFromWindow() {
        unregister();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && isAttachedToWindow() && getVisibility() == VISIBLE) {
            syncAnimator();
        } else {
            unregister();
        }
    }

    private void syncAnimator() {
        if (!TsuyuMotion.animationsEnabled(getContext()) || getVisibility() != VISIBLE || !isAttachedToWindow()) {
            unregister();
            return;
        }
        if (registered) return;
        registered = true;
        ACTIVE.add(this);
        if (sharedAnimator == null) {
            sharedAnimator = ValueAnimator.ofFloat(-0.6f, 1.2f);
            sharedAnimator.setDuration(1100L);
            sharedAnimator.setRepeatCount(ValueAnimator.INFINITE);
            sharedAnimator.setInterpolator(new LinearInterpolator());
            sharedAnimator.addUpdateListener(a -> {
                sharedPhase = (float) a.getAnimatedValue();
                for (int i = ACTIVE.size() - 1; i >= 0; i--) {
                    ShimmerView v = ACTIVE.get(i);
                    if (v.isAttachedToWindow() && v.getVisibility() == VISIBLE) {
                        v.postInvalidateOnAnimation();
                    } else {
                        v.registered = false;
                        ACTIVE.remove(i);
                    }
                }
                if (ACTIVE.isEmpty() && sharedAnimator != null) {
                    sharedAnimator.cancel();
                    sharedAnimator = null;
                }
            });
            sharedAnimator.start();
        } else if (!sharedAnimator.isStarted()) {
            sharedAnimator.start();
        }
    }

    private void unregister() {
        if (!registered) return;
        registered = false;
        ACTIVE.remove(this);
        if (ACTIVE.isEmpty() && sharedAnimator != null) {
            sharedAnimator.cancel();
            sharedAnimator = null;
        }
    }
}
