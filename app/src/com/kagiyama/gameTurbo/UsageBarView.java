package com.kagiyama.gameTurbo;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.PathInterpolator;

public class UsageBarView extends View {
    private static final PathInterpolator EASE = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private float pct = 0f;
    private float targetPct = 0f;
    private ValueAnimator anim;

    public UsageBarView(Context context, int startColor, int endColor) {
        super(context);
        bgPaint.setColor(0x18FFFFFF);
        fillPaint.setColor(startColor);
    }

    public void setAccentColor(int color) {
        fillPaint.setColor(color);
        invalidate();
    }

    public void setPercent(int percent) {
        float next = Math.max(0f, Math.min(100f, percent)) / 100f;
        if (Math.abs(next - targetPct) < 0.01f) {
            return;
        }
        targetPct = next;
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(pct, targetPct);
        anim.setDuration(240);
        anim.setInterpolator(EASE);
        anim.addUpdateListener(a -> {
            pct = (Float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float r = getHeight() / 2f;
        rect.set(0, 0, getWidth(), getHeight());
        canvas.drawRoundRect(rect, r, r, bgPaint);
        if (pct <= 0.01f) return;
        float fw = Math.max(getHeight(), Math.min(getWidth(), getWidth() * pct));
        rect.set(0, 0, fw, getHeight());
        canvas.drawRoundRect(rect, r, r, fillPaint);
    }
}
