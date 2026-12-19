package com.kagiyama.gameTurbo;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.widget.TextView;

/**
 * Centralized design tokens for Agate Turbo Suite.
 * Pure OLED neutral zinc/obsidian ramp with a single restrained sky-cyan accent.
 */
public final class UiTokens {
    // 60/30/10 OLED monochrome + single instrument accent
    public static final int BG_CANVAS      = 0xFF09090B; // true deep obsidian base
    public static final int BG_NAV         = 0xFF0C0C0F; // subtle bottom bar separation
    public static final int BG_SURFACE     = 0xFF131317; // grouped section surface
    public static final int BG_SURFACE_ALT = 0xFF1C1C22; // inset well / secondary button
    public static final int BG_PANEL       = 0xF009090B; // floating sidebar sheet

    // Hairline borders & dividers (neutral white alpha, zero blue tint soup)
    public static final int HAIRLINE       = 0x16FFFFFF; // ~9% white
    public static final int HAIRLINE_SOFT  = 0x10FFFFFF; // ~6% white row separator
    public static final int HAIRLINE_FOCUS = 0x33FFFFFF; // subtle interactive border

    // Neutral zinc text ramp
    public static final int TXT_PRIMARY    = 0xFFF4F4F5;
    public static final int TXT_SECONDARY  = 0xFFA1A1AA;
    public static final int TXT_TERTIARY   = 0xFF71717A;

    // Single accent + restrained semantic states
    public static final int ACCENT         = 0xFF38BDF8;
    public static final int ACCENT_TINT    = 0x1F38BDF8;
    public static final int ACCENT_STROKE  = 0x5538BDF8;
    public static final int OK             = 0xFF22C55E;
    public static final int OK_TINT        = 0x1C22C55E;
    public static final int OK_STROKE      = 0x4422C55E;
    public static final int WARN           = 0xFFF59E0B;
    public static final int WARN_TINT      = 0x1CF59E0B;
    public static final int WARN_STROKE    = 0x44F59E0B;
    public static final int DANGER         = 0xFFEF4444;
    public static final int DANGER_TXT     = 0xFFFCA5A5;
    public static final int DANGER_TINT    = 0x1CEF4444;
    public static final int DANGER_STROKE  = 0x48EF4444;

    // Ripple feedback
    public static final int RIPPLE_LIGHT   = 0x24FFFFFF;
    public static final int RIPPLE_DARK    = 0x28000000;

    // Strict 4-step typography scale (sp)
    public static final float TYPE_DISPLAY = 21f;
    public static final float TYPE_TITLE   = 14f;
    public static final float TYPE_BODY    = 12.5f;
    public static final float TYPE_LABEL   = 10.5f;

    // Strict shape lock (dp)
    public static final int R_SECTION      = 14;
    public static final int R_CONTROL      = 10;
    public static final int R_INNER        = 8;
    public static final int R_PILL         = 99;

    // Touch target floor (dp)
    public static final int TOUCH_MIN      = 44;

    private static final Typeface TF_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface TF_MEDIUM  = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface TF_BOLD    = Typeface.create("sans-serif-medium", Typeface.BOLD);

    private UiTokens() {}

    public static int dp(Context ctx, int value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable shape(Context ctx, int fill, int radiusDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(ctx, radiusDp));
        if (strokeColor != 0) d.setStroke(Math.max(1, Math.round(ctx.getResources().getDisplayMetrics().density * 0.75f)), strokeColor);
        return d;
    }

    public static Drawable ripple(Context ctx, int fill, int radiusDp, int strokeColor, int rippleColor) {
        GradientDrawable content = shape(ctx, fill, radiusDp, strokeColor);
        GradientDrawable mask = shape(ctx, 0xFFFFFFFF, radiusDp, 0);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    public static Drawable rippleBorderless(Context ctx, int radiusDp) {
        GradientDrawable mask = shape(ctx, 0xFFFFFFFF, radiusDp, 0);
        return new RippleDrawable(ColorStateList.valueOf(RIPPLE_LIGHT), null, mask);
    }

    public static void applyTabular(TextView tv, boolean bold) {
        tv.setTypeface(bold ? TF_BOLD : TF_MEDIUM);
        tv.setFontFeatureSettings("tnum");
    }

    public static void applyRegular(TextView tv) {
        tv.setTypeface(TF_REGULAR);
    }

    public static void applyMedium(TextView tv) {
        tv.setTypeface(TF_MEDIUM);
    }

    public static void applyBold(TextView tv) {
        tv.setTypeface(TF_BOLD);
    }

    public static View divider(Context ctx, int marginStartDp) {
        View v = new View(ctx);
        v.setBackgroundColor(HAIRLINE_SOFT);
        return v;
    }
}
