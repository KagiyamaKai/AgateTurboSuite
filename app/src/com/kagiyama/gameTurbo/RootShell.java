package com.kagiyama.gameTurbo;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RootShell {
    public static final ExecutorService EXEC = Executors.newSingleThreadExecutor();

    public static final class Result {
        public final int code;
        public final String out;
        public final String err;

        public Result(int code, String out, String err) {
            this.code = code;
            this.out = out == null ? "" : out;
            this.err = err == null ? "" : err;
        }

        public boolean ok() {
            return code == 0;
        }
    }

    public static final class Telemetry {
        public String device = "";
        public String gpuInfo = "";
        public int gpuMhz = 0;
        public int gpuOpp = -1;
        public int gpuLoad = 0;
        public int cpuPct = 0;
        public int ramPct = 0;
        public int fps = 0;
        public double cpuL = 0, cpuB = 0, cpuP = 0;
        public double tempCpu = 0, tempAp = 0, tempBat = 0, tempBoard = 0;
        public int memAvailMb = 0, memTotalMb = 0;
        public int refreshHz = 60;
        public int colorMode = 1;
        public boolean hasModule = false;
        public boolean guardRunning = false;
        public boolean isRooted = false;
        public String activeProfile = "balanced";
    }

    private static long prevCpuTotal = 0;
    private static long prevCpuIdle = 0;

    private RootShell() {}

    public static Result run(String cmd) {
        Process p = null;
        try {
            p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
            StringBuilder out = new StringBuilder();
            StringBuilder err = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (out.length() > 0) out.append('\n');
                    out.append(line);
                }
            }
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getErrorStream()))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (err.length() > 0) err.append('\n');
                    err.append(line);
                }
            }
            int code = p.waitFor();
            return new Result(code, out.toString(), err.toString());
        } catch (Throwable t) {
            return new Result(-1, "", t.getMessage());
        } finally {
            if (p != null) p.destroy();
        }
    }

    public static boolean hasRoot() {
        Result r = run("id -u");
        return r.ok() && "0".equals(r.out.trim());
    }

    public static Telemetry readTelemetry() {
        Telemetry t = new Telemetry();
        String script =
                "echo DEV=$(getprop ro.product.device)\n" +
                "echo GI=$(cat /sys/class/misc/mali0/device/gpuinfo 2>/dev/null)\n" +
                "echo GF=$(cat /sys/kernel/ged/hal/current_freqency 2>/dev/null)\n" +
                "echo GU=$(cat /sys/kernel/ged/hal/gpu_utilization 2>/dev/null)\n" +
                "echo C0=$(cat /sys/devices/system/cpu/cpufreq/policy0/scaling_cur_freq 2>/dev/null)\n" +
                "echo C4=$(cat /sys/devices/system/cpu/cpufreq/policy4/scaling_cur_freq 2>/dev/null)\n" +
                "echo C7=$(cat /sys/devices/system/cpu/cpufreq/policy7/scaling_cur_freq 2>/dev/null)\n" +
                "for z in /sys/class/thermal/thermal_zone*; do\n" +
                "  ty=$(cat \"$z/type\" 2>/dev/null)\n" +
                "  case \"$ty\" in\n" +
                "    mtktscpu|cpu-therm|soc_thermal) echo TC=$(cat \"$z/temp\" 2>/dev/null) ;;\n" +
                "    mtktsAP|ap_therm) echo TA=$(cat \"$z/temp\" 2>/dev/null) ;;\n" +
                "    battery) echo TB=$(cat \"$z/temp\" 2>/dev/null) ;;\n" +
                "    quiet_therm) echo TQ=$(cat \"$z/temp\" 2>/dev/null) ;;\n" +
                "  esac\n" +
                "done\n" +
                "echo BD=$(cat /sys/class/thermal/thermal_message/board_sensor_temp 2>/dev/null)\n" +
                "echo MT=$(awk '/MemTotal/{print int($2/1024)}' /proc/meminfo 2>/dev/null)\n" +
                "echo MA=$(awk '/MemAvailable/{print int($2/1024)}' /proc/meminfo 2>/dev/null)\n" +
                "echo CM=$(settings get system screen_optimize_mode 2>/dev/null)\n" +
                "echo MOD=$([ -f /data/adb/modules/agate_gpu_smooth/service.sh ] && echo 1 || echo 0)\n" +
                "echo GPID=$(cat /data/adb/agate_gpu_smooth.pid 2>/dev/null)\n" +
                "echo PR=$(grep '^PROFILE=' /data/adb/agate_gpu_smooth.conf 2>/dev/null | cut -d= -f2)\n" +
                "echo STAT=$(head -n 1 /proc/stat 2>/dev/null)\n" +
                "SV=$(dumpsys SurfaceFlinger --list 2>/dev/null | grep -m1 -E 'SurfaceView.*BLAST' | sed -E 's/.*\\{([^}]+) parentId=.*/\\1/')\n" +
                "if [ -n \"$SV\" ]; then\n" +
                "  echo FPS_TS=$(dumpsys SurfaceFlinger --latency \"$SV\" 2>/dev/null | awk 'NR>1 && $2>0 && $2<9000000000000000000{print $2}' | tail -n 60 | tr '\\n' ',')\n" +
                "fi\n";
        Result r = run(script);
        if (!r.ok() || r.out.isEmpty()) {
            // Non-root fallback for basic RAM reading so UI is informative
            t.isRooted = false;
            try (BufferedReader br = new BufferedReader(new java.io.FileReader("/proc/meminfo"))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.startsWith("MemTotal:")) {
                        t.memTotalMb = Integer.parseInt(line.replaceAll("[^0-9]", "")) / 1024;
                    } else if (line.startsWith("MemAvailable:")) {
                        t.memAvailMb = Integer.parseInt(line.replaceAll("[^0-9]", "")) / 1024;
                    }
                }
            } catch (Throwable ignored) {}
            return t;
        }
        t.isRooted = true;
        for (String line : r.out.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String k = line.substring(0, eq).trim();
            String v = line.substring(eq + 1).trim();
            try {
                switch (k) {
                    case "DEV": t.device = v; break;
                    case "GI": t.gpuInfo = v.replaceAll("\\s+0x.*", "").trim(); break;
                    case "GF": {
                        String[] p = v.split("\\s+");
                        if (p.length >= 2) {
                            t.gpuOpp = Integer.parseInt(p[0]);
                            t.gpuMhz = Math.round(Long.parseLong(p[1]) / 1000f);
                        }
                        break;
                    }
                    case "GU": {
                        String[] p = v.split("\\s+");
                        if (p.length >= 1) t.gpuLoad = Integer.parseInt(p[0]);
                        break;
                    }
                    case "C0": if (!v.isEmpty()) t.cpuL = Double.parseDouble(v) / 1_000_000.0; break;
                    case "C4": if (!v.isEmpty()) t.cpuB = Double.parseDouble(v) / 1_000_000.0; break;
                    case "C7": if (!v.isEmpty()) t.cpuP = Double.parseDouble(v) / 1_000_000.0; break;
                    case "TC": if (!v.isEmpty() && t.tempCpu == 0) t.tempCpu = Double.parseDouble(v) / 1000.0; break;
                    case "TA": if (!v.isEmpty() && t.tempAp == 0) t.tempAp = Double.parseDouble(v) / 1000.0; break;
                    case "TB": if (!v.isEmpty()) t.tempBat = Double.parseDouble(v) / 1000.0; break;
                    case "TQ": if (!v.isEmpty() && t.tempBoard == 0) { double raw = Double.parseDouble(v); t.tempBoard = raw > 200 ? raw / 1000.0 : raw; } break;
                    case "BD": if (!v.isEmpty()) { double raw = Double.parseDouble(v); if (raw > 0) t.tempBoard = raw > 200 ? raw / 1000.0 : raw; } break;
                    case "MT": if (!v.isEmpty()) t.memTotalMb = Integer.parseInt(v); break;
                    case "MA": if (!v.isEmpty()) t.memAvailMb = Integer.parseInt(v); break;
                    case "CM": if (!v.isEmpty() && !"null".equals(v)) t.colorMode = Integer.parseInt(v); break;
                    case "MOD": t.hasModule = "1".equals(v); break;
                    case "GPID": t.guardRunning = !v.isEmpty(); break;
                    case "PR": if (!v.isEmpty()) t.activeProfile = v; break;
                    case "STAT": {
                        String[] p = v.trim().split("\\s+");
                        if (p.length >= 5 && "cpu".equals(p[0])) {
                            long user = Long.parseLong(p[1]);
                            long nice = Long.parseLong(p[2]);
                            long sys = Long.parseLong(p[3]);
                            long idle = Long.parseLong(p[4]);
                            long iow = p.length > 5 ? Long.parseLong(p[5]) : 0;
                            long irq = p.length > 6 ? Long.parseLong(p[6]) : 0;
                            long sirq = p.length > 7 ? Long.parseLong(p[7]) : 0;
                            long total = user + nice + sys + idle + iow + irq + sirq;
                            long idleAll = idle + iow;
                            if (prevCpuTotal > 0 && total > prevCpuTotal) {
                                long dt = total - prevCpuTotal;
                                long di = idleAll - prevCpuIdle;
                                t.cpuPct = (int) Math.max(0, Math.min(100, Math.round(((dt - di) * 100.0) / dt)));
                            }
                            prevCpuTotal = total;
                            prevCpuIdle = idleAll;
                        }
                        break;
                    }
                    case "FPS_TS": {
                        if (!v.isEmpty()) {
                            String[] parts = v.split(",");
                            long first = -1, last = -1;
                            int cnt = 0;
                            for (String s : parts) {
                                if (s.isEmpty()) continue;
                                long ts = Long.parseLong(s);
                                if (ts <= 0) continue;
                                if (first < 0) first = ts;
                                last = ts;
                                cnt++;
                            }
                            if (cnt >= 3 && last > first) {
                                double secs = (last - first) / 1_000_000_000.0;
                                if (secs >= 0.05 && secs < 10.0) {
                                    t.fps = (int) Math.max(1, Math.min(144, Math.round((cnt - 1) / secs)));
                                }
                            }
                        }
                        break;
                    }
                }
            } catch (Throwable ignored) {}
        }
        if (t.memTotalMb > 0) {
            t.ramPct = (int) Math.max(0, Math.min(100,
                    Math.round(((t.memTotalMb - t.memAvailMb) * 100.0) / t.memTotalMb)));
        }
        return t;
    }

    public static void boostNow(String[] killPkgs, String gamePkg) {
        StringBuilder sb = new StringBuilder();
        if (killPkgs != null) {
            for (String pkg : killPkgs) {
                String clean = pkg.trim();
                if (!clean.matches("^[A-Za-z0-9_.]+$")) continue;
                if (clean.equals(gamePkg) || clean.equals("com.kagiyama.gameTurbo") || clean.startsWith("com.android.systemui")) continue;
                sb.append("am force-stop ").append(clean).append(" 2>/dev/null || true\n");
            }
        }
        sb.append("sync\n");
        sb.append("echo 3 > /proc/sys/vm/drop_caches 2>/dev/null || true\n");
        run(sb.toString());
    }

    public static void setColorMode(int mode) {
        if (mode == 2) {
            // Force 1 -> 2 transition so displayfeature re-pushes crc[07]=0 and pq.picmode=1
            run("settings put system screen_optimize_mode 1; sleep 0.35; settings put system screen_optimize_mode 2");
        } else {
            run("settings put system screen_optimize_mode " + mode);
        }
    }

    public static void resetColorTint() {
        // Restore the crisp cool default white point instead of clearing to warm fallback
        run("settings put system screen_color_level -9923329; settings put system screen_optimize_mode 1; sleep 0.35; settings put system screen_optimize_mode 2");
    }

    public static void saveDisplayPersist(boolean enabled, int colorMode, float sat) {
        if (!enabled) {
            run("rm -f /data/adb/agate_display_fix.conf");
            return;
        }
        float clamped = Math.max(0.8f, Math.min(1.5f, sat));
        String cmd = "mkdir -p /data/adb && cat << 'EOF_DF' > /data/adb/agate_display_fix.conf\n" +
                "PERSIST=1\nCOLOR_MODE=" + colorMode + "\nCOLOR_LEVEL=-9923329\nPQ_PICMODE=1\nSATURATION=" + clamped + "\nEOF_DF\n" +
                "chmod 600 /data/adb/agate_display_fix.conf";
        run(cmd);
    }

    public static void setSaturation(float value) {
        float clamped = Math.max(0.8f, Math.min(1.5f, value));
        run("service call SurfaceFlinger 1022 f " + clamped);
    }

    public static void setRefreshRate(int hz) {
        if (hz >= 90) {
            run("settings put system peak_refresh_rate 120; settings put system min_refresh_rate 120");
        } else {
            run("settings put system peak_refresh_rate 60; settings put system min_refresh_rate 60");
        }
    }

    public static void setAutoBrightness(boolean enabled) {
        run("settings put system screen_brightness_mode " + (enabled ? "1" : "0"));
    }

    public static void setDnd(boolean enabled) {
        run("cmd notification set_dnd " + (enabled ? "priority" : "off"));
    }

    public static String getTopPackage() {
        Result r = run("dumpsys activity activities 2>/dev/null | grep -m1 -E 'topResumedActivity|mResumedActivity'");
        if (!r.ok() || r.out.isEmpty()) return "";
        String line = r.out;
        int slash = line.indexOf('/');
        if (slash <= 0) return "";
        int space = line.lastIndexOf(' ', slash);
        if (space < 0) return "";
        return line.substring(space + 1, slash).trim();
    }

    public static boolean launchFloatingApp(String pkg, int screenW, int screenH) {
        if (pkg == null || !pkg.matches("^[A-Za-z0-9_.]+$")) return false;
        int l, t, r, b;
        if (screenW < screenH) {
            // Portrait: spacious phone-ratio floating window, centered
            l = Math.round(screenW * 0.09f);
            r = Math.round(screenW * 0.91f);
            t = Math.round(screenH * 0.16f);
            b = Math.round(screenH * 0.80f);
        } else {
            // Landscape gaming: HyperOS scales freeform down visually, so give it
            // a tall phone-shaped portrait rect (~840x1640 virtual px) like native Game Turbo
            int w = 840;
            int h = 1640;
            l = Math.max(80, Math.round((screenW - w) * 0.56f));
            r = l + w;
            t = 70;
            b = t + h;
        }
        String cmd =
                "COMP=$(cmd package resolve-activity --brief -c android.intent.category.LAUNCHER " + pkg + " | tail -n 1)\n" +
                "if [ -z \"$COMP\" ] || [ \"$COMP\" = \"No activity found\" ]; then echo FAIL; exit 0; fi\n" +
                "am start --windowingMode 5 -n \"$COMP\" >/dev/null 2>&1 || { echo FAIL; exit 0; }\n" +
                "for d in 0.15 0.25 0.35 0.45; do\n" +
                "  sleep $d\n" +
                "  TID=$(dumpsys activity activities 2>/dev/null | grep -m1 -E 'Task\\{.*:" + pkg + "[ }/]' | sed -E 's/.*#([0-9]+).*/\\1/')\n" +
                "  if [ -n \"$TID\" ]; then\n" +
                "    am task set-windowing-mode \"$TID\" 5 >/dev/null 2>&1 || true\n" +
                "    am task resize \"$TID\" " + l + " " + t + " " + r + " " + b + " >/dev/null 2>&1 || true\n" +
                "  fi\n" +
                "done\n" +
                "echo OK";
        Result res = run(cmd);
        return res.ok() && res.out.contains("OK");
    }
}
