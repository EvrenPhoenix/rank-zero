#!/usr/bin/env bash
# Signs in to the optimised e2e build (build type "e2e": R8 like staging, talks to a local Worker
# at 10.0.2.2:8787, the emulator's name for the computer it runs on) and walks the app the way a
# Challenger's first day goes, failing on a crash, an ANR or a screen that never shows:
#   1. makes a Challenger on the local Worker (profile, schedule with today a training day, the
#      Awakening), so the app opens on Home;
#   2. answers the intro and signs in with the test sign-in (email, then the token the dev
#      Worker hands back);
#   3. does the first exercise of today's quest (every set, a rest skipped, a rating), and the
#      daily check-in;
#   4. opens every tab (Status, Party, Titles, Settings) and goes back to Today;
#   5. checks on the Worker that the sets, the rating and the check-in arrived (SyncWorker).
# Run the Worker first (cd backend && npx wrangler dev, with a JWT_SECRET; APP_ENV "dev" hands
# back sign-in tokens). Uninstalls the app first, so never point it at a phone whose Rank Zero data
# matters. Writes a screenshot per step, logcat and summary.md to the out dir.
#
# Usage: scripts/android-e2e.sh <signed e2e apk> [out dir] [Worker URL seen from this computer]
# CI runs it after android-smoke.sh (.github/workflows/ci.yml, "Android (optimised build on an
# emulator)").
set -euo pipefail

apk=${1:?usage: android-e2e.sh <signed e2e apk> [out dir] [worker url]}
out=${2:-android-e2e}
api=${3:-http://localhost:8787}
pkg=app.rankzero.android.debug
activity=$pkg/app.rankzero.android.MainActivity
email="e2e-$(date +%s)@example.test"
mkdir -p "$out"
# shellcheck source=scripts/android-adb.sh
. "$(dirname "$0")/android-adb.sh"

# Calls the Worker: post <method> <path> [json body] [token]; prints the answer, fails on an error.
call() {
  local method=$1 path=$2 body=${3:-} token=${4:-} args=()
  [ -z "$body" ] || args+=(-H "Content-Type: application/json" --data "$body")
  [ -z "$token" ] || args+=(-H "Authorization: Bearer $token")
  curl -sS --fail-with-body -X "$method" "${args[@]}" "$api$path" || fail "$method $path failed"
}
field() { python3 -c 'import json, sys; print(json.load(sys.stdin)[sys.argv[1]])' "$1"; }

# Swipes up (a screen at a time, at most 6) until the text $1 is on screen; prints its centre.
reveal() {
  local xy
  for _ in 1 2 3 4 5 6; do
    xy=$(find_text "$1")
    if [ -n "$xy" ]; then
      echo "$xy"
      return 0
    fi
    adb shell input swipe 540 1700 540 700 300
    sleep 1
  done
  fail "\"$1\" is not on the screen, even scrolled down"
}

# Hides the keyboard if it shows (Back would otherwise leave the screen).
hide_keyboard() {
  if adb shell dumpsys input_method | grep -Eq 'mInputShown=true|isInputViewShown=true'; then
    adb shell input keyevent KEYCODE_BACK
    sleep 1
  fi
}

# 1. A Challenger on the Worker, with today a training day (any 6 days that hold today and the
# days on either side, so a phone a few hours off UTC still trains today).
curl -sS --retry 10 --retry-delay 2 --retry-all-errors "$api/health" > /dev/null || fail "no Worker at $api"
token=$(call POST /v1/auth/magic-link "{\"email\":\"$email\"}" | field devToken)
access=$(call POST /v1/auth/magic-link/verify "{\"token\":\"$token\"}" | field accessToken)
days=$(python3 -c '
import datetime
wd = datetime.datetime.now(datetime.timezone.utc).isoweekday()
skip = (wd + 2) % 7 + 1
print(",".join(str(d) for d in range(1, 8) if d != skip))')
call PUT /v1/me/profile '{"username":"e2e_tester","avatarId":"a01","birthYear":1995}' "$access" > /dev/null
call PUT /v1/me/settings "{\"goals\":[\"habit\"],\"limitations\":[],\"trainingDays\":[$days],\"timezone\":\"UTC\",\"healthConsent\":true,\"reminderTime\":\"18:30\"}" "$access" > /dev/null
call POST /v1/awakening '{"pushups":0,"pushupsPartial":true,"squats":6,"coreReps":3,"cardioMinutes":12,"cardioMode":"walk"}' "$access" > /dev/null

adb wait-for-device
for scale in window_animation_scale transition_animation_scale animator_duration_scale; do
  adb shell settings put global "$scale" 0
done
adb uninstall "$pkg" > /dev/null 2>&1 || true
adb install -g "$apk" > /dev/null || fail "the APK did not install"
adb logcat -c

# 2. Intro, then the test sign-in.
adb shell am start -W -n "$activity" > /dev/null
tap "Yes"
tap "Begin Awakening"
wait_for "Continue with Google" > /dev/null
# shellcheck disable=SC2046 # "x y"
adb shell input tap $(reveal "Email")
sleep 1
adb shell input text "$email"
hide_keyboard
# shellcheck disable=SC2046
adb shell input tap $(reveal "Send test link")
wait_for "Sign in with token" > /dev/null
shot 1-sign-in
# shellcheck disable=SC2046
adb shell input tap $(reveal "Sign in with token")

# Home (asking first about the new day if the phone thinks one began).
home=""
for _ in $(seq 60); do
  if [ -n "$(find_text "NEXT UP")" ]; then home=yes && break; fi
  xy=$(find_text "Ready for the new day?")
  if [ -n "$xy" ]; then tap "Yes"; fi
  alive "signing in"
  sleep 1
done
[ -n "$home" ] || fail "Home never showed today's quest after signing in"
shot 2-today

# 3. The first exercise: every set (skipping the rests), then how it felt.
tap "Start"
wait_for "Tap when done" > /dev/null
shot 3-exercise
for _ in $(seq 12); do
  if [ -n "$(find_text "HOW DID THAT FEEL?")" ]; then break; fi
  # shellcheck disable=SC2086 # "x y"
  xy=$(find_text "Tap when done") && [ -z "$xy" ] || adb shell input tap $xy
  # shellcheck disable=SC2086
  xy=$(find_text "Skip") && [ -z "$xy" ] || adb shell input tap $xy
  alive "doing a set"
  sleep 1
done
# shellcheck disable=SC2046
adb shell input tap $(reveal "Okay")
wait_for "EXERCISE COMPLETE" > /dev/null
shot 4-exercise-done
# shellcheck disable=SC2046
adb shell input tap $(reveal "Back to Today")
wait_for "NEXT UP" > /dev/null

# The daily check-in, with its answers as they start.
# shellcheck disable=SC2046
adb shell input tap $(reveal "Daily check-in")
wait_for "How is your body today?" > /dev/null
shot 5-checkin
# shellcheck disable=SC2046
adb shell input tap $(reveal "Save check-in")
wait_for "NEXT UP" > /dev/null

# 4. Every tab, each with something only its screen shows once the Worker answered.
tap "Status"
wait_for "PROFILE" > /dev/null
shot 6-status
reveal "YOUR LADDERS" > /dev/null # below the fold
shot 6-status-ladders
tap "Party"
wait_for "WITH FRIENDS" > /dev/null
shot 7-party
tap "Titles"
wait_for "unlocked" 40 contains > /dev/null
shot 8-titles
tap "Settings"
wait_for "REMINDERS" > /dev/null
shot 9-settings
adb shell input keyevent KEYCODE_BACK # another tab's Back goes to Today
wait_for "NEXT UP" > /dev/null
alive "walking the tabs"

# 5. The Worker has the sets, the rating and the check-in.
synced=""
for _ in $(seq 45); do
  if call GET /v1/quests "" "$access" | python3 -c '
import json, sys
d = json.load(sys.stdin)
q = next(q for q in d["quests"] if q["date"] == d["today"])
first = min(q["exercises"], key=lambda e: e["position"])
sys.exit(0 if q["checkedIn"] and first["rating"] == "okay" and None not in first["done"] else 1)'; then
    synced=yes && break
  fi
  sleep 2
done
[ -n "$synced" ] || fail "the Worker never got today's sets, rating and check-in from the app"

adb logcat -d -b crash > "$out/crash.txt" 2>/dev/null || true
adb logcat -d > "$out/logcat.txt" 2>/dev/null || true
if grep -q "$pkg" "$out/crash.txt"; then fail "Rank Zero crashed (crash.txt)"; fi
if grep -q "ANR in $pkg" "$out/logcat.txt"; then fail "Rank Zero stopped responding (ANR, logcat.txt)"; fi

cat > "$out/summary.md" <<EOF
### Signed in on the optimised build

Signed in against a local Worker, did today's first exercise and the check-in, opened every tab,
and the Worker got the sets, the rating and the check-in. No crash, no ANR.
EOF
cat "$out/summary.md"
