package com.kagiyama.gameTurbo;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

public class CrosshairView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int style = 0; // 0 = cross+dot, 1 = dot, 2 = circle+dot
    private float sizeDp = 12f;

    public CrosshairView(Context context) {
        super(context);
        paint.setColor(0xEE22C55E);
        paint.setStrokeWidth(dp(2f));
        paint.setStyle(Paint.Style.STROKE);
    }

    public void configure(int style, int color, float sizeDp) {
        this.style = style;
        this.sizeDp = sizeDp;
        paint.setColor(color);
        invalidate();
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float r = dp(sizeDp);
        float gap = dp(3f);

        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(cx, cy, dp(2f), paint);

        if (style == 0) {
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawLine(cx - r, cy, cx - gap, cy, paint);
            canvas.drawLine(cx + gap, cy, cx + r, cy, paint);
            canvas.drawLine(cx, cy - r, cx, cy - gap, paint);
            canvas.drawLine(cx, cy + gap, cx, cy + r, paint);
        } else if (style == 2) {
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawCircle(cx, cy, r * 0.85f, paint);
        }
    }
}
