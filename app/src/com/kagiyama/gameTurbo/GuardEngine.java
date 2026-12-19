package com.kagiyama.gameTurbo;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class GuardEngine {
    private static final String SELF_PKG = "com.kagiyama.gameTurbo";
    private static final String KEY_SHIELDED = "guard_shielded_pkgs";

    private static final Set<String> HARD_LOCKED = new HashSet<>();
    private static final Set<String> CRUCIAL = new HashSet<>();
    private static final Pattern PS_ROW = Pattern.compile("^\\s*(\\d+)\\s+(\\d+)\\s+(\\d+)\\s+(.+)$");
    private static final Pattern MEM_NUM = Pattern.compile("^([A-Za-z()_]+):\\s*(\\d+)\\s*kB");

    static {
        HARD_LOCKED.add(SELF_PKG);
        HARD_LOCKED.add("com.yakuzokai.processguard");
        HARD_LOCKED.add("android");
        HARD_LOCKED.add("com.android.systemui");
        HARD_LOCKED.add("com.android.phone");
        HARD_LOCKED.add("com.android.providers.settings");
        HARD_LOCKED.add("com.android.networkstack");
        HARD_LOCKED.add("com.android.networkstack.tethering");
        HARD_LOCKED.add("com.android.se");
        HARD_LOCKED.add("com.android.shell");
        HARD_LOCKED.add("com.android.inputdevices");

        CRUCIAL.add("com.miui.home");
        CRUCIAL.add("com.google.android.gms");
        CRUCIAL.add("com.android.vending");
        CRUCIAL.add("com.google.android.gsf");
        CRUCIAL.add("com.android.nfc");
        CRUCIAL.add("com.android.bluetooth");
        CRUCIAL.add("com.miui.securitycenter");
        CRUCIAL.add("com.miui.powerkeeper");
        CRUCIAL.add("com.xiaomi.joyose");
        CRUCIAL.add("com.rifsxd.ksunext");
    }

    public static final class AppProc {
        public String pkg;
        public String label;
        public Drawable icon;
        public int rssMb;
        public float cpuPct;
        public boolean shielded;
        public boolean isHog;
        public boolean isGame;
        public String reason = "";
    }

    public static final class Snapshot {
        public boolean rootOk = false;
        public int memTotalMb = 0, memAvailMb = 0;
        public int swapTotalMb = 0, swapFreeMb = 0;
        public final List<AppProc> running = new ArrayList<>();
        public final List<AppProc> hogs = new ArrayList<>();
        public final List<AppProc> shielded = new ArrayList<>();
    }

    public static final class CleanResult {
        public boolean rootOk = false;
        public int stoppedCount = 0;
        public int freedMb = 0;
        public String keptLabel = "";
    }

    private GuardEngine() {}

    public static Set<String> getShielded(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(ProfileStore.PREFS, Context.MODE_PRIVATE);
        Set<String> s = sp.getStringSet(KEY_SHIELDED, null);
        if (s == null) {
            // Seed with user's games & floating apps so Smart Boost never closes them
            Set<String> seed = new HashSet<>();
            seed.addAll(ProfileStore.getGamePackages(ctx));
            seed.addAll(ProfileStore.getFloatingPackages(ctx));
            sp.edit().putStringSet(KEY_SHIELDED, seed).apply();
            return seed;
        }
        return new HashSet<>(s);
    }

    public static void toggleShielded(Context ctx, String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        Set<String> s = getShielded(ctx);
        if (s.contains(pkg)) s.remove(pkg);
        else s.add(pkg);
        ctx.getSharedPreferences(ProfileStore.PREFS, Context.MODE_PRIVATE)
                .edit().putStringSet(KEY_SHIELDED, s).apply();
    }

    private static boolean isProtectedCore(String pkg, ApplicationInfo ai) {
        if (HARD_LOCKED.contains(pkg) || CRUCIAL.contains(pkg)) return true;
        if (pkg.contains("inputmethod") || pkg.contains("launcher")) return true;
        if (ai != null) {
            int sys = ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP);
            if (sys != 0) {
                // Allow cleaning heavy consumer system apps like Gmail / Chrome / YouTube
                if (!pkg.equals("com.google.android.gm")
                        && !pkg.equals("com.android.chrome")
                        && !pkg.equals("com.google.android.youtube")
                        && !pkg.equals("com.miui.cloudservice")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isGame(ApplicationInfo ai, Set<String> libGames) {
        if (libGames.contains(ai.packageName)) return true;
        if (ai.category == ApplicationInfo.CATEGORY_GAME) return true;
        return (ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0;
    }

    public static Snapshot scan(Context ctx) {
        Snapshot snap = new Snapshot();
        PackageManager pm = ctx.getPackageManager();
        Set<String> shieldSet = getShielded(ctx);
        Set<String> libGames = ProfileStore.getGamePackages(ctx);
        Map<String, ApplicationInfo> installed = new HashMap<>();
        try {
            for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
                installed.put(ai.packageName, ai);
            }
        } catch (Throwable ignored) {}

        String cmd = "cat /proc/meminfo; echo '===PS==='; ps -A -o PID,UID,RSS,ARGS; echo '===TOP==='; top -n 1 -b -m 60 2>/dev/null";
        RootShell.Result r = RootShell.run(cmd);
        if (!r.ok() || r.out.isEmpty()) return snap;
        snap.rootOk = true;

        String[] parts = r.out.split("===PS===");
        parseMem(parts[0], snap);

        Map<Integer, Float> cpuByPid = new HashMap<>();
        String psBlock = "";
        if (parts.length > 1) {
            String[] pt = parts[1].split("===TOP===");
            psBlock = pt[0];
            if (pt.length > 1) parseTop(pt[1], cpuByPid);
        }

        Map<String, AppProc> grouped = new LinkedHashMap<>();
        for (String line : psBlock.split("\n")) {
            Matcher m = PS_ROW.matcher(line);
            if (!m.matches()) continue;
            int pid; long rssKb;
            try {
                pid = Integer.parseInt(m.group(1));
                rssKb = Long.parseLong(m.group(3));
            } catch (Throwable t) { continue; }
            String args = m.group(4).trim();
            String pkg = args.split("\\s+")[0];
            int colon = pkg.indexOf(':');
            if (colon > 0) pkg = pkg.substring(0, colon);
            ApplicationInfo ai = installed.get(pkg);
            if (ai == null) continue;
            if (isProtectedCore(pkg, ai)) continue;

            AppProc ap = grouped.get(pkg);
            if (ap == null) {
                ap = new AppProc();
                ap.pkg = pkg;
                try { ap.label = pm.getApplicationLabel(ai).toString(); } catch (Throwable t) { ap.label = pkg; }
                try { ap.icon = pm.getApplicationIcon(ai); } catch (Throwable ignored) {}
                ap.isGame = isGame(ai, libGames);
                ap.shielded = shieldSet.contains(pkg) || ap.isGame;
                grouped.put(pkg, ap);
            }
            ap.rssMb += Math.round(rssKb / 1024f);
            Float c = cpuByPid.get(pid);
            if (c != null) ap.cpuPct += c;
        }

        Set<String> seenRunning = new HashSet<>(grouped.keySet());
        for (AppProc ap : grouped.values()) {
            if (!ap.shielded && (ap.rssMb >= 140 || ap.cpuPct >= 4.0f)) {
                ap.isHog = true;
                ap.reason = ap.cpuPct >= 4.0f
                        ? String.format(Locale.US, "CPU %.0f%%", ap.cpuPct)
                        : (ap.rssMb + " MB");
                snap.hogs.add(ap);
            }
            snap.running.add(ap);
            if (ap.shielded) snap.shielded.add(ap);
        }

        // Also show shielded apps even when not currently running
        for (String pkg : shieldSet) {
            if (seenRunning.contains(pkg)) continue;
            ApplicationInfo ai = installed.get(pkg);
            if (ai == null) continue;
            AppProc ap = new AppProc();
            ap.pkg = pkg;
            try { ap.label = pm.getApplicationLabel(ai).toString(); } catch (Throwable t) { ap.label = pkg; }
            try { ap.icon = pm.getApplicationIcon(ai); } catch (Throwable ignored) {}
            ap.isGame = isGame(ai, libGames);
            ap.shielded = true;
            ap.reason = "Stopped";
            snap.shielded.add(ap);
        }

        Comparator<AppProc> sort = (a, b) -> {
            int sc = Float.compare(b.rssMb + b.cpuPct * 30f, a.rssMb + a.cpuPct * 30f);
            return sc != 0 ? sc : a.label.compareToIgnoreCase(b.label);
        };
        Collections.sort(snap.hogs, sort);
        Collections.sort(snap.running, sort);
        Collections.sort(snap.shielded, sort);
        return snap;
    }

    public static boolean stopApp(String pkg) {
        if (pkg == null || !pkg.matches("^[A-Za-z0-9_.]+$")) return false;
        if (HARD_LOCKED.contains(pkg)) return false;
        return RootShell.run("am force-stop " + pkg).ok();
    }

    public static CleanResult cleanUnnecessaryRam(Context ctx, String fgOverride) {
        CleanResult res = new CleanResult();
        Snapshot snap = scan(ctx);
        if (!snap.rootOk) return res;
        res.rootOk = true;

        int beforeAvail = snap.memAvailMb;
        String fg = (fgOverride != null && !fgOverride.isEmpty()) ? fgOverride : RootShell.getTopPackage();
        if (!fg.isEmpty()) {
            try {
                ApplicationInfo ai = ctx.getPackageManager().getApplicationInfo(fg, 0);
                res.keptLabel = ctx.getPackageManager().getApplicationLabel(ai).toString();
            } catch (Throwable t) { res.keptLabel = fg; }
        }

        Set<String> protectedSet = getShielded(ctx);
        protectedSet.addAll(ProfileStore.getGamePackages(ctx));
        protectedSet.addAll(ProfileStore.getFloatingPackages(ctx));

        List<String> toStop = new ArrayList<>();
        for (AppProc ap : snap.running) {
            if (ap.pkg.equals(fg) || ap.shielded || protectedSet.contains(ap.pkg)) continue;
            if (!ap.pkg.matches("^[A-Za-z0-9_.]+$")) continue;
            toStop.add(ap.pkg);
        }

        StringBuilder sb = new StringBuilder();
        for (String p : toStop) {
            sb.append("am force-stop ").append(p).append(" 2>/dev/null; ");
        }
        sb.append("am kill-all >/dev/null 2>&1; ");
        sb.append("sync; echo 1 > /proc/sys/vm/drop_caches 2>/dev/null; ");
        sb.append("cat /proc/meminfo");

        RootShell.Result r = RootShell.run(sb.toString());
        res.stoppedCount = toStop.size();
        Snapshot after = new Snapshot();
        parseMem(r.out, after);
        res.freedMb = Math.max(0, after.memAvailMb - beforeAvail);
        return res;
    }

    private static void parseMem(String raw, Snapshot snap) {
        if (raw == null) return;
        for (String line : raw.split("\n")) {
            Matcher m = MEM_NUM.matcher(line.trim());
            if (!m.find()) continue;
            String k = m.group(1);
            int mb = (int) (Long.parseLong(m.group(2)) / 1024L);
            switch (k) {
                case "MemTotal": snap.memTotalMb = mb; break;
                case "MemAvailable": snap.memAvailMb = mb; break;
                case "SwapTotal": snap.swapTotalMb = mb; break;
                case "SwapFree": snap.swapFreeMb = mb; break;
            }
        }
    }

    private static void parseTop(String raw, Map<Integer, Float> cpuByPid) {
        boolean started = false;
        for (String line : raw.split("\n")) {
            String t = line.trim();
            if (t.startsWith("PID ")) { started = true; continue; }
            if (!started || t.isEmpty()) continue;
            String[] cols = t.split("\\s+");
            if (cols.length < 10) continue;
            try {
                int pid = Integer.parseInt(cols[0]);
                // Toybox top: PID USER PR NI VIRT RES SHR S %CPU %MEM TIME+ ARGS
                String cpuStr = cols[8].replace("%", "");
                float cpu = Float.parseFloat(cpuStr);
                if (cpu > 0f) cpuByPid.put(pid, cpu);
            } catch (Throwable ignored) {}
        }
    }
}
