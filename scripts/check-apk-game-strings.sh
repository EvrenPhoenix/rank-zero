#!/usr/bin/env bash
# Fails if an APK is missing any game string from shared/game-config/game-strings.en.json.
# Game wording is looked up by name at runtime, so a string the resource shrinker dropped
# shows up on screen as a raw key ("daily_checkin"). Usage: scripts/check-apk-game-strings.sh app.apk
set -euo pipefail
apk="${1:?usage: $0 <apk>}"
root="$(cd "$(dirname "$0")/.." && pwd)"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
aapt2="$(ls -d "$sdk"/build-tools/*/aapt2 2>/dev/null | sort -V | tail -1 || true)"
[ -x "$aapt2" ] || { echo "aapt2 not found (set ANDROID_HOME)" >&2; exit 2; }
"$aapt2" dump resources "$apk" > "${TMPDIR:-/tmp}/rz-apk-resources.txt"
python3 - "$root/shared/game-config/game-strings.en.json" "${TMPDIR:-/tmp}/rz-apk-resources.txt" <<'PY'
import json, re, sys
strings = json.load(open(sys.argv[1]))
prefixes = {"terms": "term_", "system_lines": "system_", "exercises": "ex_", "titles": "title_"}
want = {p + k for section, p in prefixes.items() for k in strings[section]}
have = set(re.findall(r"string/([a-z0-9_]+)", open(sys.argv[2]).read()))
missing = sorted(want - have)
if missing:
    print(f"::error::{len(missing)} of {len(want)} game strings are missing from the APK, e.g. {', '.join(missing[:8])}")
    sys.exit(1)
print(f"OK: all {len(want)} game strings are in the APK")
PY
