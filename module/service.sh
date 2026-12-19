#!/system/bin/sh
MODDIR="${0%/*}"
LOG="$MODDIR/tuning.log"
CFG="/data/adb/agate_gpu_smooth.conf"
PIDFILE="/data/adb/agate_gpu_smooth.pid"
STATFILE="/data/adb/agate_gpu_smooth.reassert"

# Default Balanced profile if no user config exists yet
if [ ! -f "$CFG" ]; then
  cat > "$CFG" << 'EOF'
PROFILE=balanced
AUTO_REASSERT=1
GX_GAME_MODE=1
GED_SMART_BOOST=1
BOOST_GPU_ENABLE=1
G_FB_DVFS_THRESHOLD=70
LOADING_BASE_DVFS_STEP=8
TIMER_BASE_DVFS_MARGIN=40
DVFS_PERIOD=50
CPU_UP_RATE_LIMIT_US=500
CPU_DOWN_RATE_LIMIT_US=4000
GPU_BOOST_LEVEL=-1
CUSTOM_BOOST_GPU_FREQ=40
EOF
fi

stop_daemon() {
  if [ -f "$PIDFILE" ]; then
    oldpid=$(cat "$PIDFILE" 2>/dev/null)
    if [ -n "$oldpid" ] && [ -d "/proc/$oldpid" ]; then
      kill "$oldpid" 2>/dev/null || true
    fi
    rm -f "$PIDFILE"
  fi
}

load_cfg() {
  PROFILE=balanced
  AUTO_REASSERT=1
  GX_GAME_MODE=1
  GED_SMART_BOOST=1
  BOOST_GPU_ENABLE=1
  G_FB_DVFS_THRESHOLD=70
  LOADING_BASE_DVFS_STEP=8
  TIMER_BASE_DVFS_MARGIN=40
  DVFS_PERIOD=50
  CPU_UP_RATE_LIMIT_US=500
  CPU_DOWN_RATE_LIMIT_US=4000
  GPU_BOOST_LEVEL=-1
  CUSTOM_BOOST_GPU_FREQ=40

  while IFS='=' read -r k v; do
    case "$k" in
      PROFILE) PROFILE="$v" ;;
      AUTO_REASSERT) AUTO_REASSERT="$v" ;;
      GX_GAME_MODE) GX_GAME_MODE="$v" ;;
      GED_SMART_BOOST) GED_SMART_BOOST="$v" ;;
      BOOST_GPU_ENABLE) BOOST_GPU_ENABLE="$v" ;;
      G_FB_DVFS_THRESHOLD) G_FB_DVFS_THRESHOLD="$v" ;;
      LOADING_BASE_DVFS_STEP) LOADING_BASE_DVFS_STEP="$v" ;;
      TIMER_BASE_DVFS_MARGIN) TIMER_BASE_DVFS_MARGIN="$v" ;;
      DVFS_PERIOD) DVFS_PERIOD="$v" ;;
      CPU_UP_RATE_LIMIT_US) CPU_UP_RATE_LIMIT_US="$v" ;;
      CPU_DOWN_RATE_LIMIT_US) CPU_DOWN_RATE_LIMIT_US="$v" ;;
      GPU_BOOST_LEVEL) GPU_BOOST_LEVEL="$v" ;;
      CUSTOM_BOOST_GPU_FREQ) CUSTOM_BOOST_GPU_FREQ="$v" ;;
    esac
  done < "$CFG"
}

apply_val() {
  path="$1"
  val="$2"
  case "$val" in
    ''|*[!0-9-]*) echo "[bad] $path skipped invalid val '$val'" >> "$LOG"; return ;;
  esac
  if [ -e "$path" ]; then
    before=$(cat "$path" 2>/dev/null | tr '\n' ' ')
    echo "$val" > "$path" 2>>"$LOG"
    rc=$?
    after=$(cat "$path" 2>/dev/null | tr '\n' ' ')
    echo "[$rc] $path: '$before' -> '$after' (want '$val')" >> "$LOG"
  else
    echo "[skip] $path not found" >> "$LOG"
  fi
}

check_and_fix() {
  path="$1"
  want="$2"
  mode="$3"
  case "$want" in ''|*[!0-9-]*) return 1 ;; esac
  [ -e "$path" ] || return 1
  cur=$(cat "$path" 2>/dev/null | tr -d ' \t\r\n')
  if [ "$mode" = "hex" ]; then
    # loading_base_dvfs_step prints hex (e.g. "c" for 12) on MTK kernels
    case "$cur" in
      ''|*[!0-9a-fA-F]*) ;;
      *) cur=$((0x$cur)) ;;
    esac
  fi
  if [ "$cur" != "$want" ]; then
    echo "$want" > "$path" 2>/dev/null && return 0
  fi
  return 1
}

run_daemon() {
  echo "$$" > "$PIDFILE"
  echo "0" > "$STATFILE"
  count=0
  while true; do
    sleep 10
    [ -f "$CFG" ] || break
    load_cfg
    [ "$AUTO_REASSERT" = "1" ] && [ "$PROFILE" != "stock" ] || break

    fixed=0
    check_and_fix /sys/module/ged/parameters/gx_game_mode "$GX_GAME_MODE" && fixed=1
    check_and_fix /sys/module/ged/parameters/ged_smart_boost "$GED_SMART_BOOST" && fixed=1
    check_and_fix /sys/module/ged/parameters/boost_gpu_enable "$BOOST_GPU_ENABLE" && fixed=1
    check_and_fix /sys/module/ged/parameters/g_fb_dvfs_threshold "$G_FB_DVFS_THRESHOLD" && fixed=1
    check_and_fix /sys/kernel/ged/hal/loading_base_dvfs_step "$LOADING_BASE_DVFS_STEP" hex && fixed=1
    check_and_fix /sys/kernel/ged/hal/timer_base_dvfs_margin "$TIMER_BASE_DVFS_MARGIN" && fixed=1
    check_and_fix /sys/kernel/ged/hal/gpu_boost_level "$GPU_BOOST_LEVEL" && fixed=1
    # Note: do not fight PowerHAL when it sets custom_boost_gpu_freq=0 (max boost)
    check_and_fix /sys/devices/platform/13000000.mali/dvfs_period "$DVFS_PERIOD" && fixed=1
    check_and_fix /sys/devices/system/cpu/cpufreq/policy4/schedutil/up_rate_limit_us "$CPU_UP_RATE_LIMIT_US" && fixed=1
    check_and_fix /sys/devices/system/cpu/cpufreq/policy4/schedutil/down_rate_limit_us "$CPU_DOWN_RATE_LIMIT_US" && fixed=1
    check_and_fix /sys/devices/system/cpu/cpufreq/policy7/schedutil/up_rate_limit_us "$CPU_UP_RATE_LIMIT_US" && fixed=1
    check_and_fix /sys/devices/system/cpu/cpufreq/policy7/schedutil/down_rate_limit_us "$CPU_DOWN_RATE_LIMIT_US" && fixed=1

    if [ "$fixed" = "1" ]; then
      count=$((count + 1))
      echo "$count" > "$STATFILE"
    fi
  done
  rm -f "$PIDFILE"
}

if [ "$1" = "--daemon" ]; then
  run_daemon
  exit 0
fi

# Wait until Android finishes booting so vendor init does not overwrite values
if [ "$1" != "--now" ]; then
  while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 2
  done
  sleep 5
fi

stop_daemon
load_cfg

echo "=== Agate GPU Smoothness [$PROFILE] auto_reassert=$AUTO_REASSERT at $(date) ===" > "$LOG"

# MTK GED / GPU DVFS (keeps all thermal/battery limiters in gpufreq_limit_table intact)
apply_val /sys/module/ged/parameters/gx_game_mode "$GX_GAME_MODE"
apply_val /sys/module/ged/parameters/ged_smart_boost "$GED_SMART_BOOST"
apply_val /sys/module/ged/parameters/boost_gpu_enable "$BOOST_GPU_ENABLE"
apply_val /sys/module/ged/parameters/g_fb_dvfs_threshold "$G_FB_DVFS_THRESHOLD"
apply_val /sys/kernel/ged/hal/loading_base_dvfs_step "$LOADING_BASE_DVFS_STEP"
apply_val /sys/kernel/ged/hal/timer_base_dvfs_margin "$TIMER_BASE_DVFS_MARGIN"
apply_val /sys/kernel/ged/hal/gpu_boost_level "$GPU_BOOST_LEVEL"
apply_val /sys/kernel/ged/hal/custom_boost_gpu_freq "$CUSTOM_BOOST_GPU_FREQ"

# Mali kbase DVFS polling period (ms)
apply_val /sys/devices/platform/13000000.mali/dvfs_period "$DVFS_PERIOD"

# CPU big/prime cluster schedutil rate limits
apply_val /sys/devices/system/cpu/cpufreq/policy4/schedutil/up_rate_limit_us "$CPU_UP_RATE_LIMIT_US"
apply_val /sys/devices/system/cpu/cpufreq/policy4/schedutil/down_rate_limit_us "$CPU_DOWN_RATE_LIMIT_US"
apply_val /sys/devices/system/cpu/cpufreq/policy7/schedutil/up_rate_limit_us "$CPU_UP_RATE_LIMIT_US"
apply_val /sys/devices/system/cpu/cpufreq/policy7/schedutil/down_rate_limit_us "$CPU_DOWN_RATE_LIMIT_US"

if [ "$AUTO_REASSERT" = "1" ] && [ "$PROFILE" != "stock" ]; then
  nohup sh "$MODDIR/service.sh" --daemon >/dev/null 2>&1 &
  echo "[daemon] auto-reassert started (10s interval)" >> "$LOG"
else
  echo "0" > "$STATFILE"
  echo "[daemon] auto-reassert disabled" >> "$LOG"
fi

# Optional boot display fix managed by Agate Turbo -> Display & Color Fixes
# Skipped automatically if standalone agate_color_fix module is installed
DISP_CFG="/data/adb/agate_display_fix.conf"
if [ "$1" != "--now" ] && [ -f "$DISP_CFG" ] && [ ! -f /data/adb/modules/agate_color_fix/service.sh ]; then
  D_MODE=$(grep '^COLOR_MODE=' "$DISP_CFG" 2>/dev/null | cut -d= -f2)
  D_LVL=$(grep '^COLOR_LEVEL=' "$DISP_CFG" 2>/dev/null | cut -d= -f2)
  D_PQ=$(grep '^PQ_PICMODE=' "$DISP_CFG" 2>/dev/null | cut -d= -f2)
  D_SAT=$(grep '^SATURATION=' "$DISP_CFG" 2>/dev/null | cut -d= -f2)
  [ -n "$D_LVL" ] && settings put system screen_color_level "$D_LVL" 2>/dev/null || true
  [ -n "$D_PQ" ] && setprop persist.vendor.sys.pq.picmode "$D_PQ" 2>/dev/null || true
  if [ "$D_MODE" = "2" ]; then
    settings put system screen_optimize_mode 1 2>/dev/null || true
    sleep 0.5
    settings put system screen_optimize_mode 2 2>/dev/null || true
    echo "[display] applied screen_optimize_mode=2 level=$D_LVL pq=$D_PQ" >> "$LOG"
  fi
  case "$D_SAT" in
    [0-9]*)
      service call SurfaceFlinger 1022 f "$D_SAT" >/dev/null 2>&1 || true
      echo "[display] applied saturation=$D_SAT" >> "$LOG"
      ;;
  esac
fi

echo "=== Done ===" >> "$LOG"
