package com.kagiyama.gameTurbo;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ProfileStore {
    public static final String PREFS = "agate_turbo_prefs";
    public static final String MODULE_CFG = "/data/adb/agate_gpu_smooth.conf";
    public static final String MODULE_SCRIPT = "/data/adb/modules/agate_gpu_smooth/service.sh";
    public static final String SCHEMA = "agate-turbo/v1";

    public static final class Profile {
        public String id = "balanced";
        public String name = "Balanced";
        public String author = "builtin";
        public String targetDevice = "agate/amber (MT6893)";
        public String notes = "";
        public int autoReassert = 1;
        public int gxGameMode = 1;
        public int gedSmartBoost = 1;
        public int boostGpuEnable = 1;
        public int fbThreshold = 70;
        public int loadingStep = 8;
        public int timerMargin = 40;
        public int dvfsPeriod = 50;
        public int cpuUpUs = 500;
        public int cpuDownUs = 4000;
        public int gpuBoostLevel = -1;
        public int customBoostOpp = 40;
        public int colorMode = 2;
        public float saturation = 1.0f;
        public int refreshHz = 120;
        public boolean lockBrightness = false;
        public boolean enableDnd = false;
        public boolean showHudPill = false;
        public boolean showCrosshair = false;
        public Map<String, String> customSysfs = new LinkedHashMap<>();
        public List<String> killPackages = new ArrayList<>();

        public JSONObject toJson() throws Exception {
            JSONObject j = new JSONObject();
            j.put("schema", SCHEMA);
            j.put("id", id);
            j.put("name", name);
            j.put("author", author);
            j.put("targetDevice", targetDevice);
            j.put("notes", notes);

            JSONObject m = new JSONObject();
            m.put("autoReassert", autoReassert);
            m.put("gxGameMode", gxGameMode);
            m.put("gedSmartBoost", gedSmartBoost);
            m.put("boostGpuEnable", boostGpuEnable);
            m.put("fbThreshold", fbThreshold);
            m.put("loadingStep", loadingStep);
            m.put("timerMargin", timerMargin);
            m.put("dvfsPeriod", dvfsPeriod);
            m.put("cpuUpUs", cpuUpUs);
            m.put("cpuDownUs", cpuDownUs);
            m.put("gpuBoostLevel", gpuBoostLevel);
            m.put("customBoostOpp", customBoostOpp);
            j.put("agateGpuModule", m);

            JSONObject d = new JSONObject();
            d.put("colorMode", colorMode);
            d.put("saturation", Math.round(saturation * 100f) / 100.0);
            d.put("refreshHz", refreshHz);
            d.put("lockBrightness", lockBrightness);
            d.put("enableDnd", enableDnd);
            d.put("showHudPill", showHudPill);
            d.put("showCrosshair", showCrosshair);
            j.put("displayAndOverlay", d);

            JSONObject sys = new JSONObject();
            for (Map.Entry<String, String> e : customSysfs.entrySet()) {
                sys.put(e.getKey(), e.getValue());
            }
            j.put("customSysfs", sys);

            JSONArray kill = new JSONArray();
            for (String p : killPackages) kill.put(p);
            j.put("killPackages", kill);
            return j;
        }

        public static Profile fromJson(String jsonStr) throws Exception {
            JSONObject j = new JSONObject(jsonStr);
            String schema = j.optString("schema", "");
            if (!schema.isEmpty() && !schema.startsWith("agate-turbo/")) {
                throw new IllegalArgumentException("Unsupported profile schema: " + schema);
            }
            Profile p = new Profile();
            p.id = sanitizeId(j.optString("id", "custom_" + System.currentTimeMillis() % 10000));
            p.name = j.optString("name", p.id);
            if (p.name.length() > 40) p.name = p.name.substring(0, 40);
            p.author = j.optString("author", "user");
            p.targetDevice = j.optString("targetDevice", "any");
            p.notes = j.optString("notes", "");

            JSONObject m = j.optJSONObject("agateGpuModule");
            if (m != null) {
                p.autoReassert = clamp(m.optInt("autoReassert", 1), 0, 1);
                p.gxGameMode = clamp(m.optInt("gxGameMode", 1), 0, 1);
                p.gedSmartBoost = clamp(m.optInt("gedSmartBoost", 1), 0, 1);
                p.boostGpuEnable = clamp(m.optInt("boostGpuEnable", 1), 0, 1);
                p.fbThreshold = clamp(m.optInt("fbThreshold", 70), 30, 95);
                p.loadingStep = clamp(m.optInt("loadingStep", 8), 1, 20);
                p.timerMargin = clamp(m.optInt("timerMargin", 40), 10, 80);
                p.dvfsPeriod = clamp(m.optInt("dvfsPeriod", 50), 20, 150);
                p.cpuUpUs = clamp(m.optInt("cpuUpUs", 500), 250, 4000);
                p.cpuDownUs = clamp(m.optInt("cpuDownUs", 4000), 1000, 30000);
                p.gpuBoostLevel = clamp(m.optInt("gpuBoostLevel", -1), -1, 100);
                p.customBoostOpp = clamp(m.optInt("customBoostOpp", 40), 0, 40);
            }

            JSONObject d = j.optJSONObject("displayAndOverlay");
            if (d != null) {
                p.colorMode = clamp(d.optInt("colorMode", 2), 1, 3);
                p.saturation = (float) Math.max(0.8, Math.min(1.5, d.optDouble("saturation", 1.0)));
                p.refreshHz = d.optInt("refreshHz", 120) >= 90 ? 120 : 60;
                p.lockBrightness = d.optBoolean("lockBrightness", false);
                p.enableDnd = d.optBoolean("enableDnd", false);
                p.showHudPill = d.optBoolean("showHudPill", false);
                p.showCrosshair = d.optBoolean("showCrosshair", false);
            }

            JSONObject sys = j.optJSONObject("customSysfs");
            if (sys != null) {
                Iterator<String> it = sys.keys();
                while (it.hasNext()) {
                    String path = it.next();
                    String val = sys.optString(path, "").trim();
                    if (isSafeSysfsPath(path) && isSafeSysfsVal(val)) {
                        p.customSysfs.put(path, val);
                    }
                }
            }

            JSONArray kill = j.optJSONArray("killPackages");
            if (kill != null) {
                for (int i = 0; i < kill.length(); i++) {
                    String pkg = kill.optString(i, "").trim();
                    if (pkg.matches("^[A-Za-z0-9_.]+$")) p.killPackages.add(pkg);
                }
            }
            return p;
        }
    }

    public static final class ApplyReport {
        public boolean moduleApplied = false;
        public int sysfsApplied = 0;
        public int sysfsSkipped = 0;
        public String message = "";
    }

    private ProfileStore() {}

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    public static String sanitizeId(String raw) {
        String s = raw.toLowerCase().replaceAll("[^a-z0-9_-]", "_");
        return s.isEmpty() ? "custom" : (s.length() > 32 ? s.substring(0, 32) : s);
    }

    public static boolean isSafeSysfsPath(String path) {
        if (path == null) return false;
        if (!path.startsWith("/sys/") && !path.startsWith("/proc/")) return false;
        if (path.contains("..") || path.contains(";") || path.contains(" ") || path.contains("'") || path.contains("\"")) return false;
        // Refuse dangerous nodes (thermal disable, battery limit disable, block devices, rq/sysrq)
        String low = path.toLowerCase();
        if (low.contains("thermal") && (low.contains("disable") || low.contains("mode") || low.contains("limit_table"))) return false;
        if (low.contains("gpufreq_limit_table") || low.contains("sysrq") || low.contains("drop_caches")) return false;
        return path.matches("^/(sys|proc)/[A-Za-z0-9_./-]+$");
    }

    public static boolean isSafeSysfsVal(String val) {
        return val != null && !val.isEmpty() && val.length() <= 32 && val.matches("^[A-Za-z0-9_ .-]+$");
    }

    public static Profile builtin(String id) {
        Profile p = new Profile();
        if ("stock".equals(id)) {
            p.id = "stock";
            p.name = "Stock";
            p.notes = "OEM MT6893 defaults";
            p.autoReassert = 0;
            p.gxGameMode = 0;
            p.gedSmartBoost = 0;
            p.boostGpuEnable = 0;
            p.fbThreshold = 80;
            p.loadingStep = 4;
            p.timerMargin = 30;
            p.dvfsPeriod = 100;
            p.cpuUpUs = 1000;
            p.cpuDownUs = 1000;
            p.gpuBoostLevel = -1;
            p.customBoostOpp = 40;
            p.colorMode = 1;
            p.saturation = 1.0f;
            p.refreshHz = 120;
        } else if ("gaming".equals(id)) {
            p.id = "gaming";
            p.name = "Gaming";
            p.notes = "Fast ramp & 16 ms A78 hold for MLBB / Wild Rift";
            p.autoReassert = 1;
            p.gxGameMode = 1;
            p.gedSmartBoost = 1;
            p.boostGpuEnable = 1;
            p.fbThreshold = 60;
            p.loadingStep = 12;
            p.timerMargin = 50;
            p.dvfsPeriod = 30;
            p.cpuUpUs = 500;
            p.cpuDownUs = 16000;
            p.gpuBoostLevel = 20;
            p.customBoostOpp = 35;
            p.colorMode = 2;
            p.saturation = 1.0f;
            p.refreshHz = 120;
            p.killPackages.add("com.google.android.gm");
            p.killPackages.add("com.miui.cloudservice");
        } else {
            p.id = "balanced";
            p.name = "Balanced";
            p.notes = "Smooth daily + light gaming (recommended)";
            p.autoReassert = 1;
            p.gxGameMode = 1;
            p.gedSmartBoost = 1;
            p.boostGpuEnable = 1;
            p.fbThreshold = 70;
            p.loadingStep = 8;
            p.timerMargin = 40;
            p.dvfsPeriod = 50;
            p.cpuUpUs = 500;
            p.cpuDownUs = 4000;
            p.gpuBoostLevel = -1;
            p.customBoostOpp = 40;
            p.colorMode = 2;
            p.saturation = 1.0f;
            p.refreshHz = 120;
        }
        return p;
    }

    public static List<Profile> loadAllProfiles(Context ctx) {
        List<Profile> list = new ArrayList<>();
        list.add(builtin("stock"));
        list.add(builtin("balanced"));
        list.add(builtin("gaming"));
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString("custom_profiles_json", "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                list.add(Profile.fromJson(arr.getJSONObject(i).toString()));
            }
        } catch (Throwable ignored) {}
        return list;
    }

    public static void saveCustomProfile(Context ctx, Profile p) throws Exception {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray arr;
        try { arr = new JSONArray(sp.getString("custom_profiles_json", "[]")); }
        catch (Throwable t) { arr = new JSONArray(); }
        JSONArray out = new JSONArray();
        boolean replaced = false;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.getJSONObject(i);
            if (p.id.equals(obj.optString("id"))) {
                out.put(p.toJson());
                replaced = true;
            } else {
                out.put(obj);
            }
        }
        if (!replaced) out.put(p.toJson());
        sp.edit().putString("custom_profiles_json", out.toString()).apply();
    }

    public static void deleteCustomProfile(Context ctx, String id) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            JSONArray arr = new JSONArray(sp.getString("custom_profiles_json", "[]"));
            JSONArray out = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                if (!id.equals(obj.optString("id"))) out.put(obj);
            }
            sp.edit().putString("custom_profiles_json", out.toString()).apply();
        } catch (Throwable ignored) {}
    }

    public static ApplyReport applyProfile(Context ctx, Profile p) {
        ApplyReport rep = new ApplyReport();
        StringBuilder sb = new StringBuilder();
        sb.append("if [ -f ").append(MODULE_SCRIPT).append(" ]; then\n");
        sb.append("  cat << 'EOF_ATCFG' > ").append(MODULE_CFG).append("\n");
        sb.append("PROFILE=").append(sanitizeId(p.id)).append("\n");
        sb.append("AUTO_REASSERT=").append(p.autoReassert).append("\n");
        sb.append("GX_GAME_MODE=").append(p.gxGameMode).append("\n");
        sb.append("GED_SMART_BOOST=").append(p.gedSmartBoost).append("\n");
        sb.append("BOOST_GPU_ENABLE=").append(p.boostGpuEnable).append("\n");
        sb.append("G_FB_DVFS_THRESHOLD=").append(p.fbThreshold).append("\n");
        sb.append("LOADING_BASE_DVFS_STEP=").append(p.loadingStep).append("\n");
        sb.append("TIMER_BASE_DVFS_MARGIN=").append(p.timerMargin).append("\n");
        sb.append("DVFS_PERIOD=").append(p.dvfsPeriod).append("\n");
        sb.append("CPU_UP_RATE_LIMIT_US=").append(p.cpuUpUs).append("\n");
        sb.append("CPU_DOWN_RATE_LIMIT_US=").append(p.cpuDownUs).append("\n");
        sb.append("GPU_BOOST_LEVEL=").append(p.gpuBoostLevel).append("\n");
        sb.append("CUSTOM_BOOST_GPU_FREQ=").append(p.customBoostOpp).append("\n");
        sb.append("EOF_ATCFG\n");
        sb.append("  chmod 600 ").append(MODULE_CFG).append("\n");
        sb.append("  sh ").append(MODULE_SCRIPT).append(" --now\n");
        sb.append("  echo MOD_OK=1\n");
        sb.append("else\n");
        sb.append("  echo MOD_OK=0\n");
        sb.append("fi\n");

        // Portable customSysfs writes (works on ANY rooted phone!)
        for (Map.Entry<String, String> e : p.customSysfs.entrySet()) {
            String path = e.getKey();
            String val = e.getValue();
            if (!isSafeSysfsPath(path) || !isSafeSysfsVal(val)) {
                sb.append("echo SYS_SKIP\n");
                continue;
            }
            sb.append("if [ -e '").append(path).append("' ]; then echo '").append(val)
              .append("' > '").append(path).append("' 2>/dev/null && echo SYS_OK || echo SYS_SKIP; else echo SYS_SKIP; fi\n");
        }

        // Note: Do NOT override screen_optimize_mode or SurfaceFlinger saturation
        // when switching performance profiles so the user's display colors are preserved.

        RootShell.Result r = RootShell.run(sb.toString());
        for (String line : r.out.split("\n")) {
            if ("MOD_OK=1".equals(line.trim())) rep.moduleApplied = true;
            else if ("SYS_OK".equals(line.trim())) rep.sysfsApplied++;
            else if ("SYS_SKIP".equals(line.trim())) rep.sysfsSkipped++;
        }

        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        sp.edit()
                .putString("active_profile_id", p.id)
                .apply();

        rep.message = rep.moduleApplied
                ? ("Applied " + p.name + " (module + " + rep.sysfsApplied + " custom)")
                : ("Applied " + p.name + " (" + rep.sysfsApplied + " applied, " + rep.sysfsSkipped + " skipped on " + Build.DEVICE + ")");
        return rep;
    }

    public static Set<String> getGamePackages(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> def = new LinkedHashSet<>();
        def.add("com.mobile.legends");
        def.add("com.riotgames.league.wildrift");
        def.add("com.roblox.client");
        def.add("com.mojang.minecraftpe");
        def.add("com.playgta5.launcher");
        return new LinkedHashSet<>(sp.getStringSet("game_packages", def));
    }

    public static void setGamePackages(Context ctx, Set<String> pkgs) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putStringSet("game_packages", pkgs).apply();
    }

    public static Set<String> getKillPackages(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> def = new LinkedHashSet<>();
        def.add("com.google.android.gm");
        def.add("com.miui.cloudservice");
        return new LinkedHashSet<>(sp.getStringSet("kill_packages", def));
    }

    public static void setKillPackages(Context ctx, Set<String> pkgs) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putStringSet("kill_packages", pkgs).apply();
    }

    public static Set<String> getFloatingPackages(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> def = new LinkedHashSet<>();
        def.add("com.facebook.orca");
        def.add("com.whatsapp");
        def.add("org.telegram.messenger");
        def.add("com.discord");
        def.add("com.brave.browser");
        def.add("com.miui.notes");
        return new LinkedHashSet<>(sp.getStringSet("floating_packages", def));
    }

    public static void setFloatingPackages(Context ctx, Set<String> pkgs) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putStringSet("floating_packages", pkgs).apply();
    }

    public static boolean isGameOnlyMode(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("game_only_mode", true);
    }

    public static void setGameOnlyMode(Context ctx, boolean gameOnly) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean("game_only_mode", gameOnly).apply();
    }

    public static boolean useFahrenheit(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("use_fahrenheit", false);
    }

    public static void setUseFahrenheit(Context ctx, boolean useF) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean("use_fahrenheit", useF).apply();
    }

    public static boolean useBodyTemp(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("use_body_temp", true);
    }

    public static void setUseBodyTemp(Context ctx, boolean useBody) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean("use_body_temp", useBody).apply();
    }

    public static String fmtTemp(double celsius, boolean useF, boolean withUnit) {
        if (celsius <= 0) return withUnit ? (useF ? "--°F" : "--°C") : "--°";
        double val = useF ? (celsius * 9.0 / 5.0 + 32.0) : celsius;
        return Math.round(val) + (withUnit ? (useF ? "°F" : "°C") : "°");
    }
}
