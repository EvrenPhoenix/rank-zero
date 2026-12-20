#!/usr/bin/env bash
# Makes a Challenger on a local Worker using the temporary username + dual-password auth:
# registers, creates profile, sets a schedule with today a training day, and runs the Awakening.
# Prints "<username> <accountPassword> <access token> <refresh token>".
# Used by scripts/android-e2e.sh and CI's baseline profile recording (baseline-profile.yml).
#
# Usage: scripts/e2e-challenger.sh [Worker URL, default http://localhost:8787]
set -euo pipefail

api=${1:-http://localhost:8787}
username="e2e$(date +%s | tail -c 6)${RANDOM}"
username=${username:0:20}
account_pw="E2eAcctPass99"
ownership_pw="E2eOwnerVault77"
fail() {
  echo "::error::$1" >&2
  exit 1
}

# Calls the Worker: call <method> <path> [json body] [token]; prints the answer, fails on an error.
call() {
  local method=$1 path=$2 body=${3:-} token=${4:-} args=()
  [ -z "$body" ] || args+=(-H "Content-Type: application/json" --data "$body")
  [ -z "$token" ] || args+=(-H "Authorization: Bearer $token")
  curl -sS --fail-with-body -X "$method" "${args[@]}" "$api$path" || fail "$method $path failed"
}
field() { python3 -c 'import json, sys; print(json.load(sys.stdin)[sys.argv[1]])' "$1"; }

# Today is a training day (any 6 days that hold today and the
# days on either side, so a phone a few hours off UTC still trains today).
curl -sS --retry 10 --retry-delay 2 --retry-all-errors "$api/health" > /dev/null || fail "no Worker at $api"
tokens=$(call POST /v1/auth/register "{\"username\":\"$username\",\"accountPassword\":\"$account_pw\",\"ownershipPassword\":\"$ownership_pw\"}")
access=$(field accessToken <<< "$tokens")
refresh=$(field refreshToken <<< "$tokens")
days=$(python3 -c '
import datetime
wd = datetime.datetime.now(datetime.timezone.utc).isoweekday()
skip = (wd + 2) % 7 + 1
print(",".join(str(d) for d in range(1, 8) if d != skip))')
call PUT /v1/me/profile "{\"username\":\"$username\",\"avatarId\":\"a01\",\"birthYear\":1995}" "$access" > /dev/null
call PUT /v1/me/settings "{\"goals\":[\"habit\"],\"limitations\":[],\"trainingDays\":[$days],\"timezone\":\"UTC\",\"healthConsent\":true,\"reminderTime\":\"18:30\"}" "$access" > /dev/null
call POST /v1/awakening '{"pushups":0,"pushupsPartial":true,"squats":6,"coreReps":3,"cardioMinutes":12,"cardioMode":"walk"}' "$access" > /dev/null
echo "$username $account_pw $access $refresh"
