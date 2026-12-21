#!/usr/bin/env bash
# Starts a local Worker (the dev env in backend/wrangler.jsonc: AI off, WebAuthn passkeys enabled)
# on 127.0.0.1:8787 in the background for CI checks. Its signing secrets are generated ephemerally
# and discarded with the runner.
set -euo pipefail
cd "$(dirname "$0")/../backend"
npm ci --no-audit --no-fund > /dev/null
printf 'JWT_SECRET=%s\nRECOVERY_PEPPER=%s\n' "$(openssl rand -hex 32)" "$(openssl rand -hex 32)" > "$RUNNER_TEMP/e2e.vars"
npx wrangler d1 migrations apply DB --local --persist-to "$RUNNER_TEMP/wrangler-state" > /dev/null
nohup npx wrangler dev --env-file "$RUNNER_TEMP/e2e.vars" --persist-to "$RUNNER_TEMP/wrangler-state" \
  --ip 127.0.0.1 --port 8787 > "$RUNNER_TEMP/wrangler.log" 2>&1 &
