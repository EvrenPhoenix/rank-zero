#!/usr/bin/env bash
# Signs in to the optimised e2e build (build type "e2e": R8 like staging, talks to a local Worker
# at 127.0.0.1:8787 on the phone, which `adb reverse` carries to the computer's port) and walks the app the way a
# Challenger's first day goes, failing on a crash, an ANR or a screen that never shows:
#   1. makes a Challenger on the local Worker (profile, schedule with today a training day, the
#      Awakening), so the app opens on Home;
#   2. answers the intro and signs in with the test sign-in (email, then the token the dev
#      Worker hands back);
#   3. does the first exercise of today's quest (every set, a rest skipped, a rating), and the
#      daily check-in;
#   4. opens every tab (Status, Party, Titles, Settings) and goes back to Today;
#   5. does the rest of the quest, the first exercise of it with the Worker out of reach (the app keeps it
#      and sends it once the Worker is back; a timed set runs its timer out), and closes the notices it
#      brings (the first title at least, from the Worker's answer);
#   6. makes a party, opens its chat (live over the Worker's socket) and sends a message;
#   7. checks on the Worker that the whole quest, the ratings and the check-in arrived (SyncWorker),
#      and that the message did.
# Every screen it visits, each notice included, must name each control for a screen reader
# (check_names).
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
mkdir -p "$out"
# shellcheck source=scripts/android-adb.sh
. "$(dirname "$0")/android-adb.sh"

# Calls the Worker: call <method> <path> [json body] [token]; prints the answer, fails on an error.
call() {
  local method=$1 path=$2 body=${3:-} token=${4:-} args=()
  [ -z "$body" ] || args+=(-H "Content-Type: application/json" --data "$body")
  [ -z "$token" ] || args+=(-H "Authorization: Bearer $token")
  curl -sS --fail-with-body -X "$method" "${args[@]}" "$api$path" || fail "$method $path failed"
}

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

# A notice (a new title, level, rank or stage) comes over any screen once a sync answers: each one
# is photographed, must name its controls and is closed with Continue. Returns 1 when none shows.
notices=0
close_notice() {
  local xy
  xy=$(find_text "Continue")
  [ -n "$xy" ] || return 1
  notices=$((notices + 1))
  shot "notice-$notices"
  check_names "a notice"
  # shellcheck disable=SC2086 # "x y"
  adb shell input tap $xy
  sleep 1
}

# Does every set of the open exercise (rests skipped, a timer run out, notices closed), then
# rates it Okay.
do_sets() {
  local xy
  for _ in $(seq 240); do
    if [ -n "$(find_text "HOW DID THAT FEEL?")" ]; then break; fi
    close_notice || true
    for button in "Tap when done" "Start timer" "Skip"; do
      xy=$(find_text "$button")
      # shellcheck disable=SC2086 # "x y"
      if [ -n "$xy" ]; then adb shell input tap $xy; fi
    done
    alive "doing a set"
    sleep 1
  done
  # shellcheck disable=SC2046 # "x y"
  adb shell input tap $(reveal "Okay")
}

# 1. A Challenger on the Worker (prints username, account password and the script's own tokens).
read -r username account_pw access refresh <<< "$("$(dirname "$0")/e2e-challenger.sh" "$api")" || fail "could not set up a Challenger on $api"
[ -n "${access:-}" ] || fail "could not set up a Challenger on $api"

# Finds the bottom-most node matching $1 (used when the mode chip and submit button share "Sign in").
find_bottom_text() {
  adb shell uiautomator dump /sdcard/rz-ui.xml > /dev/null 2>&1 || return 0
  adb exec-out cat /sdcard/rz-ui.xml 2> /dev/null | python3 -c '
import re, sys
import xml.etree.ElementTree as ET
want = sys.argv[1]
try:
    root = ET.fromstring(sys.stdin.read())
except ET.ParseError:
    sys.exit(0)
best = None
for node in root.iter("node"):
    texts = [t for t in (node.get("text"), node.get("content-desc")) if t]
    if any(t == want for t in texts):
        x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", node.get("bounds", "")))
        if best is None or y2 > best[0]:
            best = (y2, (x1 + x2) // 2, (y1 + y2) // 2)
if best:
    print(best[1], best[2])
' "$1"
}

# An access token lasts 15 minutes and the walk takes longer: the checks on the Worker first swap
# the script's own refresh token (not the app's) for a new pair.
fresh_access() {
  local tokens
  tokens=$(call POST /v1/auth/refresh "{\"refreshToken\":\"$refresh\"}")
  access=$(python3 -c 'import json, sys; print(json.load(sys.stdin)["accessToken"])' <<< "$tokens")
  refresh=$(python3 -c 'import json, sys; print(json.load(sys.stdin)["refreshToken"])' <<< "$tokens")
}

adb wait-for-device
for scale in window_animation_scale transition_animation_scale animator_duration_scale; do
  adb shell settings put global "$scale" 0
done
adb uninstall "$pkg" > /dev/null 2>&1 || true
adb install -g "$apk" > /dev/null || fail "the APK did not install"
# The app's 127.0.0.1:8787 goes over adb to the Worker's port here, emulator network or not.
port=${api%/}
port=${port##*:}
adb reverse tcp:8787 "tcp:$port" > /dev/null || fail "adb reverse to the Worker failed"
adb logcat -c

# 2. Intro, then username + account password sign-in.
adb shell am start -W -n "$activity" > /dev/null
tap "Yes"
tap "Begin Awakening"
wait_for "Sign in with your username and account password." > /dev/null
# shellcheck disable=SC2046 # "x y"
adb shell input tap $(reveal "Username")
sleep 1
adb shell input text "$username"
# shellcheck disable=SC2046 # "x y"
adb shell input tap $(reveal "Account password")
sleep 1
adb shell input text "$account_pw"
hide_keyboard
shot 1-sign-in
check_names "sign-in"
submit_xy=$(find_bottom_text "Sign in")
[ -n "$submit_xy" ] || fail "Sign in submit button not found"
# shellcheck disable=SC2086 # "x y"
adb shell input tap $submit_xy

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
check_names "Today"

# 3. The first exercise: every set (skipping the rests), then how it felt.
tap "Start"
wait_for "Tap when done" > /dev/null
shot 3-exercise
check_names "the exercise"
do_sets
wait_for "EXERCISE COMPLETE" > /dev/null
shot 4-exercise-done
check_names "the finished exercise"
# shellcheck disable=SC2046
adb shell input tap $(reveal "Back to Today")
wait_for "NEXT UP" > /dev/null

# The daily check-in, with its answers as they start.
# shellcheck disable=SC2046
adb shell input tap $(reveal "Daily check-in")
wait_for "How is your body today?" > /dev/null
shot 5-checkin
check_names "the check-in"
# shellcheck disable=SC2046
adb shell input tap $(reveal "Save check-in")
wait_for "NEXT UP" > /dev/null

# 4. Every tab, each with something only its screen shows once the Worker answered.
tap "Status"
wait_for "PROFILE" > /dev/null
shot 6-status
check_names "Status"
reveal "YOUR LADDERS" > /dev/null # below the fold
shot 6-status-ladders
check_names "Status (scrolled)"
tap "Party"
wait_for "WITH FRIENDS" > /dev/null
shot 7-party
check_names "Party"
tap "Titles"
wait_for "unlocked" 40 contains > /dev/null
shot 8-titles
check_names "Titles"
tap "Settings"
wait_for "REMINDERS" > /dev/null
shot 9-settings
check_names "Settings"
adb shell input keyevent KEYCODE_BACK # another tab's Back goes to Today
wait_for "NEXT UP" > /dev/null
alive "walking the tabs"

# 5. The rest of the quest, one exercise straight into the next, then the notices it brings. The first of
#    these is done with the Worker out of reach (offline-first: the phone keeps each action and sends it later).
finalized() { # how many of today's exercises the Worker has finished
  call GET /v1/quests "" "$access" | python3 -c '
import json, sys
d = json.load(sys.stdin)
q = next(q for q in d["quests"] if q["date"] == d["today"])
print(sum(1 for e in q["exercises"] if e["finalized"]))'
}
fresh_access
before=$(finalized)
adb reverse --remove tcp:8787 > /dev/null || fail "couldn't cut the app off from the Worker"
offline=yes
reconnect() {
  [ "$(finalized)" = "$before" ] || fail "the Worker got an exercise while the app couldn't reach it"
  adb reverse tcp:8787 "tcp:$port" > /dev/null || fail "adb reverse to the Worker failed"
  offline=""
}
tap "Start"
finish=""
for _ in $(seq 8); do
  do_sets
  finish=""
  for _ in $(seq 40); do
    close_notice || true
    if [ -n "$(find_text "QUEST COMPLETE")" ]; then finish=quest && break; fi
    if [ -n "$(find_text "EXERCISE COMPLETE")" ]; then finish=exercise && break; fi
    sleep 1
  done
  [ -n "$finish" ] || fail "an exercise never finished after its rating"
  if [ -n "$offline" ]; then shot 10-offline-exercise-done && reconnect; fi
  if [ "$finish" = quest ]; then break; fi
  # shellcheck disable=SC2046 # "x y"
  adb shell input tap $(wait_for "Next: " 20 contains)
done
[ "$finish" = quest ] || fail "today's quest never completed"
shot 10-quest-complete
check_names "the finished quest"
# shellcheck disable=SC2046
adb shell input tap $(reveal "Back to Today")
# The first quest earns the first title (and XP): its notice comes with the Worker's answer. The sync that
# failed while the Worker was out of reach is retried with WorkManager's backoff (30 s, 60 s, 120 s, ...):
# Android still saw a network, which a phone without one doesn't (its sync waits for the network instead).
quiet=0
for _ in $(seq 300); do
  if close_notice; then quiet=0; else quiet=$((quiet + 1)); fi
  if [ "$notices" -gt 0 ] && [ "$quiet" -ge 5 ]; then break; fi
  alive "showing the notices"
  sleep 1
done
[ "$notices" -gt 0 ] || fail "finishing the first quest brought no notice (its title)"
shot 11-today-done
check_names "Today, the quest done"

# 6. A party, its invite, and its chat: live, and a message out.
tap "Party"
tap "Create a party"
wait_for "MEMBERS 1/5" > /dev/null
shot 12-party
check_names "the new party"
fresh_access
call GET /v1/party "" "$access" | python3 -c '
import json, sys
p = json.load(sys.stdin)["party"]
sys.exit(0 if p and len(p["inviteCode"] or "") == 8 and len(p["members"]) == 1 else 1)' ||
  fail "the Worker has no party of one with an invite code for this Challenger"
# shellcheck disable=SC2046 # "x y"
adb shell input tap $(reveal "Open chat")
wait_for "LIVE" 40 > /dev/null # (the status shows in caps)
# shellcheck disable=SC2046
adb shell input tap $(wait_for "Message")
adb shell input text "Hello%sfrom%sthe%semulator"
hide_keyboard
tap "Send"
sent=""
for _ in $(seq 30); do
  if call GET /v1/party/chat "" "$access" | python3 -c '
import json, sys
sys.exit(0 if any(m["body"] == "Hello from the emulator" for m in json.load(sys.stdin)["messages"]) else 1)'; then
    sent=yes && break
  fi
  sleep 1
done
[ -n "$sent" ] || fail "the party chat message never reached the Worker"
wait_for "Hello from the emulator" > /dev/null
[ -z "$(find_text "Not sent. Tap to retry.")" ] || fail "the app says the chat message wasn't sent"
shot 13-party-chat
check_names "the party chat"
alive "the party chat"

# 7. The Worker has the whole quest, every rating and the check-in.
fresh_access
synced=""
for _ in $(seq 45); do
  if call GET /v1/quests "" "$access" | python3 -c '
import json, sys
d = json.load(sys.stdin)
q = next(q for q in d["quests"] if q["date"] == d["today"])
done = all(e["rating"] == "okay" and None not in e["done"] for e in q["exercises"])
sys.exit(0 if q["checkedIn"] and done and q["completedAt"] else 1)'; then
    synced=yes && break
  fi
  sleep 2
done
[ -n "$synced" ] || fail "the Worker never got today's whole quest, its ratings and the check-in from the app"

adb logcat -d -b crash > "$out/crash.txt" 2>/dev/null || true
adb logcat -d > "$out/logcat.txt" 2>/dev/null || true
if grep -q "$pkg" "$out/crash.txt"; then fail "Rank Zero crashed (crash.txt)"; fi
if grep -q "ANR in $pkg" "$out/logcat.txt"; then fail "Rank Zero stopped responding (ANR, logcat.txt)"; fi

cat > "$out/summary.md" <<EOF
### Signed in on the optimised build

Signed in against a local Worker, did today's first exercise and the check-in, opened every tab,
then finished the quest (one exercise with the Worker out of reach, sent once it was back) and
closed the $notices notices it brought (each checked for names), made
a party and sent a message in its live chat, and the Worker got the whole quest, every rating, the
check-in and the message. No crash, no ANR.
EOF
cat "$out/summary.md"
