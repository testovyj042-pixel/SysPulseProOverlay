# SysPulse Pro telemetry batch.
# Executed inside the persistent root / Shizuku shell once per sampling tick.
# Every section begins with a line "@NAME". Missing sysfs nodes produce empty values,
# never fatal errors, so the Kotlin parser can treat each section independently.

echo "@STAT"
cat /proc/stat 2>/dev/null

echo "@FREQ"
for f in /sys/devices/system/cpu/cpu[0-9]*/cpufreq/scaling_cur_freq; do
  [ -r "$f" ] && echo "$f $(cat "$f" 2>/dev/null)"
done

echo "@GPU"
echo "busy=$(cat /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage 2>/dev/null)"
echo "mhz=$(cat /sys/class/kgsl/kgsl-3d0/clock_mhz 2>/dev/null)"
echo "mali=$(cat /sys/class/misc/mali0/device/utilization 2>/dev/null)"

echo "@THERMAL"
for z in /sys/class/thermal/thermal_zone*; do
  [ -r "$z/type" ] && echo "$(cat "$z/type" 2>/dev/null) $(cat "$z/temp" 2>/dev/null)"
done

echo "@FPS"
# Focused window, for example: mCurrentFocus=Window{1a2b u0 com.game/com.game.Main}
W=$(dumpsys window 2>/dev/null | grep -m1 'mCurrentFocus' | sed -n 's/.*Window{[^ ]* [^ ]* \([^} ]*\)}.*/\1/p')
if [ -n "$W" ]; then
  PKG=${W%%/*}
  LAYERS=$(dumpsys SurfaceFlinger --list 2>/dev/null)
  L=$(printf '%s\n' "$LAYERS" | grep -F "$W" | head -n 1)
  [ -z "$L" ] && L=$(printf '%s\n' "$LAYERS" | grep -F "$PKG" | head -n 1)
  [ -n "$L" ] && dumpsys SurfaceFlinger --latency "$L" 2>/dev/null
fi

echo "@TOP"
top -n 1 2>/dev/null | head -n 6
