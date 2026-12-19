package com.kagiyama.gameTurbo;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class OverlayService extends Service {
    public static final String ACTION_STOP = "com.kagiyama.gameTurbo.STOP_OVERLAY";
    public static final String ACTION_PREVIEW = "com.kagiyama.gameTurbo.PREVIEW_SIDEBAR";
    public static final String ACTION_REFRESH = "com.kagiyama.gameTurbo.REFRESH_OVERLAY";
    public static final String ACTION_GAME_PKG = "game_pkg";
    private static final String CH_ID = "agate_turbo_overlay";
    private static volatile boolean running = false;

    private WindowManager wm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences sp;

    private View handleView;
    private WindowManager.LayoutParams handleLp;

    private FrameLayout backdropView;
    private LinearLayout sidebarCard;
    private WindowManager.LayoutParams panelLp;

    private TextView hudPill;
    private WindowManager.LayoutParams hudLp;

    private CrosshairView crosshairView;
    private WindowManager.LayoutParams crossLp;

    private TurboGaugeView heroGauge;
    private UsageBarView cpuBar, gpuBar;
    private TextView cpuLblTv, gpuLblTv, cpuTempTv, apTempTv, cpuPctTv, gpuPctTv, ramPillTv, gpuMhzTv, tempBadgeTv;
    private boolean moreOpen = false;
    private String currentGamePkg = "";
    private boolean panelOpen = false;
    private boolean panelClosing = false;
    private int lastCardW = 0;
    private static final PathInterpolator TURBO_EASE_OUT = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);
    private static final AccelerateInterpolator TURBO_EASE_IN = new AccelerateInterpolator(1.35f);
    private boolean handleOnLeft = true;
    private boolean inGameNow = false;
    private boolean previewForced = false;
    private boolean hudVisible = false;
    private boolean crossVisible = false;
    private int crossStyle = 0;
    private boolean dndOn = false;
    private boolean brightLocked = false;
    private int curHz = 120;
    private int curColorMode = 2;

    private final Runnable watchTask = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            final boolean gameOnly = ProfileStore.isGameOnlyMode(OverlayService.this);
            RootShell.EXEC.execute(() -> {
                boolean shouldShow = true;
                String top = "";
                if (gameOnly && !previewForced) {
                    top = RootShell.getTopPackage();
                    Set<String> games = ProfileStore.getGamePackages(OverlayService.this);
                    if (games.contains(top)) {
                        shouldShow = true;
                        currentGamePkg = top;
                    } else if (getPackageName().equals(top) && panelOpen) {
                        shouldShow = true;
                    } else {
                        shouldShow = false;
                    }
                }
                final boolean fShow = shouldShow;
                final boolean fNeedStats = fShow && (panelOpen || hudVisible);
                final RootShell.Telemetry t = fNeedStats ? RootShell.readTelemetry() : null;
                ui.post(() -> {
                    inGameNow = fShow;
                    applyVisibility(fShow);
                    if (t != null) updateStats(t);
                });
            });
            ui.postDelayed(this, gameOnly ? 1800 : 2500);
        }
    };

    public static boolean isRunning() {
        return running;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        sp = getSharedPreferences(ProfileStore.PREFS, MODE_PRIVATE);
        handleOnLeft = sp.getBoolean("handle_on_left", true);
        curHz = sp.getInt("refresh_hz", 120);
        curColorMode = sp.getInt("color_mode", 2);
        hudVisible = sp.getBoolean("hud_pill", false);
        crossVisible = sp.getBoolean("crosshair", false);
        crossStyle = sp.getInt("crosshair_style", 0);

        startFg();
        addEdgeHandle();
        boolean gameOnly = ProfileStore.isGameOnlyMode(this);
        inGameNow = !gameOnly;
        applyVisibility(!gameOnly);
        ui.postDelayed(watchTask, 300);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && intent.hasExtra(ACTION_GAME_PKG)) {
            currentGamePkg = intent.getStringExtra(ACTION_GAME_PKG);
            inGameNow = true;
            applyVisibility(true);
        }
        if (intent != null && ACTION_PREVIEW.equals(intent.getAction())) {
            previewForced = true;
            inGameNow = true;
            applyVisibility(true);
            ui.postDelayed(this::openPanel, 80);
        }
        if (intent != null && ACTION_REFRESH.equals(intent.getAction())) {
            boolean gameOnly = ProfileStore.isGameOnlyMode(this);
            if (!gameOnly) {
                previewForced = false;
                applyVisibility(true);
            }
        }
        return START_STICKY;
    }

    private void applyVisibility(boolean visible) {
        if (handleView != null) {
            handleView.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
        if (visible) {
            if (hudVisible) addHudPill();
            if (crossVisible) addCrosshair();
        } else {
            if (panelOpen) closePanel();
            removeHudPill();
            removeCrosshair();
        }
    }

    private void startFg() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH_ID, "Agate Turbo Sidebar", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Intent stopI = new Intent(this, OverlayService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stopI, PendingIntent.FLAG_IMMUTABLE);
        Intent openI = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(this, 2, openI, PendingIntent.FLAG_IMMUTABLE);

        Notification n = new Notification.Builder(this, CH_ID)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("Agate Turbo ready")
                .setContentText(ProfileStore.isGameOnlyMode(this)
                        ? "Auto-shows edge bar while gaming"
                        : "Swipe edge bar to open sidebar")
                .setContentIntent(openPi)
                .addAction(0, "Stop", stopPi)
                .setOngoing(true)
                .build();
        startForeground(1001, n);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable roundBg(int color, int radiusDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) d.setStroke(dp(1), strokeColor);
        return d;
    }

    private void addEdgeHandle() {
        DisplayMetrics dm = getResources().getDisplayMetrics();

        // Minimalist matte translucent pill
        View pill = new View(this);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(0x99FFFFFF);
        gd.setCornerRadius(dp(6));
        pill.setBackground(gd);

        LinearLayout wrap = new LinearLayout(this);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        // Generous invisible touch target (28dp wide x 88dp tall) for easy edge swipe
        wrap.setPadding(handleOnLeft ? dp(2) : dp(16), dp(8), handleOnLeft ? dp(16) : dp(2), dp(8));
        wrap.addView(pill, new LinearLayout.LayoutParams(dp(4), dp(58)));

        handleLp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        handleLp.gravity = Gravity.TOP | (handleOnLeft ? Gravity.START : Gravity.END);
        handleLp.x = 0;
        handleLp.y = sp.getInt("handle_y", Math.max(dp(48), dm.heightPixels / 5));

        // Tactile scale pulse on touch
        wrap.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy;
            int oy;
            boolean draggedV, openedBySwipe;
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = e.getRawX();
                        sy = e.getRawY();
                        oy = handleLp.y;
                        draggedV = false;
                        openedBySwipe = false;
                        pill.animate().scaleX(1.35f).scaleY(1.12f).alpha(1f).setDuration(120).start();
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - sx;
                        float dy = e.getRawY() - sy;
                        // Swipe inward opens Game Turbo sidebar!
                        boolean inward = handleOnLeft ? (dx > dp(18)) : (dx < -dp(18));
                        if (!openedBySwipe && !draggedV && inward && Math.abs(dx) > Math.abs(dy)) {
                            openedBySwipe = true;
                            pill.animate().scaleX(1f).scaleY(1f).setDuration(100).start();
                            openPanel();
                            return true;
                        }
                        if (Math.abs(dy) > dp(10) && !openedBySwipe) {
                            draggedV = true;
                            DisplayMetrics m = getResources().getDisplayMetrics();
                            handleLp.y = Math.max(dp(24), Math.min(m.heightPixels - dp(100), oy + Math.round(dy)));
                            try { wm.updateViewLayout(handleView, handleLp); } catch (Throwable ignored) {}
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        pill.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                        if (!draggedV && !openedBySwipe && e.getAction() == MotionEvent.ACTION_UP) {
                            openPanel();
                        } else if (draggedV) {
                            sp.edit().putInt("handle_y", handleLp.y).apply();
                        }
                        return true;
                }
                return false;
            }
        });

        handleView = wrap;
        wm.addView(handleView, handleLp);
    }

    private void addHudPill() {
        if (hudPill != null) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        hudPill = new TextView(this);
        hudPill.setText("GPU -- | --°C");
        hudPill.setTextColor(UiTokens.TXT_PRIMARY);
        hudPill.setTextSize(UiTokens.TYPE_LABEL);
        UiTokens.applyTabular(hudPill, true);
        hudPill.setPadding(dp(10), dp(5), dp(10), dp(5));
        hudPill.setBackground(roundBg(0xCC09090B, UiTokens.R_PILL, UiTokens.HAIRLINE_FOCUS));

        hudLp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        hudLp.gravity = Gravity.TOP | Gravity.START;
        hudLp.x = sp.getInt("hud_x", dp(16));
        hudLp.y = sp.getInt("hud_y", dp(28));

        hudPill.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; int ox, oy;
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    sx = e.getRawX(); sy = e.getRawY(); ox = hudLp.x; oy = hudLp.y; return true;
                } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                    hudLp.x = Math.max(0, Math.min(dm.widthPixels - dp(80), ox + Math.round(e.getRawX() - sx)));
                    hudLp.y = Math.max(0, Math.min(dm.heightPixels - dp(30), oy + Math.round(e.getRawY() - sy)));
                    try { wm.updateViewLayout(hudPill, hudLp); } catch (Throwable ignored) {}
                    return true;
                } else if (e.getAction() == MotionEvent.ACTION_UP) {
                    sp.edit().putInt("hud_x", hudLp.x).putInt("hud_y", hudLp.y).apply();
                    return true;
                }
                return false;
            }
        });
        wm.addView(hudPill, hudLp);
    }

    private void removeHudPill() {
        if (hudPill != null) {
            try { wm.removeView(hudPill); } catch (Throwable ignored) {}
            hudPill = null;
        }
    }

    private void addCrosshair() {
        if (crosshairView != null) return;
        crosshairView = new CrosshairView(this);
        crosshairView.configure(crossStyle, 0xEE22C55E, 12f);
        crossLp = new WindowManager.LayoutParams(
                dp(48), dp(48),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        crossLp.gravity = Gravity.CENTER;
        wm.addView(crosshairView, crossLp);
    }

    private void removeCrosshair() {
        if (crosshairView != null) {
            try { wm.removeView(crosshairView); } catch (Throwable ignored) {}
            crosshairView = null;
        }
    }

    private Button makeChip(String text, boolean active) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(UiTokens.TYPE_LABEL);
        if (active) UiTokens.applyBold(b); else UiTokens.applyMedium(b);
        b.setTextColor(active ? UiTokens.BG_CANVAS : UiTokens.TXT_SECONDARY);
        b.setBackground(UiTokens.ripple(this,
                active ? UiTokens.ACCENT : UiTokens.BG_SURFACE_ALT,
                UiTokens.R_INNER,
                active ? 0 : UiTokens.HAIRLINE,
                active ? UiTokens.RIPPLE_DARK : UiTokens.RIPPLE_LIGHT));
        b.setPadding(dp(8), dp(2), dp(8), dp(2));
        b.setMinimumHeight(dp(34));
        b.setMinHeight(dp(34));
        return b;
    }

    private TextView makeStatBox(LinearLayout row, String lbl) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(8), dp(6), dp(8), dp(6));
        box.setBackground(roundBg(0xFF0C111B, 10, 0xFF1F283A));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(2), 0, dp(2), 0);

        TextView l = new TextView(this);
        l.setText(lbl);
        l.setTextSize(UiTokens.TYPE_LABEL);
        l.setTextColor(UiTokens.TXT_TERTIARY);
        TextView v = new TextView(this);
        v.setText("--");
        v.setTextSize(UiTokens.TYPE_BODY);
        v.setTextColor(UiTokens.TXT_PRIMARY);
        UiTokens.applyTabular(v, true);

        box.addView(l);
        box.addView(v);
        row.addView(box, lp);
        return v;
    }

    private void openPanel() {
        if (backdropView != null) return;
        panelOpen = true;
        if (handleView != null) handleView.setVisibility(View.GONE);

        backdropView = new FrameLayout(this);
        backdropView.setBackgroundColor(0x40000000);
        backdropView.setOnClickListener(v -> closePanel());

        DisplayMetrics dm = getResources().getDisplayMetrics();
        boolean land = dm.widthPixels > dm.heightPixels;
        int cardW = Math.min(dp(land ? 296 : 280), Math.max(dp(248), dm.widthPixels - dp(64)));

        // Minimalist matte OLED obsidian sheet (synced with UiTokens)
        sidebarCard = new LinearLayout(this);
        sidebarCard.setOrientation(LinearLayout.VERTICAL);
        sidebarCard.setPadding(dp(14), dp(land ? 10 : 14), dp(14), dp(land ? 8 : 12));
        sidebarCard.setBackground(roundBg(UiTokens.BG_PANEL, UiTokens.R_SECTION, UiTokens.HAIRLINE));
        sidebarCard.setClickable(true);

        // Minimal header: title + quiet L/R flip + close
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("Agate Turbo");
        title.setTextColor(UiTokens.TXT_PRIMARY);
        title.setTextSize(UiTokens.TYPE_TITLE);
        UiTokens.applyBold(title);
        title.setLetterSpacing(-0.01f);
        hdr.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button flipBtn = new Button(this);
        flipBtn.setText(handleOnLeft ? "L" : "R");
        flipBtn.setAllCaps(false);
        flipBtn.setTextSize(UiTokens.TYPE_LABEL);
        flipBtn.setTextColor(UiTokens.TXT_SECONDARY);
        UiTokens.applyBold(flipBtn);
        flipBtn.setBackground(UiTokens.ripple(this, UiTokens.BG_SURFACE_ALT, UiTokens.R_INNER, 0, UiTokens.RIPPLE_LIGHT));
        flipBtn.setPadding(0, 0, 0, 0);
        flipBtn.setMinWidth(dp(30));
        flipBtn.setMinimumWidth(dp(30));
        flipBtn.setMinHeight(dp(30));
        flipBtn.setMinimumHeight(dp(30));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(dp(30), dp(30));
        flp.setMargins(0, 0, dp(6), 0);
        flipBtn.setOnClickListener(v -> {
            handleOnLeft = !handleOnLeft;
            sp.edit().putBoolean("handle_on_left", handleOnLeft).apply();
            closePanelImmediate();
            if (handleView != null) try { wm.removeView(handleView); } catch (Throwable ignored) {}
            handleView = null;
            addEdgeHandle();
            openPanel();
        });
        hdr.addView(flipBtn, flp);

        Button closeBtn = new Button(this);
        closeBtn.setText("×");
        closeBtn.setTextSize(UiTokens.TYPE_TITLE);
        closeBtn.setTextColor(UiTokens.TXT_SECONDARY);
        closeBtn.setBackground(UiTokens.ripple(this, UiTokens.BG_SURFACE_ALT, UiTokens.R_INNER, 0, UiTokens.RIPPLE_LIGHT));
        closeBtn.setPadding(0, 0, 0, 0);
        closeBtn.setMinWidth(dp(30));
        closeBtn.setMinimumWidth(dp(30));
        closeBtn.setMinHeight(dp(30));
        closeBtn.setMinimumHeight(dp(30));
        hdr.addView(closeBtn, new LinearLayout.LayoutParams(dp(30), dp(30)));
        closeBtn.setOnClickListener(v -> closePanel());
        sidebarCard.addView(hdr);

        // Scrollable content body (flexes cleanly in landscape so footer never clips)
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(land ? 6 : 12), 0, dp(2));
        sv.addView(body);
        sidebarCard.addView(sv, land
                ? new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // === HERO TELEMETRY (quiet elevated surface, hairline arc gauge) ===
        LinearLayout heroRow = new LinearLayout(this);
        heroRow.setOrientation(LinearLayout.HORIZONTAL);
        heroRow.setGravity(Gravity.CENTER_VERTICAL);
        heroRow.setPadding(dp(8), dp(land ? 4 : 8), dp(8), dp(land ? 4 : 8));
        heroRow.setBackground(roundBg(UiTokens.BG_SURFACE, UiTokens.R_SECTION, UiTokens.HAIRLINE_SOFT));

        LinearLayout.LayoutParams fullCenter = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);

        // Left: Body (Game Turbo default) or CPU die
        LinearLayout leftCol = new LinearLayout(this);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        leftCol.setGravity(Gravity.CENTER_HORIZONTAL);
        cpuLblTv = new TextView(this);
        cpuLblTv.setText(ProfileStore.useBodyTemp(this) ? "BODY" : "CPU");
        cpuLblTv.setGravity(Gravity.CENTER_HORIZONTAL);
        cpuLblTv.setTextSize(UiTokens.TYPE_LABEL);
        UiTokens.applyMedium(cpuLblTv);
        cpuLblTv.setLetterSpacing(0.08f);
        cpuLblTv.setTextColor(UiTokens.TXT_TERTIARY);
        cpuTempTv = new TextView(this);
        cpuTempTv.setText("--°");
        cpuTempTv.setGravity(Gravity.CENTER_HORIZONTAL);
        cpuTempTv.setTextSize(UiTokens.TYPE_TITLE);
        cpuTempTv.setTextColor(UiTokens.TXT_PRIMARY);
        UiTokens.applyTabular(cpuTempTv, true);
        cpuBar = new UsageBarView(this, UiTokens.ACCENT, UiTokens.ACCENT);
        cpuPctTv = new TextView(this);
        cpuPctTv.setText("--%");
        cpuPctTv.setGravity(Gravity.CENTER_HORIZONTAL);
        cpuPctTv.setTextSize(UiTokens.TYPE_LABEL);
        cpuPctTv.setTextColor(UiTokens.TXT_SECONDARY);
        UiTokens.applyTabular(cpuPctTv, false);
        leftCol.addView(cpuLblTv, fullCenter);
        leftCol.addView(cpuTempTv, new LinearLayout.LayoutParams(fullCenter));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(48), dp(3));
        barLp.gravity = Gravity.CENTER_HORIZONTAL;
        barLp.setMargins(0, dp(4), 0, dp(3));
        leftCol.addView(cpuBar, barLp);
        leftCol.addView(cpuPctTv, new LinearLayout.LayoutParams(fullCenter));
        heroRow.addView(leftCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        // Center: Minimalist thin FPS/Hz arc
        heroGauge = new TurboGaugeView(this);
        heroGauge.setTelemetry(0, curHz);
        int gSize = dp(land ? 70 : 96);
        heroRow.addView(heroGauge, new LinearLayout.LayoutParams(gSize, gSize));

        // Right: Battery (Body mode default) or AP / GPU (Chip mode)
        LinearLayout rightCol = new LinearLayout(this);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setGravity(Gravity.CENTER_HORIZONTAL);
        gpuLblTv = new TextView(this);
        gpuLblTv.setText(ProfileStore.useBodyTemp(this) ? "BAT" : "AP / GPU");
        gpuLblTv.setGravity(Gravity.CENTER_HORIZONTAL);
        gpuLblTv.setTextSize(UiTokens.TYPE_LABEL);
        UiTokens.applyMedium(gpuLblTv);
        gpuLblTv.setLetterSpacing(0.08f);
        gpuLblTv.setTextColor(UiTokens.TXT_TERTIARY);
        apTempTv = new TextView(this);
        apTempTv.setText("--°");
        apTempTv.setGravity(Gravity.CENTER_HORIZONTAL);
        apTempTv.setTextSize(UiTokens.TYPE_TITLE);
        apTempTv.setTextColor(UiTokens.TXT_PRIMARY);
        UiTokens.applyTabular(apTempTv, true);
        View.OnClickListener flipUnit = v -> {
            boolean nf = !ProfileStore.useFahrenheit(OverlayService.this);
            ProfileStore.setUseFahrenheit(OverlayService.this, nf);
            toast(nf ? "Temperature: Fahrenheit (°F)" : "Temperature: Celsius (°C)");
        };
        cpuTempTv.setOnClickListener(flipUnit);
        apTempTv.setOnClickListener(flipUnit);
        gpuBar = new UsageBarView(this, UiTokens.ACCENT, UiTokens.ACCENT);
        gpuPctTv = new TextView(this);
        gpuPctTv.setText("--%");
        gpuPctTv.setGravity(Gravity.CENTER_HORIZONTAL);
        gpuPctTv.setTextSize(UiTokens.TYPE_LABEL);
        gpuPctTv.setTextColor(UiTokens.TXT_SECONDARY);
        UiTokens.applyTabular(gpuPctTv, false);
        rightCol.addView(gpuLblTv, new LinearLayout.LayoutParams(fullCenter));
        rightCol.addView(apTempTv, new LinearLayout.LayoutParams(fullCenter));
        LinearLayout.LayoutParams barLp2 = new LinearLayout.LayoutParams(dp(48), dp(3));
        barLp2.gravity = Gravity.CENTER_HORIZONTAL;
        barLp2.setMargins(0, dp(4), 0, dp(3));
        rightCol.addView(gpuBar, barLp2);
        rightCol.addView(gpuPctTv, new LinearLayout.LayoutParams(fullCenter));
        heroRow.addView(rightCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        body.addView(heroRow);

        // Quiet single-line meta strip: RAM · GPU MHz · Temp state | Boost
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(dp(2), dp(land ? 5 : 8), dp(2), dp(land ? 6 : 12));

        ramPillTv = new TextView(this);
        ramPillTv.setText("RAM --%");
        ramPillTv.setTextSize(UiTokens.TYPE_LABEL);
        ramPillTv.setTextColor(UiTokens.TXT_SECONDARY);
        UiTokens.applyTabular(ramPillTv, false);

        gpuMhzTv = new TextView(this);
        gpuMhzTv.setText(" · --MHz");
        gpuMhzTv.setTextSize(UiTokens.TYPE_LABEL);
        gpuMhzTv.setTextColor(UiTokens.TXT_SECONDARY);
        UiTokens.applyTabular(gpuMhzTv, false);

        tempBadgeTv = new TextView(this);
        tempBadgeTv.setText(" · Normal");
        tempBadgeTv.setTextSize(UiTokens.TYPE_LABEL);
        tempBadgeTv.setTextColor(UiTokens.OK);
        UiTokens.applyMedium(tempBadgeTv);

        strip.addView(ramPillTv);
        strip.addView(gpuMhzTv);
        strip.addView(tempBadgeTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button miniBoost = new Button(this);
        miniBoost.setText("Boost");
        miniBoost.setAllCaps(false);
        miniBoost.setTextSize(UiTokens.TYPE_LABEL);
        miniBoost.setTextColor(UiTokens.ACCENT);
        UiTokens.applyBold(miniBoost);
        miniBoost.setBackground(UiTokens.ripple(this, UiTokens.ACCENT_TINT, UiTokens.R_INNER, 0, UiTokens.RIPPLE_LIGHT));
        miniBoost.setPadding(dp(10), dp(2), dp(10), dp(2));
        miniBoost.setMinHeight(dp(28));
        miniBoost.setMinimumHeight(dp(28));
        miniBoost.setMinWidth(dp(52));
        miniBoost.setMinimumWidth(dp(52));
        miniBoost.setOnClickListener(v -> RootShell.EXEC.execute(() -> {
            GuardEngine.CleanResult res = GuardEngine.cleanUnnecessaryRam(OverlayService.this, currentGamePkg);
            ui.post(() -> toast(res.rootOk
                    ? ("Freed " + res.freedMb + " MB · stopped " + res.stoppedCount + " apps")
                    : "Grant root in KernelSU-Next"));
        }));
        strip.addView(miniBoost, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28)));
        body.addView(strip);

        // === SEGMENTED PROFILE CONTROL (single calm accent) ===
        String activeId = sp.getString("active_profile_id", "balanced");
        LinearLayout segWrap = new LinearLayout(this);
        segWrap.setOrientation(LinearLayout.HORIZONTAL);
        segWrap.setPadding(dp(3), dp(3), dp(3), dp(3));
        segWrap.setBackground(roundBg(UiTokens.BG_SURFACE, UiTokens.R_CONTROL, 0));
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        segLp.setMargins(0, 0, 0, dp(land ? 7 : 12));

        List<ProfileStore.Profile> profs = ProfileStore.loadAllProfiles(this);
        for (int i = 0; i < Math.min(profs.size(), 3); i++) {
            ProfileStore.Profile prof = profs.get(i);
            boolean isAct = prof.id.equals(activeId);
            Button sb = new Button(this);
            sb.setText(prof.name);
            sb.setAllCaps(false);
            sb.setTextSize(UiTokens.TYPE_LABEL);
            if (isAct) UiTokens.applyBold(sb); else UiTokens.applyMedium(sb);
            sb.setTextColor(isAct ? UiTokens.BG_CANVAS : UiTokens.TXT_SECONDARY);
            sb.setBackground(isAct
                    ? UiTokens.ripple(this, UiTokens.ACCENT, UiTokens.R_INNER, 0, UiTokens.RIPPLE_DARK)
                    : UiTokens.rippleBorderless(this, UiTokens.R_INNER));
            sb.setPadding(dp(4), dp(2), dp(4), dp(2));
            sb.setMinHeight(dp(32));
            sb.setMinimumHeight(dp(32));
            sb.setOnClickListener(v -> RootShell.EXEC.execute(() -> {
                ProfileStore.ApplyReport rep = ProfileStore.applyProfile(this, prof);
                ui.post(() -> {
                    toast(rep.message);
                    closePanelImmediate();
                    openPanel();
                });
            }));
            segWrap.addView(sb, new LinearLayout.LayoutParams(0, dp(land ? 28 : 32), 1f));
        }
        body.addView(segWrap, segLp);

        // === CLEAN BORDERLESS FLOATING APPS ROW ===
        TextView appLbl = new TextView(this);
        appLbl.setText("APPS");
        appLbl.setTextSize(UiTokens.TYPE_LABEL);
        appLbl.setLetterSpacing(0.08f);
        appLbl.setTextColor(UiTokens.TXT_TERTIARY);
        UiTokens.applyMedium(appLbl);
        appLbl.setPadding(dp(2), 0, 0, dp(land ? 4 : 8));
        body.addView(appLbl);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout appsRow = new LinearLayout(this);
        appsRow.setOrientation(LinearLayout.HORIZONTAL);
        appsRow.setPadding(0, 0, 0, dp(land ? 7 : 12));

        PackageManager pm = getPackageManager();
        Set<String> floatPkgs = ProfileStore.getFloatingPackages(this);
        int addedApps = 0;
        for (String pkg : floatPkgs) {
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                String name = pm.getApplicationLabel(ai).toString();
                LinearLayout tile = new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER_HORIZONTAL);
                LinearLayout.LayoutParams tileLp = new LinearLayout.LayoutParams(dp(50), LinearLayout.LayoutParams.WRAP_CONTENT);
                tileLp.setMargins(0, 0, dp(8), 0);

                FrameLayout iconWrap = new FrameLayout(this);
                iconWrap.setBackground(UiTokens.ripple(this, UiTokens.BG_SURFACE, UiTokens.R_CONTROL, 0, UiTokens.RIPPLE_LIGHT));
                iconWrap.setPadding(dp(5), dp(5), dp(5), dp(5));
                ImageView iv = new ImageView(this);
                iv.setImageDrawable(pm.getApplicationIcon(ai));
                int iSz = dp(land ? 26 : 30);
                int wSz = dp(land ? 36 : 42);
                iconWrap.addView(iv, new FrameLayout.LayoutParams(iSz, iSz, Gravity.CENTER));
                tile.addView(iconWrap, new LinearLayout.LayoutParams(wSz, wSz));

                TextView tv = new TextView(this);
                tv.setText(name);
                tv.setTextSize(UiTokens.TYPE_LABEL);
                tv.setTextColor(UiTokens.TXT_SECONDARY);
                tv.setSingleLine(true);
                tv.setGravity(Gravity.CENTER);
                tv.setPadding(0, dp(4), 0, 0);
                tile.addView(tv, new LinearLayout.LayoutParams(dp(50), LinearLayout.LayoutParams.WRAP_CONTENT));

                tile.setOnClickListener(v -> {
                    DisplayMetrics curDm = getResources().getDisplayMetrics();
                    final int sw = curDm.widthPixels;
                    final int sh = curDm.heightPixels;
                    closePanel();
                    RootShell.EXEC.execute(() -> {
                        boolean ok = RootShell.launchFloatingApp(pkg, sw, sh);
                        if (!ok) ui.post(() -> toast("Couldn't open floating: " + name));
                    });
                });
                appsRow.addView(tile, tileLp);
                addedApps++;
            } catch (Throwable ignored) {}
        }
        if (addedApps == 0) {
            TextView none = new TextView(this);
            none.setText("Add apps in Agate Turbo → Floating Apps");
            none.setTextSize(UiTokens.TYPE_LABEL);
            none.setTextColor(UiTokens.TXT_TERTIARY);
            appsRow.addView(none);
        }
        hsv.addView(appsRow);
        body.addView(hsv);

        // === COMPACT 4-BUTTON QUICK STRIP (no clutter) ===
        int tH = dp(land ? 29 : 34);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, tH, 1f);
        tlp.setMargins(dp(2), 0, dp(2), 0);

        LinearLayout tRow1 = new LinearLayout(this);
        tRow1.setPadding(0, 0, 0, dp(land ? 4 : 8));
        Button hudBtn = makeChip("HUD", hudVisible);
        Button crossBtn = makeChip(crossVisible ? ("Aim " + (crossStyle + 1)) : "Aim", crossVisible);
        Button hzBtn = makeChip(curHz + "Hz", curHz >= 90);
        Button dndBtn = makeChip("DND", dndOn);
        hudBtn.setOnClickListener(v -> {
            hudVisible = !hudVisible;
            sp.edit().putBoolean("hud_pill", hudVisible).apply();
            if (hudVisible) addHudPill(); else removeHudPill();
            styleChip(hudBtn, hudVisible);
        });
        crossBtn.setOnClickListener(v -> {
            if (!crossVisible) {
                crossVisible = true; crossStyle = 0; addCrosshair();
            } else if (crossStyle < 2) {
                crossStyle++;
                if (crosshairView != null) crosshairView.configure(crossStyle, 0xEE38BDF8, 12f);
            } else {
                crossVisible = false; removeCrosshair();
            }
            sp.edit().putBoolean("crosshair", crossVisible).putInt("crosshair_style", crossStyle).apply();
            crossBtn.setText(crossVisible ? ("Aim " + (crossStyle + 1)) : "Aim");
            styleChip(crossBtn, crossVisible);
        });
        hzBtn.setOnClickListener(v -> {
            curHz = (curHz >= 90) ? 60 : 120;
            sp.edit().putInt("refresh_hz", curHz).apply();
            RootShell.EXEC.execute(() -> RootShell.setRefreshRate(curHz));
            hzBtn.setText(curHz + "Hz");
            styleChip(hzBtn, curHz >= 90);
        });
        dndBtn.setOnClickListener(v -> {
            dndOn = !dndOn;
            RootShell.EXEC.execute(() -> RootShell.setDnd(dndOn));
            styleChip(dndBtn, dndOn);
        });
        hudBtn.setMinHeight(tH); hudBtn.setMinimumHeight(tH);
        crossBtn.setMinHeight(tH); crossBtn.setMinimumHeight(tH);
        hzBtn.setMinHeight(tH); hzBtn.setMinimumHeight(tH);
        dndBtn.setMinHeight(tH); dndBtn.setMinimumHeight(tH);
        tRow1.addView(hudBtn, tlp);
        tRow1.addView(crossBtn, new LinearLayout.LayoutParams(tlp));
        tRow1.addView(hzBtn, new LinearLayout.LayoutParams(tlp));
        tRow1.addView(dndBtn, new LinearLayout.LayoutParams(tlp));
        body.addView(tRow1);

        // === COLLAPSIBLE DISPLAY & MORE DRAWER (keeps default ultra-minimal) ===
        LinearLayout moreBox = new LinearLayout(this);
        moreBox.setOrientation(LinearLayout.VERTICAL);
        moreBox.setVisibility(moreOpen ? View.VISIBLE : View.GONE);
        moreBox.setPadding(0, dp(4), 0, dp(4));

        LinearLayout tRow2 = new LinearLayout(this);
        tRow2.setPadding(0, 0, 0, dp(8));
        Button colorBtn = makeChip(curColorMode == 2 ? "Saturated" : "Vivid", curColorMode == 2);
        Button brBtn = makeChip(brightLocked ? "Bri Lock" : "Bri Auto", brightLocked);
        colorBtn.setOnClickListener(v -> {
            curColorMode = (curColorMode == 2) ? 1 : 2;
            sp.edit().putInt("color_mode", curColorMode).apply();
            RootShell.EXEC.execute(() -> RootShell.setColorMode(curColorMode));
            colorBtn.setText(curColorMode == 2 ? "Saturated" : "Vivid");
            styleChip(colorBtn, curColorMode == 2);
        });
        brBtn.setOnClickListener(v -> {
            brightLocked = !brightLocked;
            RootShell.EXEC.execute(() -> RootShell.setAutoBrightness(!brightLocked));
            brBtn.setText(brightLocked ? "Bri Lock" : "Bri Auto");
            styleChip(brBtn, brightLocked);
        });
        tRow2.addView(colorBtn, new LinearLayout.LayoutParams(tlp));
        tRow2.addView(brBtn, new LinearLayout.LayoutParams(tlp));
        moreBox.addView(tRow2);

        float curSat = sp.getFloat("saturation", 1.0f);
        TextView satLbl = new TextView(this);
        satLbl.setText(String.format(Locale.US, "Vibrancy  %.2f×", curSat));
        satLbl.setTextSize(UiTokens.TYPE_LABEL);
        satLbl.setTextColor(UiTokens.TXT_SECONDARY);
        UiTokens.applyTabular(satLbl, false);
        satLbl.setPadding(dp(2), 0, 0, dp(2));
        moreBox.addView(satLbl);

        SeekBar satBar = new SeekBar(this);
        satBar.setMax(40);
        satBar.setProgress(Math.max(0, Math.min(40, Math.round((curSat - 0.90f) * 100f))));
        satBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int prog, boolean fromUser) {
                satLbl.setText(String.format(Locale.US, "Vibrancy  %.2f×", 0.90f + prog / 100f));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {
                float val = 0.90f + sb.getProgress() / 100f;
                sp.edit().putFloat("saturation", val).apply();
                RootShell.EXEC.execute(() -> RootShell.setSaturation(val));
            }
        });
        moreBox.addView(satBar);
        body.addView(moreBox);

        // Quiet single-row footer: More ⌄ | Settings | Hide
        LinearLayout fRow = new LinearLayout(this);
        fRow.setPadding(0, dp(4), 0, 0);
        fRow.setGravity(Gravity.CENTER_VERTICAL);

        Button moreBtn = makeFooterLink(moreOpen ? "Less ▴" : "More ▾");
        moreBtn.setOnClickListener(v -> {
            moreOpen = !moreOpen;
            moreBox.setVisibility(moreOpen ? View.VISIBLE : View.GONE);
            moreBtn.setText(moreOpen ? "Less ▴" : "More ▾");
        });
        Button openApp = makeFooterLink("Settings");
        openApp.setOnClickListener(v -> {
            closePanel();
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        });
        Button hideBtn = makeFooterLink(previewForced ? "Done" : "Hide");
        hideBtn.setOnClickListener(v -> {
            previewForced = false;
            closePanel();
        });
        fRow.addView(moreBtn, new LinearLayout.LayoutParams(0, dp(30), 1f));
        fRow.addView(openApp, new LinearLayout.LayoutParams(0, dp(30), 1f));
        fRow.addView(hideBtn, new LinearLayout.LayoutParams(0, dp(30), 1f));
        sidebarCard.addView(fRow);

        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                cardW, land ? (dm.heightPixels - dp(20)) : FrameLayout.LayoutParams.WRAP_CONTENT);
        slp.gravity = Gravity.CENTER_VERTICAL | (handleOnLeft ? Gravity.START : Gravity.END);
        slp.setMargins(dp(10), dp(land ? 10 : 12), dp(10), dp(land ? 10 : 12));
        backdropView.addView(sidebarCard, slp);

        panelLp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        wm.addView(backdropView, panelLp);

        // Smooth swipe-out & finger-tracking animation!
        lastCardW = cardW;
        panelClosing = false;
        backdropView.setAlpha(0f);
        sidebarCard.setTranslationX(handleOnLeft ? -cardW : cardW);
        sidebarCard.setScaleX(0.94f);
        sidebarCard.setScaleY(0.94f);
        sidebarCard.setAlpha(0.6f);

        sidebarCard.setOnTouchListener(new View.OnTouchListener() {
            float sx;
            boolean dragging = false;
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (panelClosing) return true;
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = e.getRawX();
                        dragging = false;
                        return false;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - sx;
                        boolean outward = handleOnLeft ? (dx < -dp(12)) : (dx > dp(12));
                        if (outward || dragging) {
                            dragging = true;
                            float tx = handleOnLeft ? Math.min(0f, dx) : Math.max(0f, dx);
                            sidebarCard.setTranslationX(tx);
                            float frac = Math.min(1f, Math.abs(tx) / Math.max(1f, lastCardW));
                            backdropView.setAlpha(1f - frac * 0.85f);
                            return true;
                        }
                        return false;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (dragging) {
                            float tx = Math.abs(sidebarCard.getTranslationX());
                            if (tx > lastCardW * 0.25f) {
                                closePanel();
                            } else {
                                sidebarCard.animate().translationX(0f).setDuration(180).setInterpolator(TURBO_EASE_OUT).start();
                                backdropView.animate().alpha(1f).setDuration(180).start();
                            }
                            dragging = false;
                            return true;
                        }
                        return false;
                }
                return false;
            }
        });

        backdropView.animate().alpha(1f).setDuration(220).setInterpolator(TURBO_EASE_OUT).start();
        sidebarCard.animate()
                .translationX(0f)
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(270)
                .setInterpolator(TURBO_EASE_OUT)
                .withLayer()
                .start();

        // Immediate telemetry refresh
        RootShell.EXEC.execute(() -> {
            RootShell.Telemetry t = RootShell.readTelemetry();
            ui.post(() -> updateStats(t));
        });
    }

    private void closePanel() {
        if (backdropView == null || panelClosing) return;
        panelClosing = true;
        panelOpen = false;
        final FrameLayout bd = backdropView;
        final LinearLayout sc = sidebarCard;
        final float targetX = handleOnLeft ? -Math.max(lastCardW, dp(292)) : Math.max(lastCardW, dp(292));

        bd.animate().alpha(0f).setDuration(190).setInterpolator(TURBO_EASE_IN).start();
        if (sc != null) {
            sc.animate()
                    .translationX(targetX)
                    .scaleX(0.95f)
                    .scaleY(0.95f)
                    .alpha(0.35f)
                    .setDuration(200)
                    .setInterpolator(TURBO_EASE_IN)
                    .withLayer()
                    .withEndAction(() -> finishClose(bd))
                    .start();
        } else {
            finishClose(bd);
        }
    }

    private void finishClose(FrameLayout bd) {
        if (backdropView == bd) {
            backdropView = null;
            sidebarCard = null;
        }
        panelClosing = false;
        try { wm.removeView(bd); } catch (Throwable ignored) {}
        if (handleView != null && (inGameNow || !ProfileStore.isGameOnlyMode(this) || previewForced)) {
            handleView.setAlpha(0f);
            handleView.setVisibility(View.VISIBLE);
            handleView.animate().alpha(1f).setDuration(160).start();
        }
    }

    private void closePanelImmediate() {
        panelClosing = false;
        panelOpen = false;
        if (backdropView != null) {
            try { wm.removeView(backdropView); } catch (Throwable ignored) {}
            backdropView = null;
            sidebarCard = null;
        }
    }

    private void styleChip(Button b, boolean active) {
        if (active) UiTokens.applyBold(b); else UiTokens.applyMedium(b);
        b.setTextColor(active ? UiTokens.BG_CANVAS : UiTokens.TXT_SECONDARY);
        b.setBackground(UiTokens.ripple(this,
                active ? UiTokens.ACCENT : UiTokens.BG_SURFACE_ALT,
                UiTokens.R_INNER,
                active ? 0 : UiTokens.HAIRLINE,
                active ? UiTokens.RIPPLE_DARK : UiTokens.RIPPLE_LIGHT));
    }

    private Button makeFooterLink(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(UiTokens.TYPE_LABEL);
        b.setTextColor(UiTokens.TXT_SECONDARY);
        UiTokens.applyMedium(b);
        b.setBackground(UiTokens.rippleBorderless(this, UiTokens.R_INNER));
        b.setPadding(0, 0, 0, 0);
        b.setMinHeight(dp(30));
        b.setMinimumHeight(dp(30));
        return b;
    }

    private void updateStats(RootShell.Telemetry t) {
        boolean useF = ProfileStore.useFahrenheit(this);
        boolean useBody = ProfileStore.useBodyTemp(this);
        double bodyVal = t.tempBoard > 0 ? t.tempBoard : t.tempBat;
        if (backdropView != null && heroGauge != null) {
            heroGauge.setTelemetry(t.fps, curHz);
            if (useBody) {
                if (cpuLblTv != null) cpuLblTv.setText("BODY");
                if (gpuLblTv != null) gpuLblTv.setText("BAT");
                if (cpuTempTv != null) cpuTempTv.setText(ProfileStore.fmtTemp(bodyVal, useF, true));
                if (apTempTv != null) apTempTv.setText(ProfileStore.fmtTemp(t.tempBat, useF, true));
            } else {
                if (cpuLblTv != null) cpuLblTv.setText("CPU");
                if (gpuLblTv != null) gpuLblTv.setText("AP / GPU");
                if (cpuTempTv != null) cpuTempTv.setText(ProfileStore.fmtTemp(t.tempCpu, useF, true));
                if (apTempTv != null) apTempTv.setText(ProfileStore.fmtTemp(t.tempAp > 0 ? t.tempAp : t.tempBat, useF, true));
            }
            if (cpuBar != null) cpuBar.setPercent(t.cpuPct);
            if (gpuBar != null) gpuBar.setPercent(t.gpuLoad);
            if (cpuPctTv != null) cpuPctTv.setText(t.cpuPct + "%");
            if (gpuPctTv != null) gpuPctTv.setText(t.gpuLoad + "%");
            if (ramPillTv != null) ramPillTv.setText("RAM " + t.ramPct + "%");
            if (gpuMhzTv != null) gpuMhzTv.setText(" · " + t.gpuMhz + "MHz");
            if (tempBadgeTv != null) {
                if (bodyVal >= 42.0 || t.tempBat >= 42.0 || t.tempCpu >= 82.0) {
                    tempBadgeTv.setText(" · Hot");
                    tempBadgeTv.setTextColor(UiTokens.DANGER);
                } else if (bodyVal >= 39.5 || t.tempBat >= 39.5 || t.tempCpu >= 70.0) {
                    tempBadgeTv.setText(" · Warm");
                    tempBadgeTv.setTextColor(UiTokens.WARN);
                } else {
                    tempBadgeTv.setText(" · Normal");
                    tempBadgeTv.setTextColor(UiTokens.OK);
                }
            }
        }
        if (hudPill != null) {
            String fTxt = t.fps > 0 ? (t.fps + " FPS · ") : "";
            hudPill.setText(fTxt + t.gpuLoad + "% · " + ProfileStore.fmtTemp(useBody ? bodyVal : t.tempCpu, useF, true));
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onDestroy() {
        running = false;
        ui.removeCallbacksAndMessages(null);
        closePanelImmediate();
        removeHudPill();
        removeCrosshair();
        if (handleView != null) {
            try { wm.removeView(handleView); } catch (Throwable ignored) {}
            handleView = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
