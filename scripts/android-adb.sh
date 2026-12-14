# Helpers for the scripts that drive Rank Zero over adb (android-smoke.sh, android-e2e.sh).
# Source it after setting $out (where screenshots and logs go) and $pkg (the app's package).

shot() { adb exec-out screencap -p > "$out/$1.png" 2>/dev/null || true; }

# On stderr, so it shows even from inside $(...); exits the script (or the $(...), which set -e
# then turns into the script's exit).
fail() {
  echo "::error::$1" >&2
  adb logcat -d -b crash > "$out/crash.txt" 2>/dev/null || true
  adb logcat -d > "$out/logcat.txt" 2>/dev/null || true
  shot failure
  adb exec-out cat /sdcard/rz-ui.xml > "$out/failure-ui.xml" 2>/dev/null || true
  sed -n 1,60p "$out/crash.txt" >&2 2>/dev/null || true
  exit 1
}

alive() {
  [ -n "$(adb shell pidof "$pkg" | tr -d '\r')" ] || fail "Rank Zero is not running after: $1"
}

# Prints "x y", the centre of the first node on screen whose text or description is exactly $1
# (with $2 = contains: has $1 in it). Prints nothing when there is none.
find_text() {
  adb shell uiautomator dump /sdcard/rz-ui.xml > /dev/null 2>&1 || return 0
  adb exec-out cat /sdcard/rz-ui.xml 2> /dev/null | python3 -c '
import re, sys
import xml.etree.ElementTree as ET
want, mode = sys.argv[1], sys.argv[2]
try:
    root = ET.fromstring(sys.stdin.read())
except ET.ParseError:
    sys.exit(0)
for node in root.iter("node"):
    texts = [t for t in (node.get("text"), node.get("content-desc")) if t]
    if any(t == want or (mode == "contains" and want in t) for t in texts):
        x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", node.get("bounds", "")))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
' "$1" "${2:-exact}"
}

# Waits up to $2 seconds (default 40) for the text $1 ($3 = contains: any text with $1 in it)
# and prints its centre.
wait_for() {
  local text=$1 seconds=${2:-40} xy=""
  for _ in $(seq "$seconds"); do
    xy=$(find_text "$text" "${3:-exact}")
    if [ -n "$xy" ]; then
      echo "$xy"
      return 0
    fi
    alive "waiting for \"$text\""
    sleep 1
  done
  fail "\"$text\" never appeared on screen"
}

# Taps the text $1 once it shows (waiting up to $2 seconds, default 40).
tap() {
  local xy
  xy=$(wait_for "$1" "${2:-40}")
  sleep 1 # let it settle into place
  # shellcheck disable=SC2086 # "x y" splits into two arguments on purpose
  adb shell input tap $xy
}

# Fails if a control of the app on screen (clickable, checkable or held) has no name for a screen
# reader: no text or description on it or anything inside it. That's what TalkBack has to go on,
# and it differs from the Robolectric transcript (ScreenshotTest), which can't see, for one,
# that Android leaves see-through text out (#145, the dock's resting tabs).
check_names() {
  local nameless
  adb shell uiautomator dump /sdcard/rz-ui.xml > /dev/null 2>&1 || return 0
  nameless=$(adb exec-out cat /sdcard/rz-ui.xml 2> /dev/null | python3 -c '
import re
import sys
import xml.etree.ElementTree as ET
try:
    root = ET.fromstring(sys.stdin.read())
except ET.ParseError:
    sys.exit(0)
def box(node):
    return [int(v) for v in re.findall(r"-?\d+", node.get("bounds") or "")]
def check(node, view):
    b = box(node)
    if node.get("scrollable") == "true" and len(b) == 4:
        view = b
    for child in node.findall("node"):
        check(child, view)
    if node.get("package") != sys.argv[1]:
        return
    if "true" not in (node.get("clickable"), node.get("checkable"), node.get("long-clickable")):
        return
    # A control cut off by its list: the text out of view is not in the dump, while a screen
    # reader still reads it (and scrolls to it). It is checked once it is in full view.
    if view and len(b) == 4 and (b[0] < view[0] or b[1] < view[1] or b[2] > view[2] or b[3] > view[3]):
        return
    if not any(n.get("text") or n.get("content-desc") for n in node.iter("node")):
        print(node.get("class"), "at", node.get("bounds"))
check(root, None)
' "$pkg")
  [ -z "$nameless" ] || fail "on $1, controls with no name for a screen reader: $nameless"
}
