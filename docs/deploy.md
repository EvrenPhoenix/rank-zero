# Deploy

## Environments
| Env | Worker name | Trigger |
|---|---|---|
| dev | local `wrangler dev` | you |
| staging | `rank-zero-api-staging` | manual workflow **Deploy** (`target: staging`) |
| production | `rank-zero-api` | manual workflow **Deploy** (`target: staging-and-production`, type `deploy production`; staging runs first) |

## Staging
- URL: **https://rank-zero-api-staging.assistant-service.workers.dev** (`/health`, `/v1/config`, `/openapi.json`)
- Resources (free plan, test data only): D1 `rank-zero-staging` (`93f4f19e-…`), KV `rank-zero-config-staging`. IDs are in `backend/wrangler.jsonc`.
- AI is **on** for Challengers who opt in (`AI_ENABLED="true"`, `AI_DAILY_CAP="50"`, the `NVIDIA_API_KEY` secret set by Evren; `/health` says `"ai": true`). See "Switching AI on". Every route is rate-limited per IP (120/min).
- Deployed manually from `main` via **Actions → Deploy → Run workflow** (`.github/workflows/deploy.yml`), which uses the `production` environment (`CLOUDFLARE_API_TOKEN` secret and `CLOUDFLARE_ACCOUNT_ID` variable), runs lint, format, typecheck, tests, contract checks and a reference dry-run build, migrates D1, deploys, verifies `index.js` byte for byte (plus source-map semantic content), and smoke-tests `/health` and `/v1/me`. Nothing deploys automatically on push. As a fallback, run `cd backend && npm run deploy:staging` locally.

### Cloudflare API token (for CI)
Store a scoped account token (`github-actions-rank-zero`: *Workers Scripts Read/Write*, *Account Settings Read*, *D1 Read/Write*, *Workers KV Storage Read/Write*, *Queues Read/Write*, expiring in 1 year) as the `CLOUDFLARE_API_TOKEN` secret inside the **`production`** GitHub environment (restricted to `main`), with `CLOUDFLARE_ACCOUNT_ID` as an environment variable.

## Passkeys & Digital Asset Links (ADR-0016)
Google Sign-In and password-based auth are permanently removed. Real-device Android passkeys require **Digital Asset Links** served from `GET /.well-known/assetlinks.json`:

1. Extract the **SHA-256** signing certificate fingerprint from your upload keystore:
   ```bash
   keytool -list -v -keystore <upload.jks> -alias rankzero-upload | grep SHA256
   ```
2. Set `ASSETLINKS_SHA256_FINGERPRINTS` (comma-separated uppercase colon-hex fingerprints) and `ASSETLINKS_PACKAGE_NAME` (`app.rankzero.android.debug` for staging; `app.rankzero.android` for production) in `backend/wrangler.jsonc`.
3. Before promoting publicly on X, bind a permanent custom domain (e.g. `api.rankzero.app`) and set `RP_ID` and `WEBAUTHN_ORIGINS` to that domain. WebAuthn passkeys are permanently tied to `RP_ID`.
4. (Recommended) Set a dedicated recovery key pepper secret:
   ```bash
   npx wrangler secret put RECOVERY_PEPPER --env staging
   npx wrangler secret put RECOVERY_PEPPER --env production
   ```
   (When omitted, a domain-separated HMAC-SHA256 sub-key is safely derived from `JWT_SECRET`.)

## Android signing
Release builds are signed with the **upload key** (Play App Signing holds the real app-signing key, so a lost upload key can be reset through Play Console).
CI secrets: `RZ_UPLOAD_KEYSTORE_BASE64`, `RZ_UPLOAD_KEYSTORE_PASSWORD` (alias defaults to `rankzero-upload`; PKCS12 uses the same password for the key).
Backup: owner's private Google Drive folder **"Rank Zero - Signing Key (PRIVATE)"** (keystore as base64 text, credentials, restore steps). Never share it.
Without them, CI still builds an **unsigned** AAB and warns.

## Worker placement (latency)
D1 lives in one region; the Worker by default runs next to the player. Each D1 query then crosses the distance, and a request makes many. Staging pins the Worker next to its D1 (`placement.region = "aws:us-east-1"`, D1 region ENAM): before that, a sync from Asia took 7-15 s.
When production is created, either create its D1 near most players (location hint) or set its `placement.region` to match its D1. Check the D1 region with the Cloudflare API (`running_in_region`).

## Switching AI on (owner decision, ADR-0013)
Staging status (owner decisions 2026-12-11, 12-12): steps 1, 3 and 6 are done in `wrangler.jsonc` (laguna + nemotron fallback, reasoning `none`, `AI_ENABLED="true"`, `AI_DAILY_CAP="50"`, the `AI_QUEUE` producer and consumer). Step 2 is done (queue created 2026-12-12, CI token has Queues Edit). Step 4 is done too (Evren added the `NVIDIA_API_KEY` secret in the Cloudflare dashboard on 2026-12-12: Workers & Pages → rank-zero-api-staging → Settings → Variables and Secrets). Without the key secret, `isAiEnabled` stays false and nothing runs. Only players who switch on "System tuning (AI)" in Settings are ever tuned. Production stays off.

To switch it on for **staging** only:
1. Pick the model (`docs/ai-eval.md`; re-run `npm run ai:eval` first) and set `AI_MODEL` in `backend/wrangler.jsonc` (staging), plus `AI_FALLBACK_MODEL` if wanted. For reasoning models (e.g. Nemotron 3.5) also set `AI_REASONING_EFFORT` to `"none"`.
2. Cloudflare API token used by CI: add *Account · Queues · Edit*. Create the queue once: `npx wrangler queues create rank-zero-ai-staging`.
3. In `wrangler.jsonc` staging, add `"queues": { "producers": [{ "binding": "AI_QUEUE", "queue": "rank-zero-ai-staging" }], "consumers": [{ "queue": "rank-zero-ai-staging", "max_batch_size": 5, "max_batch_timeout": 5, "max_retries": 1 }] }` (copy of the top-level block).
4. A **fresh** NVIDIA key (rotate the test key): `npx wrangler secret put NVIDIA_API_KEY --env staging`.
5. Optional: create an AI Gateway with a custom provider for `https://integrate.api.nvidia.com` and set `AI_GATEWAY_URL` (staging) to `https://gateway.ai.cloudflare.com/v1/<account>/<gateway>/custom-<slug>/v1`.
6. Set `AI_ENABLED` to `"true"` for staging, keep `AI_DAILY_CAP` low (e.g. `"50"`), and keep the config test in `backend/test/ai-guard.test.ts` in step (production off; staging model and cap). Merge.
Switch off: `AI_ENABLED="false"` (or delete the secret). Watch `ai_generations` (status counts) and the gateway's logs.

## Push notifications (Firebase, ADR-0014)
Needed only for party nudges (Phase 2, build step 7). Free **Spark** plan: never add a card or upgrade to Blaze. Never paste either file into a chat.

1. **Create the project:** on console.firebase.google.com (signed in), **Create a project** → name `Rank Zero` → continue; switch **Google Analytics off** → **Create project**.
2. **Register the test app:** on the project page, **Add app** → **Android** → package name `app.rankzero.android.debug`, nickname `Rank Zero test` → **Register app** → **Download google-services.json**. Skip the remaining SDK steps (**Next**, **Next**, **Continue to console**); Claude does those in code.
3. **App file → GitHub secret:** GitHub → `rank-zero` repo → **Settings** → **Secrets and variables** → **Actions** → **New repository secret**. Name `GOOGLE_SERVICES_JSON`; value: the whole content of `google-services.json` → **Add secret**. From a computer instead: `gh secret set GOOGLE_SERVICES_JSON < google-services.json`.
4. **Server key → Worker secret:** Firebase → gear icon → **Project settings** → **Service accounts** → **Generate new private key** → **Generate key** (a JSON file downloads). Then in Cloudflare: **Workers & Pages** → `rank-zero-api-staging` → **Settings** → **Variables and Secrets** → **Add**. Type **Secret**, name `FCM_SERVICE_ACCOUNT`, value: the whole content of that file → save/deploy. From a computer instead: in `backend/`, `npx wrangler secret put FCM_SERVICE_ACCOUNT --env staging < key.json`. Then **delete the downloaded key file**.
5. Tell Claude "Firebase done". The release package `app.rankzero.android` is added the same way before a Play release.

The app file holds Firebase's app key. Google designs it to ship inside apps (it names the project and isn't a secret), but it is the one exception to "no API keys in the app" and needs Evren's OK (ADR-0014).

## GitHub Releases
- Pushing a semver tag (`vX.Y.Z`) or triggering **Actions → Release → Run workflow** (`.github/workflows/release.yml`) builds and signs the release AAB and optimised APK, checks kept game strings (`scripts/check-apk-game-strings.sh`), verifies signatures (`apksigner verify`, `jarsigner -verify`), generates `SHA256SUMS.txt`, and publishes a GitHub Release.
- Each release attaches `rank-zero.apk` (canonical asset keeping `https://github.com/EvrenPhoenix/rank-zero/releases/latest/download/rank-zero.apk` permanently valid across releases), `rank-zero-<tag>.apk`, and `SHA256SUMS.txt`.
- The workflow fails if `RZ_UPLOAD_KEYSTORE_BASE64` or `RZ_UPLOAD_KEYSTORE_PASSWORD` is missing so an unsigned APK is never published.

## Artifacts
Actions → **Android release build** run → *Artifacts*: `rank-zero-release-aab` (for Play Console), `rank-zero-test-apk` (optimised R8 APK for phone testing), and `rank-zero-debug-apk` (debuggable fallback).
