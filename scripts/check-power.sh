#!/usr/bin/env bash
# Read-only power / thermal / background process inspection over adb.
set -euo pipefail

ADB="${ADB:-adb}"

echo "=== device ==="
"$ADB" get-state
"$ADB" shell getprop ro.product.model
"$ADB" shell getprop ro.build.version.release
"$ADB" shell getprop ro.build.version.sdk

echo
echo "=== CPU usage (5s sample) ==="
a=$("$ADB" shell cat /proc/stat | head -1)
sleep 5
b=$("$ADB" shell cat /proc/stat | head -1)
python3 - "$a" "$b" <<'PY'
import sys
def parse(line):
    v = [int(x) for x in line.split()[1:]]
    idle = v[3] + (v[4] if len(v) > 4 else 0)
    return sum(v), idle
ta, ia = parse(sys.argv[1])
tb, ib = parse(sys.argv[2])
dt = tb - ta
di = ib - ia
print(f"total={dt} idle={di} usage={100.0*(dt-di)/dt if dt else 0:.1f}%")
PY

echo
echo "=== CPU frequencies ==="
"$ADB" shell 'for f in /sys/devices/system/cpu/cpu*/cpufreq/scaling_cur_freq; do printf "%s " "$f"; cat "$f" 2>/dev/null; done'

echo
echo "=== thermal zones ==="
"$ADB" shell 'for z in /sys/class/thermal/thermal_zone*; do printf "%s " "$z"; cat "$z/type" 2>/dev/null; cat "$z/temp" 2>/dev/null; done'

echo
echo "=== battery ==="
"$ADB" shell 'cat /sys/class/power_supply/battery/temp; cat /sys/class/power_supply/battery/current_now; cat /sys/class/power_supply/battery/status'

echo
echo "=== radio / power settings ==="
"$ADB" shell getprop gsm.sim.state
"$ADB" shell settings get global airplane_mode_on
"$ADB" shell settings get global mobile_data
"$ADB" shell settings get global stay_on_while_plugged_in

echo
echo "=== top processes by RSS ==="
"$ADB" shell 'ps | sort -k RSS -n -r | head -20'

echo
echo "=== wake locks ==="
"$ADB" shell 'dumpsys power | grep -i wake' || true
