#!/usr/bin/env bash
# Starts a local Worker (the dev env in backend/wrangler.jsonc: AI off, sign-in links hand back their
# token) on 127.0.0.1:8787 in the background, for the e2e build on CI's emulator, which reaches it
# through `adb reverse tcp:8787 tcp:8787`. Its signing secret is made here and goes with the runner. Needs Node and npm.
# Used by ci.yml (the emulator job) and baseline-profile.yml.
set -euo pipefail
cd "$(dirname "$0")/../backend"
npm ci --no-audit --no-fund > /dev/null
printf 'JWT_SECRET=%s\n' "$(openssl rand -hex 32)" > "$RUNNER_TEMP/e2e.vars"
npx wrangler d1 migrations apply DB --local --persist-to "$RUNNER_TEMP/wrangler-state" > /dev/null
nohup npx wrangler dev --env-file "$RUNNER_TEMP/e2e.vars" --persist-to "$RUNNER_TEMP/wrangler-state" \
  --ip 127.0.0.1 --port 8787 > "$RUNNER_TEMP/wrangler.log" 2>&1 &
