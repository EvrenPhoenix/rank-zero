#!/usr/bin/env bash
# Runs the optimised (staging) build on an emulator or phone over adb, the way a person would
# first meet it, and fails on a crash or ANR:
#   1. installs the APK and opens it cold;
#   2. answers the intro (Yes, Begin Awakening) and reaches sign-in;
#   3. turns the screen sideways and back, and comes back after Android stopped the app;
#   4. times cold starts without compiled code and with the shipped baseline profile,
#      and reads the memory used on sign-in.
# It turns off the device's animations first (as "Remove animations" does) and uninstalls the
# app, so never point it at a phone whose Rank Zero data matters.
# Writes screenshots, logcat and summary.md (the numbers) to the out dir.
#
# Usage: scripts/android-smoke.sh <signed staging apk> [out dir]
# CI runs it on an emulator (.github/workflows/ci.yml, "Android (optimised build on an
# emulator)"); emulator times only compare builds, a phone's are the real ones (MEASURE.md).
set -euo pipefail

apk=${1:?usage: android-smoke.sh <signed apk> [out dir]}
out=${2:-android-smoke}
pkg=app.rankzero.android.debug
activity=$pkg/app.rankzero.android.MainActivity
mkdir -p "$out"

shot() { adb exec-out screencap -p > "$out/$1.png" 2>/dev/null || true; }

# On stderr, so it shows even from inside $(...); exits the script (or the $(...), which set -e
# then turns into the script's exit).
fail() {
  echo "::error::$1" >&2
  adb logcat -d -b crash > "$out/crash.txt" 2>/dev/null || true
  adb logcat -d > "$out/logcat.txt" 2>/dev/null || true
  shot failure
  sed -n 1,60p "$out/crash.txt" >&2 2>/dev/null || true
  exit 1
}

alive() {
  [ -n "$(adb shell pidof "$pkg" | tr -d '\r')" ] || fail "Rank Zero is not running after: $1"
}

# Prints "x y", the centre of the first node on screen whose text or description is exactly $1.
find_text() {
  adb shell uiautomator dump /sdcard/rz-ui.xml > /dev/null 2>&1 || return 0
  adb exec-out cat /sdcard/rz-ui.xml 2> /dev/null | python3 -c '
import re, sys
import xml.etree.ElementTree as ET
want = sys.argv[1]
try:
    root = ET.fromstring(sys.stdin.read())
except ET.ParseError:
    sys.exit(0)
for node in root.iter("node"):
    if want in (node.get("text"), node.get("content-desc")):
        x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", node.get("bounds", "")))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
' "$1"
}

# Waits up to $2 seconds (default 40) for the text $1 and prints its centre.
wait_for() {
  local text=$1 seconds=${2:-40} xy=""
  for _ in $(seq "$seconds"); do
    xy=$(find_text "$text")
    if [ -n "$xy" ]; then
      echo "$xy"
      return 0
    fi
    alive "waiting for \"$text\""
    sleep 1
  done
  fail "\"$text\" never appeared on screen"
}

tap() {
  local xy
  xy=$(wait_for "$1" "${2:-40}")
  sleep 1 # let it settle into place
  # shellcheck disable=SC2086 # "x y" splits into two arguments on purpose
  adb shell input tap $xy
}

# Cold-starts the app 5 times and prints the median time to the first frame, in ms.
median_cold_start() {
  local times=() t
  for _ in 1 2 3 4 5; do
    adb shell am force-stop "$pkg"
    sleep 1
    t=$(adb shell am start -W -n "$activity" | tr -d '\r' | awk -F': ' '/^TotalTime/ { print $2 }')
    [ -n "$t" ] || fail "a cold start reported no time"
    times+=("$t")
    sleep 4
    alive "a cold start"
  done
  printf '%s\n' "${times[@]}" | sort -n | sed -n 3p
}

adb wait-for-device
for scale in window_animation_scale transition_animation_scale animator_duration_scale; do
  adb shell settings put global "$scale" 0
done
adb uninstall "$pkg" > /dev/null 2>&1 || true
# -g grants the runtime permissions (notifications), so no system dialog covers the app.
adb install -g "$apk" > /dev/null || fail "the APK did not install"
adb logcat -c

# 1-2. First launch: the intro, Yes, Begin Awakening, sign-in.
first=$(adb shell am start -W -n "$activity" | tr -d '\r' | awk -F': ' '/^TotalTime/ { print $2 }')
wait_for "Yes" > /dev/null # the answers show once the question has typed out
shot 1-intro
tap "Yes"
wait_for "Begin Awakening" > /dev/null
shot 2-accepted
tap "Begin Awakening"
wait_for "Continue with Google" > /dev/null
shot 3-sign-in
alive "reaching sign-in"
sleep 3
pss_kb=$(adb shell dumpsys meminfo "$pkg" | tr -d '\r' | awk '/TOTAL PSS:/ { print $3; exit } /^ *TOTAL / { print $2; exit }')
[[ $pss_kb =~ ^[0-9]+$ ]] || pss_kb=0

# 3. Sideways and back (the activity is rebuilt), then Android stopping the app in the background.
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
sleep 3
alive "turning the screen sideways"
shot 4-sideways
adb shell settings put system user_rotation 0
sleep 3
alive "turning the screen back"
adb shell input keyevent KEYCODE_HOME
sleep 3
pid=$(adb shell pidof "$pkg" | tr -d '\r')
gone() { [ -z "$(adb shell pidof "$pkg" | tr -d '\r')" ]; }
adb shell am kill "$pkg" # stops it only once Android counts it as cached
sleep 1
# Otherwise what the low-memory killer does: kill the process (an emulator image allows root).
if ! gone && adb root > /dev/null 2>&1 && adb wait-for-device && [ "$(adb shell id -u | tr -d '\r')" = 0 ]; then
  adb shell kill -9 "$pid"
  sleep 1
fi
stopped="and after Android stopped the app"
if ! gone; then
  # A phone lets adb stop only a cached app, and has no root; an emulator always can.
  [ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" != 1 ] || fail "the app could not be stopped in the background"
  echo "This phone would not let adb stop the app in the background: that check was skipped." >&2
  stopped="(this phone would not let adb stop it in the background, so that was skipped)"
  pid=""
fi
adb shell am start -n "$activity" > /dev/null
sleep 5
alive "coming back after Android stopped the app"
[ -z "$pid" ] || [ "$(adb shell pidof "$pkg" | tr -d '\r')" != "$pid" ] || fail "the app was not started again"
shot 5-reopened

# 4. Cold starts without and with the baseline profile.
adb shell cmd package compile -m verify -f "$pkg" > /dev/null
no_aot=$(median_cold_start)
# What a Play install does with the profile in the APK: write it, then compile what it lists.
adb shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE \
  -n "$pkg/androidx.profileinstaller.ProfileInstallReceiver" > /dev/null
sleep 2
adb shell cmd package compile -m speed-profile -f "$pkg" > /dev/null
with_profile=$(median_cold_start)

adb logcat -d -b crash > "$out/crash.txt" 2>/dev/null || true
adb logcat -d > "$out/logcat.txt" 2>/dev/null || true
if grep -q "$pkg" "$out/crash.txt"; then fail "Rank Zero crashed (crash.txt)"; fi
if grep -q "ANR in $pkg" "$out/logcat.txt"; then fail "Rank Zero stopped responding (ANR, logcat.txt)"; fi

device=$(adb shell getprop ro.product.model | tr -d '\r')
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
cat > "$out/summary.md" <<EOF
### Optimised build on $device (API $api)

Reached sign-in with no crash and no ANR, after turning sideways $stopped.

| Measure | Value |
|---------|-------|
| First launch after install (no compiled code yet) | ${first:-?} ms |
| Cold start without compiled code (median of 5) | $no_aot ms |
| Cold start with the baseline profile (median of 5) | $with_profile ms |
| Memory on sign-in (total PSS) | $((pss_kb / 1024)) MB |

An emulator's times only compare builds with each other; a phone's are the real ones
(docs/android-optimisation/MEASURE.md).
EOF
cat "$out/summary.md"
