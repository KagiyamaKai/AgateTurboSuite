package com.kagiyama.gameTurbo;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.PathInterpolator;

public class TurboGaugeView extends View {
    private static final PathInterpolator EASE = new PathInterpolator(0.22f, 1f, 0.36f, 1f);

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint numPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint statePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcRect = new RectF();

    private float targetFraction = 1.0f;
    private float drawFraction = 1.0f;
    private int displayValue = 120;
    private String unitLabel = "HZ";
    private String statusLabel = "READY";
    private int accentColor = UiTokens.ACCENT;
    private ValueAnimator anim;

    public TurboGaugeView(Context context) {
        super(context);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setColor(0x1CFFFFFF);

        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        arcPaint.setColor(accentColor);

        numPaint.setTextAlign(Paint.Align.CENTER);
        numPaint.setColor(UiTokens.TXT_PRIMARY);
        numPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        numPaint.setFontFeatureSettings("tnum");

        unitPaint.setTextAlign(Paint.Align.CENTER);
        unitPaint.setColor(UiTokens.TXT_TERTIARY);
        unitPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        unitPaint.setLetterSpacing(0.14f);

        statePaint.setTextAlign(Paint.Align.CENTER);
        statePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        statePaint.setLetterSpacing(0.10f);
    }

    public void setTelemetry(int fps, int maxHz) {
        int safeMax = Math.max(60, maxHz);
        boolean idle = (fps <= 0);
        int showVal = idle ? safeMax : fps;
        float frac = idle ? 1.0f : Math.max(0.06f, Math.min(1.0f, fps / (float) safeMax));

        this.displayValue = showVal;
        this.unitLabel = idle ? "HZ" : "FPS";
        if (idle) {
            this.statusLabel = "READY";
            this.accentColor = UiTokens.ACCENT;
        } else if (fps >= safeMax * 0.8f) {
            this.statusLabel = "LOCKED";
            this.accentColor = UiTokens.ACCENT;
        } else if (fps >= 48) {
            this.statusLabel = "SMOOTH";
            this.accentColor = UiTokens.OK;
        } else if (fps >= 28) {
            this.statusLabel = "FAIR";
            this.accentColor = UiTokens.WARN;
        } else {
            this.statusLabel = "LOW";
            this.accentColor = UiTokens.DANGER;
        }
        arcPaint.setColor(accentColor);

        if (Math.abs(frac - targetFraction) > 0.01f) {
            targetFraction = frac;
            if (anim != null) anim.cancel();
            anim = ValueAnimator.ofFloat(drawFraction, targetFraction);
            anim.setDuration(320);
            anim.setInterpolator(EASE);
            anim.addUpdateListener(a -> {
                drawFraction = (Float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        } else {
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float minSide = Math.min(w, h);
        float stroke = Math.max(4f, minSide * 0.042f);
        float r = minSide * 0.435f;
        float cx = w / 2f;
        float cy = h / 2f;
        arcRect.set(cx - r, cy - r, cx + r, cy + r);

        trackPaint.setStrokeWidth(stroke);
        arcPaint.setStrokeWidth(stroke);
        numPaint.setTextSize(minSide * 0.295f);
        unitPaint.setTextSize(minSide * 0.088f);
        statePaint.setTextSize(minSide * 0.072f);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float minSide = Math.min(getWidth(), getHeight());

        float startAng = 140f;
        float sweepMax = 260f;
        c.drawArc(arcRect, startAng, sweepMax, false, trackPaint);

        float sweep = Math.max(5f, sweepMax * drawFraction);
        c.drawArc(arcRect, startAng, sweep, false, arcPaint);

        c.drawText(unitLabel, cx, cy - minSide * 0.145f, unitPaint);
        float baselineY = cy + numPaint.getTextSize() * 0.34f;
        c.drawText(String.valueOf(displayValue), cx, baselineY, numPaint);
        statePaint.setColor(accentColor);
        c.drawText(statusLabel, cx, cy + minSide * 0.275f, statePaint);
    }
}
