package com.kagiyama.gameTurbo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private static final int REQ_IMPORT_JSON = 101;
    private static final int REQ_EXPORT_JSON = 102;
    private static final int REQ_OVERLAY_PERM = 103;

    private static final int BG_BASE = UiTokens.BG_CANVAS;
    private static final int BG_CARD = UiTokens.BG_SURFACE;
    private static final int BORDER_HAIR = UiTokens.HAIRLINE;
    private static final int ACCENT = UiTokens.ACCENT;
    private static final int TXT_PRI = UiTokens.TXT_PRIMARY;
    private static final int TXT_SEC = UiTokens.TXT_SECONDARY;
    private static final int TXT_MUTED = UiTokens.TXT_TERTIARY;
    private static final PathInterpolator EASE = new PathInterpolator(0.22f, 1f, 0.36f, 1f);

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences sp;
    private ProfileStore.Profile pendingExport = null;
    private boolean isVisible = false;
    private int activeTab = 0;

    private final View[] pages = new View[5];
    private final NavItem[] navItems = new NavItem[5];

    private TextView deviceSub, modBadge, cpuTitleTv, gpuTitleTv, gpuVal, gpuSub, cpuVal, tempVal, metaLine;
    private TurboGaugeView mainGauge;
    private UsageBarView mainCpuBar, mainGpuBar, guardRamBar, guardSwapBar;
    private TextView guardRamTv, guardSwapTv, guardCountTv;
    private Button overlayBtn;
    private LinearLayout homeSegWrap, profileList, gameList, floatList, guardSegWrap, guardList;
    private int guardFilter = 0; // 0 = Hogs, 1 = Running, 2 = Shielded
    private GuardEngine.Snapshot lastGuardSnap = null;

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (!isVisible) return;
            if (activeTab == 0) refreshTelemetry();
            ui.postDelayed(this, 2500);
        }
    };

    private static final class NavIconView extends View {
        private final int kind;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rf = new RectF();

        NavIconView(Activity ctx, int kind) {
            super(ctx);
            this.kind = kind;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(TXT_MUTED);
        }

        void setActive(boolean active) {
            p.setColor(active ? ACCENT : TXT_MUTED);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h);
            p.setStrokeWidth(s * 0.085f);
            float pad = s * 0.18f;
            float cx = w / 2f, cy = h / 2f;

            if (kind == 0) {
                // Home / gauge icon
                rf.set(cx - s * 0.32f, cy - s * 0.30f, cx + s * 0.32f, cy + s * 0.34f);
                c.drawArc(rf, 140f, 260f, false, p);
                c.drawLine(cx, cy + s * 0.02f, cx + s * 0.16f, cy - s * 0.14f, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy + s * 0.02f, s * 0.06f, p);
                p.setStyle(Paint.Style.STROKE);
            } else if (kind == 1) {
                // Games / minimalist controller outline
                rf.set(pad, cy - s * 0.20f, w - pad, cy + s * 0.24f);
                c.drawRoundRect(rf, s * 0.14f, s * 0.14f, p);
                c.drawLine(cx - s * 0.18f, cy + s * 0.02f, cx - s * 0.08f, cy + s * 0.02f, p);
                c.drawLine(cx - s * 0.13f, cy - s * 0.03f, cx - s * 0.13f, cy + s * 0.07f, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx + s * 0.15f, cy - s * 0.02f, s * 0.045f, p);
                c.drawCircle(cx + s * 0.10f, cy + s * 0.07f, s * 0.045f, p);
                p.setStyle(Paint.Style.STROKE);
            } else if (kind == 2) {
                // Guard / minimalist shield outline
                path.reset();
                path.moveTo(cx, cy - s * 0.30f);
                path.lineTo(cx + s * 0.26f, cy - s * 0.18f);
                path.lineTo(cx + s * 0.24f, cy + s * 0.06f);
                path.quadTo(cx + s * 0.18f, cy + s * 0.26f, cx, cy + s * 0.33f);
                path.quadTo(cx - s * 0.18f, cy + s * 0.26f, cx - s * 0.24f, cy + s * 0.06f);
                path.lineTo(cx - s * 0.26f, cy - s * 0.18f);
                path.close();
                c.drawPath(path, p);
            } else if (kind == 3) {
                // Profiles / sliders icon
                float y1 = cy - s * 0.20f, y2 = cy, y3 = cy + s * 0.20f;
                c.drawLine(pad, y1, w - pad, y1, p);
                c.drawLine(pad, y2, w - pad, y2, p);
                c.drawLine(pad, y3, w - pad, y3, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx - s * 0.12f, y1, s * 0.075f, p);
                c.drawCircle(cx + s * 0.14f, y2, s * 0.075f, p);
                c.drawCircle(cx - s * 0.04f, y3, s * 0.075f, p);
                p.setStyle(Paint.Style.STROKE);
            } else {
                // Fixes / display toggle icon
                rf.set(pad, cy - s * 0.24f, w - pad, cy + s * 0.24f);
                c.drawRoundRect(rf, s * 0.10f, s * 0.10f, p);
                c.drawLine(cx - s * 0.10f, cy, cx + s * 0.10f, cy, p);
                c.drawLine(cx, cy - s * 0.10f, cx, cy + s * 0.10f, p);
            }
        }
    }

    private static final class NavItem {
        final LinearLayout view;
        final FrameLayout pill;
        final NavIconView icon;
        final TextView label;
        NavItem(LinearLayout v, FrameLayout p, NavIconView i, TextView l) {
            view = v; pill = p; icon = i; label = l;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sp = getSharedPreferences(ProfileStore.PREFS, MODE_PRIVATE);
        buildUi();
        selectTab(0, false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        isVisible = true;
        updateOverlayBtn();
        rebuildHomeSegment();
        rebuildProfiles();
        rebuildGames();
        rebuildFloatingApps();
        refreshTelemetry();
        ui.postDelayed(poll, 2500);
    }

    @Override
    protected void onPause() {
        isVisible = false;
        ui.removeCallbacks(poll);
        super.onPause();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable boxBg(int fill, int radiusDp, int stroke) {
        return UiTokens.shape(this, fill, radiusDp, stroke);
    }

    private LinearLayout card(LinearLayout parent, String titleText) {
        if (titleText != null) {
            TextView t = new TextView(this);
            t.setText(titleText.toUpperCase(Locale.US));
            t.setTextColor(TXT_MUTED);
            t.setTextSize(UiTokens.TYPE_LABEL);
            UiTokens.applyMedium(t);
            t.setLetterSpacing(0.08f);
            t.setPadding(dp(4), dp(4), dp(4), dp(6));
            parent.addView(t);
        }

        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(UiTokens.shape(this, BG_CARD, UiTokens.R_SECTION, BORDER_HAIR));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(16));
        parent.addView(c, lp);
        return c;
    }

    private LinearLayout flatListCard(LinearLayout parent, String titleText) {
        if (titleText != null) {
            TextView t = new TextView(this);
            t.setText(titleText.toUpperCase(Locale.US));
            t.setTextColor(TXT_MUTED);
            t.setTextSize(UiTokens.TYPE_LABEL);
            UiTokens.applyMedium(t);
            t.setLetterSpacing(0.08f);
            t.setPadding(dp(4), dp(4), dp(4), dp(6));
            parent.addView(t);
        }

        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(4), dp(16), dp(4));
        c.setBackground(UiTokens.shape(this, BG_CARD, UiTokens.R_SECTION, BORDER_HAIR));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(16));
        parent.addView(c, lp);
        return c;
    }

    private void addRowDivider(LinearLayout parent) {
        View d = UiTokens.divider(this, 0);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(getResources().getDisplayMetrics().density * 0.75f)));
        parent.addView(d, dlp);
    }

    private Button styledBtn(String label, int bg, int fg, int stroke) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(UiTokens.TYPE_BODY);
        b.setTextColor(fg);
        UiTokens.applyBold(b);
        int rip = (bg == ACCENT) ? UiTokens.RIPPLE_DARK : UiTokens.RIPPLE_LIGHT;
        b.setBackground(UiTokens.ripple(this, bg, UiTokens.R_CONTROL, stroke, rip));
        b.setMinimumHeight(dp(UiTokens.TOUCH_MIN));
        b.setMinHeight(dp(UiTokens.TOUCH_MIN));
        b.setPadding(dp(14), dp(6), dp(14), dp(6));
        return b;
    }

    private Button styledSmallBtn(String label, int bg, int fg, int stroke) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(UiTokens.TYPE_LABEL);
        b.setTextColor(fg);
        UiTokens.applyBold(b);
        int rip = (bg == ACCENT) ? UiTokens.RIPPLE_DARK : UiTokens.RIPPLE_LIGHT;
        b.setBackground(UiTokens.ripple(this, bg, UiTokens.R_INNER, stroke, rip));
        b.setMinimumHeight(dp(36));
        b.setMinHeight(dp(36));
        b.setMinimumWidth(dp(52));
        b.setMinWidth(dp(52));
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        return b;
    }

    private ScrollView makePageScroll(LinearLayout[] outRoot) {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(8), dp(16), dp(24));
        sv.addView(root);
        outRoot[0] = root;
        return sv;
    }

    private final class SwipePagerLayout extends FrameLayout {
        private float downX, downY;
        private boolean intercepted = false;
        private final float swipeThreshold;

        SwipePagerLayout(Activity ctx) {
            super(ctx);
            swipeThreshold = dp(52);
        }

        private boolean isInsideSeekBar(View v, float rawX, float rawY) {
            if (v instanceof SeekBar) {
                int[] loc = new int[2];
                v.getLocationOnScreen(loc);
                return rawX >= loc[0] - dp(12) && rawX <= loc[0] + v.getWidth() + dp(12)
                        && rawY >= loc[1] - dp(16) && rawY <= loc[1] + v.getHeight() + dp(16);
            }
            if (v instanceof ViewGroup && v.getVisibility() == View.VISIBLE) {
                ViewGroup vg = (ViewGroup) v;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    if (isInsideSeekBar(vg.getChildAt(i), rawX, rawY)) return true;
                }
            }
            return false;
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getRawX();
                    downY = ev.getRawY();
                    intercepted = false;
                    break;
                case MotionEvent.ACTION_MOVE: {
                    if (isInsideSeekBar(this, ev.getRawX(), ev.getRawY())) return false;
                    float dx = Math.abs(ev.getRawX() - downX);
                    float dy = Math.abs(ev.getRawY() - downY);
                    if (dx > dp(24) && dx > dy * 1.6f) {
                        intercepted = true;
                        return true;
                    }
                    break;
                }
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (ev.getActionMasked() == MotionEvent.ACTION_UP || ev.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                if (intercepted) {
                    float dx = ev.getRawX() - downX;
                    if (dx < -swipeThreshold && activeTab < 4) {
                        selectTab(activeTab + 1, true);
                    } else if (dx > swipeThreshold && activeTab > 0) {
                        selectTab(activeTab - 1, true);
                    }
                    intercepted = false;
                    return true;
                }
            }
            return intercepted || super.onTouchEvent(ev);
        }
    }

    private void buildUi() {
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(BG_BASE);

        // Minimal persistent top header (safe-area inset aware)
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(dp(16), dp(14), dp(16), dp(10));
        hdr.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            v.setPadding(dp(16), Math.max(dp(14), top + dp(8)), dp(16), dp(10));
            return insets;
        });

        LinearLayout hLeft = new LinearLayout(this);
        hLeft.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("Agate Turbo");
        title.setTextColor(TXT_PRI);
        title.setTextSize(UiTokens.TYPE_DISPLAY);
        UiTokens.applyBold(title);
        title.setLetterSpacing(-0.02f);
        deviceSub = new TextView(this);
        deviceSub.setText(Build.MODEL + " · " + Build.DEVICE);
        deviceSub.setTextColor(TXT_MUTED);
        deviceSub.setTextSize(UiTokens.TYPE_LABEL);
        UiTokens.applyRegular(deviceSub);
        hLeft.addView(title);
        hLeft.addView(deviceSub);
        hdr.addView(hLeft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        modBadge = new TextView(this);
        modBadge.setText("Checking");
        modBadge.setTextSize(UiTokens.TYPE_LABEL);
        UiTokens.applyBold(modBadge);
        modBadge.setTextColor(UiTokens.OK);
        modBadge.setPadding(dp(10), dp(6), dp(10), dp(6));
        modBadge.setBackground(UiTokens.ripple(this, UiTokens.OK_TINT, UiTokens.R_PILL, UiTokens.OK_STROKE, UiTokens.RIPPLE_LIGHT));
        modBadge.setOnClickListener(v -> {
            Intent ksu = getPackageManager().getLaunchIntentForPackage("com.rifsxd.ksunext");
            if (ksu != null) {
                ksu.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(ksu);
            } else {
                toast("Open KernelSU-Next → Superuser → enable Agate Turbo");
            }
        });
        hdr.addView(modBadge);
        shell.addView(hdr);

        // Content container (4 minimalist tab pages with swipe-left/right switching)
        SwipePagerLayout content = new SwipePagerLayout(this);
        LinearLayout[] pHolder = new LinearLayout[1];

        // === TAB 0: HOME ===
        pages[0] = makePageScroll(pHolder);
        buildHomePage(pHolder[0]);
        content.addView(pages[0]);

        // === TAB 1: GAMES ===
        pages[1] = makePageScroll(pHolder);
        buildGamesPage(pHolder[0]);
        content.addView(pages[1]);

        // === TAB 2: GUARD (ProcessGuard integrated) ===
        pages[2] = makePageScroll(pHolder);
        buildGuardPage(pHolder[0]);
        content.addView(pages[2]);

        // === TAB 3: PROFILES ===
        pages[3] = makePageScroll(pHolder);
        buildProfilesPage(pHolder[0]);
        content.addView(pages[3]);

        // === TAB 4: FIXES ===
        pages[4] = makePageScroll(pHolder);
        buildFixesPage(pHolder[0]);
        content.addView(pages[4]);

        shell.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Hairline divider + thumb-zone bottom navigation bar
        View divider = new View(this);
        divider.setBackgroundColor(BORDER_HAIR);
        shell.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        LinearLayout navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setBackgroundColor(UiTokens.BG_NAV);
        navBar.setPadding(dp(4), dp(8), dp(4), dp(12));
        navBar.setOnApplyWindowInsetsListener((v, insets) -> {
            int bot = insets.getSystemWindowInsetBottom();
            v.setPadding(dp(4), dp(8), dp(4), Math.max(dp(12), bot + dp(6)));
            return insets;
        });

        String[] labels = {"Home", "Games", "Guard", "Profiles", "Fixes"};
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setPadding(dp(2), dp(2), dp(2), dp(2));
            item.setMinimumHeight(dp(UiTokens.TOUCH_MIN));
            item.setBackground(UiTokens.rippleBorderless(this, UiTokens.R_CONTROL));

            FrameLayout pill = new FrameLayout(this);
            NavIconView icon = new NavIconView(this, i);
            pill.addView(icon, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(48), dp(28));
            item.addView(pill, plp);

            TextView lbl = new TextView(this);
            lbl.setText(labels[i]);
            lbl.setTextSize(UiTokens.TYPE_LABEL);
            lbl.setGravity(Gravity.CENTER_HORIZONTAL);
            lbl.setPadding(0, dp(3), 0, 0);
            item.addView(lbl, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            item.setOnClickListener(v -> selectTab(idx, true));
            navItems[i] = new NavItem(item, pill, icon, lbl);
            navBar.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        shell.addView(navBar);

        setContentView(shell);
    }

    private void buildHomePage(LinearLayout root) {
        // Minimalist Telemetry Hero Card
        LinearLayout monCard = card(root, null);
        LinearLayout heroRow = new LinearLayout(this);
        heroRow.setOrientation(LinearLayout.HORIZONTAL);
        heroRow.setGravity(Gravity.CENTER_VERTICAL);
        heroRow.setPadding(0, dp(4), 0, dp(8));

        LinearLayout.LayoutParams fullCenter = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);

        // Left: Body (Game Turbo default) or CPU die
        LinearLayout lCol = new LinearLayout(this);
        lCol.setOrientation(LinearLayout.VERTICAL);
        cpuTitleTv = new TextView(this);
        cpuTitleTv.setText(ProfileStore.useBodyTemp(this) ? "BODY" : "CPU");
        cpuTitleTv.setGravity(Gravity.CENTER_HORIZONTAL);
        cpuTitleTv.setTextSize(UiTokens.TYPE_LABEL);
        UiTokens.applyMedium(cpuTitleTv);
        cpuTitleTv.setLetterSpacing(0.08f);
        cpuTitleTv.setTextColor(TXT_MUTED);
        cpuVal = new TextView(this);
        cpuVal.setText("--°C");
        cpuVal.setGravity(Gravity.CENTER_HORIZONTAL);
        cpuVal.setTextSize(UiTokens.TYPE_DISPLAY);
        cpuVal.setTextColor(TXT_PRI);
        UiTokens.applyTabular(cpuVal, true);
        cpuVal.setBackground(UiTokens.rippleBorderless(this, UiTokens.R_INNER));
        cpuVal.setPadding(dp(4), dp(2), dp(4), dp(2));
        mainCpuBar = new UsageBarView(this, ACCENT, ACCENT);
        tempVal = new TextView(this);
        tempVal.setText("--%");
        tempVal.setGravity(Gravity.CENTER_HORIZONTAL);
        tempVal.setTextSize(UiTokens.TYPE_LABEL);
        tempVal.setTextColor(TXT_SEC);
        UiTokens.applyTabular(tempVal, false);
        lCol.addView(cpuTitleTv, fullCenter);
        lCol.addView(cpuVal, new LinearLayout.LayoutParams(fullCenter));
        LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(dp(56), dp(3));
        mbLp.gravity = Gravity.CENTER_HORIZONTAL;
        mbLp.setMargins(0, dp(6), 0, dp(5));
        lCol.addView(mainCpuBar, mbLp);
        lCol.addView(tempVal, new LinearLayout.LayoutParams(fullCenter));
        heroRow.addView(lCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Center: Minimalist hairline arc
        mainGauge = new TurboGaugeView(this);
        mainGauge.setTelemetry(0, 120);
        heroRow.addView(mainGauge, new LinearLayout.LayoutParams(dp(120), dp(120)));

        // Right: Battery (Body mode default) or AP / GPU (Chip mode)
        LinearLayout rCol = new LinearLayout(this);
        rCol.setOrientation(LinearLayout.VERTICAL);
        gpuTitleTv = new TextView(this);
        gpuTitleTv.setText(ProfileStore.useBodyTemp(this) ? "BATTERY" : "AP / GPU");
        gpuTitleTv.setGravity(Gravity.CENTER_HORIZONTAL);
        gpuTitleTv.setTextSize(UiTokens.TYPE_LABEL);
        UiTokens.applyMedium(gpuTitleTv);
        gpuTitleTv.setLetterSpacing(0.08f);
        gpuTitleTv.setTextColor(TXT_MUTED);
        gpuVal = new TextView(this);
        gpuVal.setText("--°C");
        gpuVal.setGravity(Gravity.CENTER_HORIZONTAL);
        gpuVal.setTextSize(UiTokens.TYPE_DISPLAY);
        gpuVal.setTextColor(TXT_PRI);
        UiTokens.applyTabular(gpuVal, true);
        gpuVal.setBackground(UiTokens.rippleBorderless(this, UiTokens.R_INNER));
        gpuVal.setPadding(dp(4), dp(2), dp(4), dp(2));
        View.OnClickListener flipUnit = v -> {
            boolean nf = !ProfileStore.useFahrenheit(MainActivity.this);
            ProfileStore.setUseFahrenheit(MainActivity.this, nf);
            refreshTelemetry();
            toast(nf ? "Temperature unit: °F" : "Temperature unit: °C");
        };
        cpuVal.setOnClickListener(flipUnit);
        gpuVal.setOnClickListener(flipUnit);
        mainGpuBar = new UsageBarView(this, ACCENT, ACCENT);
        gpuSub = new TextView(this);
        gpuSub.setText("--%");
        gpuSub.setGravity(Gravity.CENTER_HORIZONTAL);
        gpuSub.setTextSize(UiTokens.TYPE_LABEL);
        gpuSub.setTextColor(TXT_SEC);
        UiTokens.applyTabular(gpuSub, false);
        rCol.addView(gpuTitleTv, new LinearLayout.LayoutParams(fullCenter));
        rCol.addView(gpuVal, new LinearLayout.LayoutParams(fullCenter));
        LinearLayout.LayoutParams mbLp2 = new LinearLayout.LayoutParams(dp(56), dp(3));
        mbLp2.gravity = Gravity.CENTER_HORIZONTAL;
        mbLp2.setMargins(0, dp(6), 0, dp(4));
        rCol.addView(mainGpuBar, mbLp2);
        rCol.addView(gpuSub, new LinearLayout.LayoutParams(fullCenter));
        heroRow.addView(rCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        monCard.addView(heroRow);

        metaLine = new TextView(this);
        metaLine.setText(ProfileStore.useBodyTemp(this)
                ? "RAM --%  ·  -- MHz  ·  CPU --°C"
                : "RAM --%  ·  -- MHz  ·  BAT --°C");
        metaLine.setGravity(Gravity.CENTER_HORIZONTAL);
        metaLine.setTextSize(UiTokens.TYPE_LABEL);
        metaLine.setTextColor(TXT_MUTED);
        UiTokens.applyTabular(metaLine, false);
        metaLine.setPadding(0, dp(8), 0, dp(2));
        monCard.addView(metaLine);

        // Quick Profile Switcher (flat inset well, no redundant border)
        LinearLayout profQuick = card(root, "Performance Mode");
        homeSegWrap = new LinearLayout(this);
        homeSegWrap.setOrientation(LinearLayout.HORIZONTAL);
        homeSegWrap.setPadding(dp(3), dp(3), dp(3), dp(3));
        homeSegWrap.setBackground(boxBg(UiTokens.BG_SURFACE_ALT, UiTokens.R_CONTROL, 0));
        profQuick.addView(homeSegWrap);

        // Primary Sidebar Controls
        overlayBtn = styledBtn("Start Sidebar Service", ACCENT, BG_BASE, 0);
        LinearLayout.LayoutParams obLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        obLp.setMargins(0, 0, 0, dp(10));
        overlayBtn.setOnClickListener(v -> toggleOverlay());
        root.addView(overlayBtn, obLp);

        LinearLayout actRow = new LinearLayout(this);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(0, dp(UiTokens.TOUCH_MIN), 1f);
        alp.setMargins(0, 0, dp(4), 0);
        LinearLayout.LayoutParams alpR = new LinearLayout.LayoutParams(0, dp(UiTokens.TOUCH_MIN), 1f);
        alpR.setMargins(dp(4), 0, 0, 0);
        Button previewBtn = styledBtn("Preview Sidebar", UiTokens.BG_SURFACE, TXT_PRI, BORDER_HAIR);
        previewBtn.setOnClickListener(v -> previewSidebar());
        Button boostBtn = styledBtn("Smart Boost", UiTokens.ACCENT_TINT, ACCENT, UiTokens.ACCENT_STROKE);
        boostBtn.setOnClickListener(v -> RootShell.EXEC.execute(() -> {
            GuardEngine.CleanResult res = GuardEngine.cleanUnnecessaryRam(MainActivity.this, "");
            ui.post(() -> {
                toast(res.rootOk
                        ? ("Freed " + res.freedMb + " MB · stopped " + res.stoppedCount + " apps")
                        : "Grant root in KernelSU-Next");
                refreshTelemetry();
            });
        }));
        actRow.addView(previewBtn, alp);
        actRow.addView(boostBtn, alpR);
        root.addView(actRow);
    }

    private void buildGamesPage(LinearLayout root) {
        LinearLayout gameCard = flatListCard(root, "Game Library");
        gameList = new LinearLayout(this);
        gameList.setOrientation(LinearLayout.VERTICAL);
        gameCard.addView(gameList);

        Button addGameBtn = styledBtn("Manage Games", UiTokens.BG_SURFACE, ACCENT, BORDER_HAIR);
        LinearLayout.LayoutParams agLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(UiTokens.TOUCH_MIN));
        agLp.setMargins(0, dp(-8), 0, dp(18));
        addGameBtn.setOnClickListener(v -> showPackagePicker(0));
        root.addView(addGameBtn, agLp);

        LinearLayout floatCard = card(root, "Floating Quick-Apps");
        TextView fDesc = new TextView(this);
        fDesc.setText("Opens in a tall portrait freeform window inside landscape games.");
        fDesc.setTextSize(UiTokens.TYPE_BODY);
        fDesc.setTextColor(TXT_MUTED);
        UiTokens.applyRegular(fDesc);
        fDesc.setPadding(0, 0, 0, dp(10));
        floatCard.addView(fDesc);

        floatList = new LinearLayout(this);
        floatList.setOrientation(LinearLayout.VERTICAL);
        floatCard.addView(floatList);

        Button addFloatBtn = styledBtn("Manage Floating Apps", UiTokens.BG_SURFACE, ACCENT, BORDER_HAIR);
        addFloatBtn.setOnClickListener(v -> showPackagePicker(2));
        root.addView(addFloatBtn, new LinearLayout.LayoutParams(agLp));
    }

    private void buildGuardPage(LinearLayout root) {
        LinearLayout memCard = card(root, "Memory Guard");
        LinearLayout rHdr = new LinearLayout(this);
        rHdr.setOrientation(LinearLayout.HORIZONTAL);
        TextView rLbl = new TextView(this);
        rLbl.setText("RAM");
        rLbl.setTextSize(UiTokens.TYPE_LABEL);
        UiTokens.applyMedium(rLbl);
        rLbl.setTextColor(TXT_MUTED);
        guardRamTv = new TextView(this);
        guardRamTv.setText("-- / -- GB");
        guardRamTv.setTextSize(UiTokens.TYPE_BODY);
        guardRamTv.setTextColor(TXT_PRI);
        UiTokens.applyTabular(guardRamTv, true);
        rHdr.addView(rLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rHdr.addView(guardRamTv);
        memCard.addView(rHdr);

        guardRamBar = new UsageBarView(this, ACCENT, ACCENT);
        LinearLayout.LayoutParams blp1 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4));
        blp1.setMargins(0, dp(6), 0, dp(12));
        memCard.addView(guardRamBar, blp1);

        LinearLayout sHdr = new LinearLayout(this);
        sHdr.setOrientation(LinearLayout.HORIZONTAL);
        TextView sLbl = new TextView(this);
        sLbl.setText("SWAP");
        sLbl.setTextSize(UiTokens.TYPE_LABEL);
        UiTokens.applyMedium(sLbl);
        sLbl.setTextColor(TXT_MUTED);
        guardSwapTv = new TextView(this);
        guardSwapTv.setText("-- / -- GB");
        guardSwapTv.setTextSize(UiTokens.TYPE_LABEL);
        guardSwapTv.setTextColor(TXT_SEC);
        UiTokens.applyTabular(guardSwapTv, false);
        sHdr.addView(sLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sHdr.addView(guardSwapTv);
        memCard.addView(sHdr);

        guardSwapBar = new UsageBarView(this, TXT_MUTED, TXT_MUTED);
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4));
        blp2.setMargins(0, dp(6), 0, dp(14));
        memCard.addView(guardSwapBar, blp2);

        LinearLayout gBtns = new LinearLayout(this);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(0, dp(UiTokens.TOUCH_MIN), 1f);
        glp.setMargins(0, 0, dp(4), 0);
        LinearLayout.LayoutParams glpR = new LinearLayout.LayoutParams(0, dp(UiTokens.TOUCH_MIN), 1f);
        glpR.setMargins(dp(4), 0, 0, 0);
        Button scanBtn = styledBtn("Refresh", UiTokens.BG_SURFACE_ALT, TXT_PRI, 0);
        Button cleanBtn = styledBtn("Clean RAM", ACCENT, BG_BASE, 0);
        scanBtn.setOnClickListener(v -> refreshGuard());
        cleanBtn.setOnClickListener(v -> RootShell.EXEC.execute(() -> {
            GuardEngine.CleanResult res = GuardEngine.cleanUnnecessaryRam(MainActivity.this, "");
            ui.post(() -> {
                toast(res.rootOk
                        ? ("Freed " + res.freedMb + " MB · stopped " + res.stoppedCount + " apps")
                        : "Grant root in KernelSU-Next");
                refreshGuard();
            });
        }));
        gBtns.addView(scanBtn, glp);
        gBtns.addView(cleanBtn, glpR);
        memCard.addView(gBtns);

        LinearLayout lHdr = new LinearLayout(this);
        lHdr.setOrientation(LinearLayout.HORIZONTAL);
        lHdr.setGravity(Gravity.CENTER_VERTICAL);
        lHdr.setPadding(dp(4), dp(4), dp(4), dp(6));
        TextView lt = new TextView(this);
        lt.setText("PROCESSES");
        lt.setTextColor(TXT_MUTED);
        lt.setTextSize(UiTokens.TYPE_LABEL);
        UiTokens.applyMedium(lt);
        lt.setLetterSpacing(0.08f);
        guardCountTv = new TextView(this);
        guardCountTv.setText("");
        guardCountTv.setTextSize(UiTokens.TYPE_LABEL);
        guardCountTv.setTextColor(TXT_MUTED);
        UiTokens.applyTabular(guardCountTv, false);
        lHdr.addView(lt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        lHdr.addView(guardCountTv);
        root.addView(lHdr);

        LinearLayout listCard = flatListCard(root, null);
        guardSegWrap = new LinearLayout(this);
        guardSegWrap.setOrientation(LinearLayout.HORIZONTAL);
        guardSegWrap.setPadding(dp(3), dp(3), dp(3), dp(3));
        guardSegWrap.setBackground(boxBg(UiTokens.BG_SURFACE_ALT, UiTokens.R_CONTROL, 0));
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        segLp.setMargins(0, dp(10), 0, dp(6));
        listCard.addView(guardSegWrap, segLp);
        rebuildGuardSegment();

        guardList = new LinearLayout(this);
        guardList.setOrientation(LinearLayout.VERTICAL);
        listCard.addView(guardList);

        TextView note = new TextView(this);
        note.setText("Core Android, Launcher, Games, and Floating Apps stay protected automatically. Shield any app to keep it alive.");
        note.setTextSize(UiTokens.TYPE_LABEL);
        note.setTextColor(TXT_MUTED);
        UiTokens.applyRegular(note);
        note.setPadding(dp(4), 0, dp(4), 0);
        root.addView(note);
    }

    private void rebuildGuardSegment() {
        if (guardSegWrap == null) return;
        guardSegWrap.removeAllViews();
        String[] tabs = {"Hogs", "Running", "Shielded"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            boolean act = (guardFilter == i);
            Button b = new Button(this);
            b.setText(tabs[i]);
            b.setAllCaps(false);
            b.setTextSize(UiTokens.TYPE_BODY);
            if (act) UiTokens.applyBold(b); else UiTokens.applyMedium(b);
            b.setTextColor(act ? BG_BASE : TXT_SEC);
            b.setBackground(act
                    ? UiTokens.ripple(this, ACCENT, UiTokens.R_INNER, 0, UiTokens.RIPPLE_DARK)
                    : UiTokens.rippleBorderless(this, UiTokens.R_INNER));
            b.setMinHeight(dp(38));
            b.setMinimumHeight(dp(38));
            b.setPadding(0, 0, 0, 0);
            b.setOnClickListener(v -> {
                guardFilter = idx;
                rebuildGuardSegment();
                renderGuardList();
            });
            guardSegWrap.addView(b, new LinearLayout.LayoutParams(0, dp(38), 1f));
        }
    }

    private void refreshGuard() {
        if (guardCountTv != null) guardCountTv.setText("Scanning…");
        RootShell.EXEC.execute(() -> {
            GuardEngine.Snapshot s = GuardEngine.scan(MainActivity.this);
            ui.post(() -> {
                lastGuardSnap = s;
                if (!s.rootOk) {
                    if (guardCountTv != null) guardCountTv.setText("Need root");
                    return;
                }
                int usedRam = Math.max(0, s.memTotalMb - s.memAvailMb);
                int ramPct = s.memTotalMb > 0 ? Math.round((usedRam * 100f) / s.memTotalMb) : 0;
                guardRamTv.setText(String.format(Locale.US, "%.1f / %.1f GB (%d%%)", usedRam / 1024f, s.memTotalMb / 1024f, ramPct));
                guardRamBar.setPercent(ramPct);
                guardRamBar.setAccentColor(ramPct >= 88 ? UiTokens.DANGER : (ramPct >= 78 ? UiTokens.WARN : ACCENT));

                int usedSwap = Math.max(0, s.swapTotalMb - s.swapFreeMb);
                int swapPct = s.swapTotalMb > 0 ? Math.round((usedSwap * 100f) / s.swapTotalMb) : 0;
                guardSwapTv.setText(String.format(Locale.US, "%.1f / %.1f GB (%d%%)", usedSwap / 1024f, s.swapTotalMb / 1024f, swapPct));
                guardSwapBar.setPercent(swapPct);

                renderGuardList();
            });
        });
    }

    private void renderGuardList() {
        if (guardList == null) return;
        guardList.removeAllViews();
        if (lastGuardSnap == null) {
            TextView tv = new TextView(this);
            tv.setText("Tap Refresh to scan running apps.");
            tv.setTextColor(TXT_MUTED);
            tv.setTextSize(UiTokens.TYPE_BODY);
            tv.setPadding(0, dp(12), 0, dp(12));
            guardList.addView(tv);
            return;
        }
        List<GuardEngine.AppProc> items = guardFilter == 0 ? lastGuardSnap.hogs
                : (guardFilter == 1 ? lastGuardSnap.running : lastGuardSnap.shielded);
        guardCountTv.setText(items.size() + " apps");
        if (items.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(guardFilter == 0 ? "No heavy background hogs right now."
                    : (guardFilter == 2 ? "No shielded apps yet." : "No user apps running."));
            empty.setTextColor(TXT_MUTED);
            empty.setTextSize(UiTokens.TYPE_BODY);
            empty.setPadding(0, dp(12), 0, dp(12));
            guardList.addView(empty);
            return;
        }
        int limit = Math.min(items.size(), 25);
        for (int i = 0; i < limit; i++) {
            GuardEngine.AppProc ap = items.get(i);
            if (i > 0) addRowDivider(guardList);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(10), 0, dp(10));
            row.setMinimumHeight(dp(56));

            if (ap.icon != null) {
                ImageView iv = new ImageView(this);
                iv.setImageDrawable(ap.icon);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(32), dp(32));
                ilp.setMargins(0, 0, dp(12), 0);
                row.addView(iv, ilp);
            }

            LinearLayout txt = new LinearLayout(this);
            txt.setOrientation(LinearLayout.VERTICAL);
            TextView nm = new TextView(this);
            nm.setText(ap.label);
            nm.setTextColor(TXT_PRI);
            nm.setTextSize(UiTokens.TYPE_TITLE);
            UiTokens.applyMedium(nm);
            nm.setSingleLine(true);
            TextView sub = new TextView(this);
            String st = ap.rssMb > 0
                    ? String.format(Locale.US, "%d MB  ·  %.0f%% CPU", ap.rssMb, ap.cpuPct)
                    : (ap.reason.isEmpty() ? "Stopped" : ap.reason);
            sub.setText(ap.isGame ? (st + "  ·  Game") : st);
            sub.setTextColor(ap.isHog ? UiTokens.WARN : TXT_MUTED);
            sub.setTextSize(UiTokens.TYPE_LABEL);
            UiTokens.applyTabular(sub, false);
            txt.addView(nm);
            txt.addView(sub);
            row.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (!ap.isGame) {
                Button shBtn = styledSmallBtn(ap.shielded ? "Safe" : "Shield",
                        ap.shielded ? UiTokens.OK_TINT : UiTokens.BG_SURFACE_ALT,
                        ap.shielded ? UiTokens.OK : TXT_SEC, 0);
                shBtn.setOnClickListener(v -> {
                    GuardEngine.toggleShielded(MainActivity.this, ap.pkg);
                    refreshGuard();
                });
                row.addView(shBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
            }

            if (ap.rssMb > 0 && !ap.shielded) {
                Button stopBtn = styledSmallBtn("Stop", UiTokens.DANGER_TINT, UiTokens.DANGER_TXT, 0);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
                slp.setMargins(dp(6), 0, 0, 0);
                stopBtn.setOnClickListener(v -> RootShell.EXEC.execute(() -> {
                    boolean ok = GuardEngine.stopApp(ap.pkg);
                    ui.post(() -> {
                        toast(ok ? ("Stopped " + ap.label) : "Failed");
                        refreshGuard();
                    });
                }));
                row.addView(stopBtn, slp);
            }

            guardList.addView(row);
        }
    }

    private void buildProfilesPage(LinearLayout root) {
        LinearLayout profCard = flatListCard(root, "Profiles");
        profileList = new LinearLayout(this);
        profileList.setOrientation(LinearLayout.VERTICAL);
        profCard.addView(profileList);

        LinearLayout ioRow = new LinearLayout(this);
        ioRow.setPadding(0, 0, 0, dp(12));
        LinearLayout.LayoutParams iolp = new LinearLayout.LayoutParams(0, dp(UiTokens.TOUCH_MIN), 1f);
        iolp.setMargins(0, 0, dp(4), 0);
        LinearLayout.LayoutParams iolpR = new LinearLayout.LayoutParams(0, dp(UiTokens.TOUCH_MIN), 1f);
        iolpR.setMargins(dp(4), 0, 0, 0);
        Button importBtn = styledBtn("Import JSON", UiTokens.BG_SURFACE, TXT_PRI, BORDER_HAIR);
        Button exportBtn = styledBtn("Export Active", UiTokens.BG_SURFACE, TXT_PRI, BORDER_HAIR);
        importBtn.setOnClickListener(v -> startImportJson());
        exportBtn.setOnClickListener(v -> startExportActive());
        ioRow.addView(importBtn, iolp);
        ioRow.addView(exportBtn, iolpR);
        root.addView(ioRow);

        TextView pNote = new TextView(this);
        pNote.setText("Exported JSON profiles work on any rooted Android phone. Missing sysfs nodes are skipped safely.");
        pNote.setTextSize(UiTokens.TYPE_LABEL);
        pNote.setTextColor(TXT_MUTED);
        UiTokens.applyRegular(pNote);
        pNote.setPadding(dp(4), 0, dp(4), 0);
        root.addView(pNote);
    }

    private void buildFixesPage(LinearLayout root) {
        // Sidebar behavior card
        LinearLayout behCard = card(root, "Sidebar Behavior");
        LinearLayout gOnlyRow = new LinearLayout(this);
        gOnlyRow.setOrientation(LinearLayout.HORIZONTAL);
        gOnlyRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout gOnlyTxt = new LinearLayout(this);
        gOnlyTxt.setOrientation(LinearLayout.VERTICAL);
        TextView gOnlyTitle = new TextView(this);
        gOnlyTitle.setText("Only show edge bar while gaming");
        gOnlyTitle.setTextColor(TXT_PRI);
        gOnlyTitle.setTextSize(UiTokens.TYPE_TITLE);
        UiTokens.applyMedium(gOnlyTitle);
        TextView gOnlyDesc = new TextView(this);
        gOnlyDesc.setText("Auto-appears inside games in your library");
        gOnlyDesc.setTextColor(TXT_MUTED);
        gOnlyDesc.setTextSize(UiTokens.TYPE_LABEL);
        UiTokens.applyRegular(gOnlyDesc);
        gOnlyTxt.addView(gOnlyTitle);
        gOnlyTxt.addView(gOnlyDesc);
        gOnlyRow.addView(gOnlyTxt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch gOnlySw = new Switch(this);
        gOnlySw.setChecked(ProfileStore.isGameOnlyMode(this));
        gOnlySw.setTrackTintList(android.content.res.ColorStateList.valueOf(UiTokens.ACCENT_TINT));
        gOnlySw.setThumbTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        gOnlySw.setOnCheckedChangeListener((bv, isChk) -> {
            ProfileStore.setGameOnlyMode(this, isChk);
            if (OverlayService.isRunning()) {
                startForegroundService(new Intent(this, OverlayService.class).setAction(OverlayService.ACTION_REFRESH));
            }
            toast(isChk ? "Edge bar: games only" : "Edge bar: always visible");
        });
        gOnlyRow.addView(gOnlySw);
        behCard.addView(gOnlyRow);

        Button pinBtn = styledBtn("Pin Shortcut to Home Screen", UiTokens.BG_SURFACE_ALT, TXT_PRI, 0);
        LinearLayout.LayoutParams pinLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(UiTokens.TOUCH_MIN));
        pinLp.setMargins(0, dp(12), 0, 0);
        pinBtn.setOnClickListener(v -> pinToHome());
        behCard.addView(pinBtn, pinLp);

        // Temperature Card (Sensor mode + Celsius / Fahrenheit)
        LinearLayout unitCard = card(root, "Temperature");

        TextView modeLbl = new TextView(this);
        modeLbl.setText("SENSOR SOURCE");
        modeLbl.setTextSize(UiTokens.TYPE_LABEL);
        UiTokens.applyMedium(modeLbl);
        modeLbl.setLetterSpacing(0.08f);
        modeLbl.setTextColor(TXT_MUTED);
        modeLbl.setPadding(0, 0, 0, dp(6));
        unitCard.addView(modeLbl);

        LinearLayout modeSeg = new LinearLayout(this);
        modeSeg.setOrientation(LinearLayout.HORIZONTAL);
        modeSeg.setPadding(dp(3), dp(3), dp(3), dp(3));
        modeSeg.setBackground(boxBg(UiTokens.BG_SURFACE_ALT, UiTokens.R_CONTROL, 0));
        LinearLayout.LayoutParams msLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        msLp.setMargins(0, 0, 0, dp(12));
        Button bodyBtn = new Button(this);
        Button chipBtn = new Button(this);
        TextView unitNote = new TextView(this);
        Runnable paintMode = () -> {
            boolean useBody = ProfileStore.useBodyTemp(MainActivity.this);
            bodyBtn.setText("Body (Game Turbo)");
            bodyBtn.setAllCaps(false);
            bodyBtn.setTextSize(UiTokens.TYPE_BODY);
            if (useBody) UiTokens.applyBold(bodyBtn); else UiTokens.applyMedium(bodyBtn);
            bodyBtn.setTextColor(useBody ? BG_BASE : TXT_SEC);
            bodyBtn.setBackground(useBody
                    ? UiTokens.ripple(MainActivity.this, ACCENT, UiTokens.R_INNER, 0, UiTokens.RIPPLE_DARK)
                    : UiTokens.rippleBorderless(MainActivity.this, UiTokens.R_INNER));
            bodyBtn.setMinHeight(dp(40)); bodyBtn.setMinimumHeight(dp(40));
            bodyBtn.setPadding(dp(4), 0, dp(4), 0);

            chipBtn.setText("Chip (Raw Die)");
            chipBtn.setAllCaps(false);
            chipBtn.setTextSize(UiTokens.TYPE_BODY);
            if (!useBody) UiTokens.applyBold(chipBtn); else UiTokens.applyMedium(chipBtn);
            chipBtn.setTextColor(!useBody ? BG_BASE : TXT_SEC);
            chipBtn.setBackground(!useBody
                    ? UiTokens.ripple(MainActivity.this, ACCENT, UiTokens.R_INNER, 0, UiTokens.RIPPLE_DARK)
                    : UiTokens.rippleBorderless(MainActivity.this, UiTokens.R_INNER));
            chipBtn.setMinHeight(dp(40)); chipBtn.setMinimumHeight(dp(40));
            chipBtn.setPadding(dp(4), 0, dp(4), 0);

            unitNote.setText(useBody
                    ? "Reads board_sensor_temp and battery to match what your hand feels. Raw CPU die stays on the info line."
                    : "Shows raw silicon junction temps (mtktscpu and mtktsAP). Bursts read higher than surface warmth.");
        };
        bodyBtn.setOnClickListener(v -> {
            ProfileStore.setUseBodyTemp(MainActivity.this, true);
            paintMode.run();
            refreshTelemetry();
            toast("Sensor mode: Body (Game Turbo)");
        });
        chipBtn.setOnClickListener(v -> {
            ProfileStore.setUseBodyTemp(MainActivity.this, false);
            paintMode.run();
            refreshTelemetry();
            toast("Sensor mode: Chip (Raw Die)");
        });
        paintMode.run();
        modeSeg.addView(bodyBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));
        modeSeg.addView(chipBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));
        unitCard.addView(modeSeg, msLp);

        TextView unitLbl = new TextView(this);
        unitLbl.setText("DISPLAY UNIT");
        unitLbl.setTextSize(UiTokens.TYPE_LABEL);
        UiTokens.applyMedium(unitLbl);
        unitLbl.setLetterSpacing(0.08f);
        unitLbl.setTextColor(TXT_MUTED);
        unitLbl.setPadding(0, 0, 0, dp(6));
        unitCard.addView(unitLbl);

        LinearLayout unitSeg = new LinearLayout(this);
        unitSeg.setOrientation(LinearLayout.HORIZONTAL);
        unitSeg.setPadding(dp(3), dp(3), dp(3), dp(3));
        unitSeg.setBackground(boxBg(UiTokens.BG_SURFACE_ALT, UiTokens.R_CONTROL, 0));
        Button cBtn = new Button(this);
        Button fBtn = new Button(this);
        Runnable paintUnit = () -> {
            boolean useF = ProfileStore.useFahrenheit(MainActivity.this);
            cBtn.setText("Celsius (°C)");
            cBtn.setAllCaps(false);
            cBtn.setTextSize(UiTokens.TYPE_BODY);
            if (!useF) UiTokens.applyBold(cBtn); else UiTokens.applyMedium(cBtn);
            cBtn.setTextColor(!useF ? BG_BASE : TXT_SEC);
            cBtn.setBackground(!useF
                    ? UiTokens.ripple(MainActivity.this, ACCENT, UiTokens.R_INNER, 0, UiTokens.RIPPLE_DARK)
                    : UiTokens.rippleBorderless(MainActivity.this, UiTokens.R_INNER));
            cBtn.setMinHeight(dp(40)); cBtn.setMinimumHeight(dp(40));

            fBtn.setText("Fahrenheit (°F)");
            fBtn.setAllCaps(false);
            fBtn.setTextSize(UiTokens.TYPE_BODY);
            if (useF) UiTokens.applyBold(fBtn); else UiTokens.applyMedium(fBtn);
            fBtn.setTextColor(useF ? BG_BASE : TXT_SEC);
            fBtn.setBackground(useF
                    ? UiTokens.ripple(MainActivity.this, ACCENT, UiTokens.R_INNER, 0, UiTokens.RIPPLE_DARK)
                    : UiTokens.rippleBorderless(MainActivity.this, UiTokens.R_INNER));
            fBtn.setMinHeight(dp(40)); fBtn.setMinimumHeight(dp(40));
        };
        cBtn.setOnClickListener(v -> {
            ProfileStore.setUseFahrenheit(MainActivity.this, false);
            paintUnit.run();
            refreshTelemetry();
            toast("Switched to Celsius (°C)");
        });
        fBtn.setOnClickListener(v -> {
            ProfileStore.setUseFahrenheit(MainActivity.this, true);
            paintUnit.run();
            refreshTelemetry();
            toast("Switched to Fahrenheit (°F)");
        });
        paintUnit.run();
        unitSeg.addView(cBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));
        unitSeg.addView(fBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));
        unitCard.addView(unitSeg);

        unitNote.setTextSize(UiTokens.TYPE_LABEL);
        unitNote.setTextColor(TXT_MUTED);
        UiTokens.applyRegular(unitNote);
        unitNote.setPadding(0, dp(10), 0, 0);
        unitCard.addView(unitNote);

        // Display & Color Fixes Card
        LinearLayout fixCard = card(root, "Display & Color Fixes");
        TextView fixDesc = new TextView(this);
        fixDesc.setText("Restores wide OLED gamut (crc=0, pq=1) and cool white point independently from profiles.");
        fixDesc.setTextSize(UiTokens.TYPE_BODY);
        fixDesc.setTextColor(TXT_MUTED);
        UiTokens.applyRegular(fixDesc);
        fixDesc.setPadding(0, 0, 0, dp(12));
        fixCard.addView(fixDesc);

        LinearLayout fixRow1 = new LinearLayout(this);
        fixRow1.setPadding(0, 0, 0, dp(14));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, dp(UiTokens.TOUCH_MIN), 1f);
        flp.setMargins(0, 0, dp(4), 0);
        LinearLayout.LayoutParams flpR = new LinearLayout.LayoutParams(0, dp(UiTokens.TOUCH_MIN), 1f);
        flpR.setMargins(dp(4), 0, 0, 0);
        Button reapplySatBtn = styledBtn("Vibrant Gamut", ACCENT, BG_BASE, 0);
        Button resetTintBtn = styledBtn("Cool Default", UiTokens.BG_SURFACE_ALT, TXT_PRI, 0);
        reapplySatBtn.setOnClickListener(v -> RootShell.EXEC.execute(() -> {
            RootShell.setColorMode(2);
            sp.edit().putInt("color_mode", 2).apply();
            ui.post(() -> toast("Applied Saturated wide-gamut (crc=0, pq=1)"));
        }));
        resetTintBtn.setOnClickListener(v -> RootShell.EXEC.execute(() -> {
            RootShell.resetColorTint();
            sp.edit().putInt("color_mode", 2).apply();
            ui.post(() -> toast("Restored cool default (-9923329) + Saturated"));
        }));
        fixRow1.addView(reapplySatBtn, flp);
        fixRow1.addView(resetTintBtn, flpR);
        fixCard.addView(fixRow1);

        float curSat = sp.getFloat("saturation", 1.0f);
        TextView satLbl = new TextView(this);
        satLbl.setText(String.format(Locale.US, "Saturation Boost  %.2f×", curSat));
        satLbl.setTextSize(UiTokens.TYPE_BODY);
        satLbl.setTextColor(TXT_SEC);
        UiTokens.applyTabular(satLbl, false);
        fixCard.addView(satLbl);

        SeekBar satBar = new SeekBar(this);
        satBar.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        satBar.setThumbTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        satBar.setMax(40);
        satBar.setProgress(Math.max(0, Math.min(40, Math.round((curSat - 0.90f) * 100f))));
        satBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int prog, boolean fromUser) {
                satLbl.setText(String.format(Locale.US, "Saturation Boost  %.2f×", 0.90f + prog / 100f));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {
                float val = 0.90f + sb.getProgress() / 100f;
                sp.edit().putFloat("saturation", val).apply();
                boolean persist = sp.getBoolean("persist_display_fix", false);
                int cm = sp.getInt("color_mode", 2);
                RootShell.EXEC.execute(() -> {
                    RootShell.setSaturation(val);
                    if (persist) RootShell.saveDisplayPersist(true, cm, val);
                });
                toast(String.format(Locale.US, "Saturation: %.2f×", val));
            }
        });
        fixCard.addView(satBar);

        addRowDivider(fixCard);
        LinearLayout persistRow = new LinearLayout(this);
        persistRow.setOrientation(LinearLayout.HORIZONTAL);
        persistRow.setGravity(Gravity.CENTER_VERTICAL);
        persistRow.setPadding(0, dp(12), 0, 0);
        TextView pTxt = new TextView(this);
        pTxt.setText("Keep vibrant display fix after reboot");
        pTxt.setTextSize(UiTokens.TYPE_BODY);
        pTxt.setTextColor(TXT_PRI);
        UiTokens.applyMedium(pTxt);
        persistRow.addView(pTxt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch persistSw = new Switch(this);
        persistSw.setChecked(sp.getBoolean("persist_display_fix", false));
        persistSw.setTrackTintList(android.content.res.ColorStateList.valueOf(UiTokens.ACCENT_TINT));
        persistSw.setThumbTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        persistSw.setOnCheckedChangeListener((bv, isChk) -> {
            sp.edit().putBoolean("persist_display_fix", isChk).apply();
            int cm = sp.getInt("color_mode", 2);
            float satVal = sp.getFloat("saturation", 1.0f);
            RootShell.EXEC.execute(() -> RootShell.saveDisplayPersist(isChk, cm, satVal));
            toast(isChk ? "Saved display fix for boot" : "Removed boot display fix");
        });
        persistRow.addView(persistSw);
        fixCard.addView(persistRow);

        LinearLayout aboutCard = flatListCard(root, "About & Support");
        aboutCard.addView(makeLinkRow("Support on Ko-fi", "ko-fi.com/kagiyama", ACCENT, "https://ko-fi.com/kagiyama"));
        addRowDivider(aboutCard);
        aboutCard.addView(makeLinkRow("@kagiyama on GitHub", "github.com/KagiyamaKai/AgateTurboSuite", TXT_PRI, "https://github.com/KagiyamaKai/AgateTurboSuite"));

        TextView foot = new TextView(this);
        foot.setText("Agate Turbo Suite · v1.0.0 · @kagiyama");
        foot.setTextSize(UiTokens.TYPE_LABEL);
        foot.setTextColor(TXT_MUTED);
        foot.setGravity(Gravity.CENTER_HORIZONTAL);
        UiTokens.applyRegular(foot);
        foot.setPadding(dp(4), dp(4), dp(4), dp(12));
        root.addView(foot);
    }

    private LinearLayout makeLinkRow(String titleText, String subtitleText, int titleColor, String url) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setPadding(0, dp(10), 0, dp(10));
        row.setBackground(UiTokens.rippleBorderless(this, UiTokens.R_INNER));

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(titleText);
        t.setTextColor(titleColor);
        t.setTextSize(UiTokens.TYPE_TITLE);
        UiTokens.applyMedium(t);
        TextView s = new TextView(this);
        s.setText(subtitleText);
        s.setTextColor(TXT_MUTED);
        s.setTextSize(UiTokens.TYPE_LABEL);
        UiTokens.applyRegular(s);
        txt.addView(t);
        txt.addView(s);
        row.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = new TextView(this);
        arrow.setText("↗");
        arrow.setTextColor(TXT_MUTED);
        arrow.setTextSize(UiTokens.TYPE_TITLE);
        arrow.setPadding(dp(12), 0, dp(2), 0);
        row.addView(arrow);

        row.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable ignored) {
                toast("Could not open browser");
            }
        });
        return row;
    }

    private void selectTab(int index, boolean animate) {
        int prev = activeTab;
        activeTab = index;
        float slideFrom = (index > prev) ? dp(28) : (index < prev ? -dp(28) : 0f);
        for (int i = 0; i < 5; i++) {
            boolean act = (i == index);
            View page = pages[i];
            if (act) {
                page.setVisibility(View.VISIBLE);
                if (animate) {
                    page.setAlpha(0f);
                    page.setTranslationX(slideFrom);
                    page.setTranslationY(0f);
                    page.animate().alpha(1f).translationX(0f).setDuration(220).setInterpolator(EASE).withLayer().start();
                } else {
                    page.setAlpha(1f);
                    page.setTranslationX(0f);
                    page.setTranslationY(0f);
                }
            } else {
                page.setVisibility(View.GONE);
            }
            NavItem ni = navItems[i];
            ni.icon.setActive(act);
            ni.pill.setBackground(act ? boxBg(UiTokens.ACCENT_TINT, UiTokens.R_PILL, 0) : null);
            ni.label.setTextColor(act ? ACCENT : TXT_MUTED);
            if (act) UiTokens.applyBold(ni.label); else UiTokens.applyRegular(ni.label);
        }
        if (index == 0 && isVisible) refreshTelemetry();
        if (index == 2 && isVisible) refreshGuard();
    }

    private void rebuildHomeSegment() {
        if (homeSegWrap == null) return;
        homeSegWrap.removeAllViews();
        String activeId = sp.getString("active_profile_id", "balanced");
        List<ProfileStore.Profile> profs = ProfileStore.loadAllProfiles(this);
        for (int i = 0; i < Math.min(profs.size(), 3); i++) {
            ProfileStore.Profile p = profs.get(i);
            boolean isAct = p.id.equals(activeId);
            Button sb = new Button(this);
            sb.setText(p.name);
            sb.setAllCaps(false);
            sb.setTextSize(UiTokens.TYPE_BODY);
            if (isAct) UiTokens.applyBold(sb); else UiTokens.applyMedium(sb);
            sb.setTextColor(isAct ? BG_BASE : TXT_SEC);
            sb.setBackground(isAct
                    ? UiTokens.ripple(this, ACCENT, UiTokens.R_INNER, 0, UiTokens.RIPPLE_DARK)
                    : UiTokens.rippleBorderless(this, UiTokens.R_INNER));
            sb.setPadding(dp(4), dp(2), dp(4), dp(2));
            sb.setMinHeight(dp(40));
            sb.setMinimumHeight(dp(40));
            sb.setOnClickListener(v -> RootShell.EXEC.execute(() -> {
                ProfileStore.ApplyReport rep = ProfileStore.applyProfile(this, p);
                ui.post(() -> {
                    toast(rep.message);
                    rebuildHomeSegment();
                    rebuildProfiles();
                    refreshTelemetry();
                });
            }));
            homeSegWrap.addView(sb, new LinearLayout.LayoutParams(0, dp(40), 1f));
        }
    }

    private void updateOverlayBtn() {
        boolean on = OverlayService.isRunning();
        overlayBtn.setText(on ? "Stop Sidebar Service" : "Start Sidebar Service");
        int bg = on ? UiTokens.DANGER_TINT : ACCENT;
        int stroke = on ? UiTokens.DANGER_STROKE : 0;
        int rip = on ? UiTokens.RIPPLE_LIGHT : UiTokens.RIPPLE_DARK;
        overlayBtn.setBackground(UiTokens.ripple(this, bg, UiTokens.R_CONTROL, stroke, rip));
        overlayBtn.setTextColor(on ? UiTokens.DANGER_TXT : BG_BASE);
    }

    private void previewSidebar() {
        if (!Settings.canDrawOverlays(this)) {
            toggleOverlay();
            return;
        }
        startForegroundService(new Intent(this, OverlayService.class).setAction(OverlayService.ACTION_PREVIEW));
        ui.postDelayed(this::updateOverlayBtn, 300);
    }

    private void pinToHome() {
        try {
            ShortcutManager sm = getSystemService(ShortcutManager.class);
            if (sm != null && sm.isRequestPinShortcutSupported()) {
                Intent launch = new Intent(this, MainActivity.class).setAction(Intent.ACTION_MAIN);
                ShortcutInfo si = new ShortcutInfo.Builder(this, "agate_turbo_home")
                        .setShortLabel("Agate Turbo")
                        .setLongLabel("Agate Turbo")
                        .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
                        .setIntent(launch)
                        .build();
                sm.requestPinShortcut(si, null);
                toast("Home shortcut requested");
            } else {
                toast("Swipe up on home screen → App Drawer → Agate Turbo");
            }
        } catch (Throwable t) {
            toast("Swipe up → App Drawer → Agate Turbo");
        }
    }

    private void toggleOverlay() {
        if (OverlayService.isRunning()) {
            stopService(new Intent(this, OverlayService.class));
            ui.postDelayed(this::updateOverlayBtn, 250);
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivityForResult(i, REQ_OVERLAY_PERM);
            toast("Grant 'Display over other apps' first");
            return;
        }
        startForegroundService(new Intent(this, OverlayService.class));
        ui.postDelayed(this::updateOverlayBtn, 300);
    }

    private void launchGameWithTurbo(String pkg) {
        if (!Settings.canDrawOverlays(this)) {
            toggleOverlay();
            return;
        }
        Intent svc = new Intent(this, OverlayService.class).putExtra(OverlayService.ACTION_GAME_PKG, pkg);
        startForegroundService(svc);
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
        } else {
            toast("App not installed: " + pkg);
        }
    }

    private void refreshTelemetry() {
        RootShell.EXEC.execute(() -> {
            RootShell.Telemetry t = RootShell.readTelemetry();
            ui.post(() -> {
                if (!t.device.isEmpty()) {
                    deviceSub.setText(Build.MODEL + " · " + t.device + (t.gpuInfo.isEmpty() ? "" : " · " + t.gpuInfo));
                }
                if (!t.isRooted) {
                    mainGauge.setTelemetry(0, 120);
                    gpuVal.setText("--°");
                    gpuSub.setText("Need SU");
                    cpuVal.setText("--°");
                    tempVal.setText("Tap badge");
                    metaLine.setText(String.format(Locale.US, "RAM %.1f / %.1f GB free", t.memAvailMb / 1024f, t.memTotalMb / 1024f));
                    modBadge.setText("Grant Root ↗");
                    modBadge.setTextColor(UiTokens.DANGER_TXT);
                    modBadge.setBackground(UiTokens.ripple(this, UiTokens.DANGER_TINT, UiTokens.R_PILL, UiTokens.DANGER_STROKE, UiTokens.RIPPLE_LIGHT));
                    return;
                }
                boolean useF = ProfileStore.useFahrenheit(MainActivity.this);
                boolean useBody = ProfileStore.useBodyTemp(MainActivity.this);
                mainGauge.setTelemetry(t.fps, sp.getInt("refresh_hz", 120));
                if (useBody) {
                    if (cpuTitleTv != null) cpuTitleTv.setText("BODY");
                    if (gpuTitleTv != null) gpuTitleTv.setText("BATTERY");
                    cpuVal.setText(ProfileStore.fmtTemp(t.tempBoard > 0 ? t.tempBoard : t.tempBat, useF, true));
                    gpuVal.setText(ProfileStore.fmtTemp(t.tempBat, useF, true));
                    metaLine.setText(String.format(Locale.US, "RAM %d%%  ·  %d MHz  ·  CPU %s",
                            t.ramPct, t.gpuMhz, ProfileStore.fmtTemp(t.tempCpu, useF, true)));
                } else {
                    if (cpuTitleTv != null) cpuTitleTv.setText("CPU");
                    if (gpuTitleTv != null) gpuTitleTv.setText("AP / GPU");
                    cpuVal.setText(ProfileStore.fmtTemp(t.tempCpu, useF, true));
                    gpuVal.setText(ProfileStore.fmtTemp(t.tempAp > 0 ? t.tempAp : t.tempBat, useF, true));
                    metaLine.setText(String.format(Locale.US, "RAM %d%%  ·  %d MHz  ·  BAT %s",
                            t.ramPct, t.gpuMhz, ProfileStore.fmtTemp(t.tempBat, useF, true)));
                }
                tempVal.setText(t.cpuPct + "%");
                mainCpuBar.setPercent(t.cpuPct);
                gpuSub.setText(t.gpuLoad + "%");
                mainGpuBar.setPercent(t.gpuLoad);
                if (t.hasModule) {
                    modBadge.setText(t.guardRunning ? "Guard On" : "Module On");
                    modBadge.setTextColor(UiTokens.OK);
                    modBadge.setBackground(UiTokens.ripple(this, UiTokens.OK_TINT, UiTokens.R_PILL, UiTokens.OK_STROKE, UiTokens.RIPPLE_LIGHT));
                } else {
                    modBadge.setText("Portable");
                    modBadge.setTextColor(UiTokens.WARN);
                    modBadge.setBackground(UiTokens.ripple(this, UiTokens.WARN_TINT, UiTokens.R_PILL, UiTokens.WARN_STROKE, UiTokens.RIPPLE_LIGHT));
                }
            });
        });
    }

    private void rebuildProfiles() {
        profileList.removeAllViews();
        String activeId = sp.getString("active_profile_id", "balanced");
        List<ProfileStore.Profile> profs = ProfileStore.loadAllProfiles(this);
        int idx = 0;
        for (ProfileStore.Profile p : profs) {
            boolean isActive = p.id.equals(activeId);
            boolean isBuiltin = "stock".equals(p.id) || "balanced".equals(p.id) || "gaming".equals(p.id);
            if (idx++ > 0) addRowDivider(profileList);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(12), 0, dp(12));
            row.setMinimumHeight(dp(58));

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            TextView n = new TextView(this);
            n.setText(p.name + (isActive ? " · Active" : ""));
            n.setTextColor(isActive ? ACCENT : TXT_PRI);
            n.setTextSize(UiTokens.TYPE_TITLE);
            UiTokens.applyBold(n);
            TextView meta = new TextView(this);
            meta.setText(p.targetDevice + (p.notes.isEmpty() ? "" : " · " + p.notes));
            meta.setTextColor(TXT_MUTED);
            meta.setTextSize(UiTokens.TYPE_LABEL);
            UiTokens.applyRegular(meta);
            info.addView(n);
            info.addView(meta);
            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            Button apply = styledSmallBtn(isActive ? "Re-apply" : "Apply",
                    isActive ? ACCENT : UiTokens.BG_SURFACE_ALT, isActive ? BG_BASE : TXT_PRI, 0);
            apply.setPadding(dp(12), dp(4), dp(12), dp(4));
            apply.setOnClickListener(v -> RootShell.EXEC.execute(() -> {
                ProfileStore.ApplyReport rep = ProfileStore.applyProfile(this, p);
                ui.post(() -> {
                    toast(rep.message);
                    rebuildProfiles();
                    rebuildHomeSegment();
                    refreshTelemetry();
                });
            }));
            row.addView(apply, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));

            if (!isBuiltin) {
                Button del = styledSmallBtn("×", UiTokens.DANGER_TINT, UiTokens.DANGER_TXT, 0);
                del.setMinWidth(dp(36));
                del.setMinimumWidth(dp(36));
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(36), dp(36));
                dlp.setMargins(dp(6), 0, 0, 0);
                del.setOnClickListener(v -> {
                    ProfileStore.deleteCustomProfile(this, p.id);
                    rebuildProfiles();
                    toast("Deleted " + p.name);
                });
                row.addView(del, dlp);
            }
            profileList.addView(row);
        }
    }

    private void rebuildGames() {
        gameList.removeAllViews();
        PackageManager pm = getPackageManager();
        Set<String> games = ProfileStore.getGamePackages(this);
        int shown = 0;
        for (String pkg : games) {
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                String label = pm.getApplicationLabel(ai).toString();
                if (shown > 0) addRowDivider(gameList);

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(10), 0, dp(10));
                row.setMinimumHeight(dp(56));

                ImageView iv = new ImageView(this);
                iv.setImageDrawable(pm.getApplicationIcon(ai));
                LinearLayout.LayoutParams ivlp = new LinearLayout.LayoutParams(dp(36), dp(36));
                ivlp.setMargins(0, 0, dp(12), 0);
                row.addView(iv, ivlp);

                TextView tv = new TextView(this);
                tv.setText(label);
                tv.setTextColor(TXT_PRI);
                tv.setTextSize(UiTokens.TYPE_TITLE);
                UiTokens.applyMedium(tv);
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                Button play = styledSmallBtn("Play", ACCENT, BG_BASE, 0);
                play.setPadding(dp(16), dp(4), dp(16), dp(4));
                play.setOnClickListener(v -> launchGameWithTurbo(pkg));
                row.addView(play, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));

                gameList.addView(row);
                shown++;
            } catch (Throwable ignored) {}
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("No games added yet. Tap Manage Games below.");
            empty.setTextColor(TXT_MUTED);
            empty.setTextSize(UiTokens.TYPE_BODY);
            empty.setPadding(0, dp(12), 0, dp(12));
            gameList.addView(empty);
        }
    }

    private void rebuildFloatingApps() {
        floatList.removeAllViews();
        PackageManager pm = getPackageManager();
        Set<String> pkgs = ProfileStore.getFloatingPackages(this);
        StringBuilder sb = new StringBuilder();
        for (String pkg : pkgs) {
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                if (sb.length() > 0) sb.append("  ·  ");
                sb.append(pm.getApplicationLabel(ai).toString());
            } catch (Throwable ignored) {}
        }
        TextView tv = new TextView(this);
        tv.setText(sb.length() == 0 ? "None selected. Tap Manage Floating Apps." : sb.toString());
        tv.setTextColor(TXT_SEC);
        tv.setTextSize(UiTokens.TYPE_BODY);
        UiTokens.applyRegular(tv);
        floatList.addView(tv);
    }

    private void rebuildKills() {
        // Guard tab handles background cleanup & shielding dynamically
    }

    private void showPackagePicker(int mode) {
        PackageManager pm = getPackageManager();
        Set<String> current = mode == 0 ? ProfileStore.getGamePackages(this)
                : (mode == 2 ? ProfileStore.getFloatingPackages(this) : ProfileStore.getKillPackages(this));
        List<ApplicationInfo> apps = pm.getInstalledApplications(0);
        List<ApplicationInfo> filtered = new ArrayList<>();
        for (ApplicationInfo ai : apps) {
            if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0 || current.contains(ai.packageName)) {
                if (!ai.packageName.equals(getPackageName())) filtered.add(ai);
            }
        }
        Collections.sort(filtered, Comparator.comparing(a -> pm.getApplicationLabel(a).toString().toLowerCase(Locale.US)));

        String[] names = new String[filtered.size()];
        boolean[] checked = new boolean[filtered.size()];
        for (int i = 0; i < filtered.size(); i++) {
            ApplicationInfo ai = filtered.get(i);
            names[i] = pm.getApplicationLabel(ai).toString() + " (" + ai.packageName + ")";
            checked[i] = current.contains(ai.packageName);
        }

        String dlgTitle = mode == 0 ? "Select Games"
                : (mode == 2 ? "Select Floating Quick-Apps" : "Select Apps to Stop on Boost");

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(dlgTitle)
                .setMultiChoiceItems(names, checked, (d, which, isChk) -> checked[which] = isChk)
                .setPositiveButton("Save", (d, w) -> {
                    Set<String> out = new LinkedHashSet<>();
                    for (int i = 0; i < filtered.size(); i++) {
                        if (checked[i]) out.add(filtered.get(i).packageName);
                    }
                    if (mode == 0) {
                        ProfileStore.setGamePackages(this, out);
                        rebuildGames();
                    } else if (mode == 2) {
                        ProfileStore.setFloatingPackages(this, out);
                        rebuildFloatingApps();
                    } else {
                        ProfileStore.setKillPackages(this, out);
                        rebuildKills();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void startImportJson() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "*/*"});
        startActivityForResult(i, REQ_IMPORT_JSON);
    }

    private void startExportActive() {
        String activeId = sp.getString("active_profile_id", "balanced");
        ProfileStore.Profile target = ProfileStore.builtin("balanced");
        for (ProfileStore.Profile p : ProfileStore.loadAllProfiles(this)) {
            if (p.id.equals(activeId)) { target = p; break; }
        }
        target.targetDevice = Build.DEVICE + " (" + Build.MODEL + ")";
        pendingExport = target;

        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "agate_turbo_" + target.id + ".json");
        startActivityForResult(i, REQ_EXPORT_JSON);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_OVERLAY_PERM) {
            if (Settings.canDrawOverlays(this)) toggleOverlay();
            return;
        }
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();

        if (req == REQ_IMPORT_JSON) {
            try {
                StringBuilder sb = new StringBuilder();
                try (InputStream is = getContentResolver().openInputStream(uri);
                     BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line).append('\n');
                }
                ProfileStore.Profile p = ProfileStore.Profile.fromJson(sb.toString());
                String summary = "Name: " + p.name +
                        "\nAuthor: " + p.author +
                        "\nTarget: " + p.targetDevice +
                        "\nNotes: " + (p.notes.isEmpty() ? "(none)" : p.notes) +
                        "\nGED/CPU: step=" + p.loadingStep + " margin=" + p.timerMargin + " down=" + p.cpuDownUs + "µs" +
                        "\nCustom sysfs rules: " + p.customSysfs.size() +
                        "\nBoost kill apps: " + p.killPackages.size();

                new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Import Profile?")
                        .setMessage(summary)
                        .setPositiveButton("Import & Apply", (d, w) -> {
                            try {
                                ProfileStore.saveCustomProfile(this, p);
                                if (!p.killPackages.isEmpty()) {
                                    Set<String> merged = ProfileStore.getKillPackages(this);
                                    merged.addAll(p.killPackages);
                                    ProfileStore.setKillPackages(this, merged);
                                }
                                RootShell.EXEC.execute(() -> {
                                    ProfileStore.ApplyReport rep = ProfileStore.applyProfile(this, p);
                                    ui.post(() -> {
                                        toast(rep.message);
                                        rebuildProfiles();
                                        rebuildHomeSegment();
                                        rebuildKills();
                                        refreshTelemetry();
                                    });
                                });
                            } catch (Exception e) {
                                toast("Save failed: " + e.getMessage());
                            }
                        })
                        .setNeutralButton("Import Only", (d, w) -> {
                            try {
                                ProfileStore.saveCustomProfile(this, p);
                                rebuildProfiles();
                                toast("Imported " + p.name);
                            } catch (Exception e) {
                                toast("Save failed: " + e.getMessage());
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            } catch (Exception e) {
                toast("Invalid profile JSON: " + e.getMessage());
            }
        } else if (req == REQ_EXPORT_JSON && pendingExport != null) {
            try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                os.write(pendingExport.toJson().toString(2).getBytes(StandardCharsets.UTF_8));
                toast("Exported " + pendingExport.name);
            } catch (Exception e) {
                toast("Export failed: " + e.getMessage());
            } finally {
                pendingExport = null;
            }
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
