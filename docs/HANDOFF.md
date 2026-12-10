# HANDOFF: read this first (updated 2026-12-10: Phase 1 wrapped up, waiting on Evren)

A new Claude session continues from here with no memory of the previous one.
Read this file, then `CLAUDE.md` (working rules), then `docs/progress.md`. HANDOFF updates go through PRs like everything else (never pushed straight to main).

## 1. Project and phase
**Rank Zero**: original fitness RPG for Android ("Everyone starts at zero."). Real workouts as daily quests, XP/stats, ranks E→S; later parties, guilds, Rifts, dungeons. Owner: **Evren** (GitHub `EvrenPhoenix`), often on a phone: keep summaries short.
Monorepo: `android/` (Kotlin/Compose), `backend/` (Cloudflare Worker, Hono, D1, KV), `shared/` (game config, test vectors, OpenAPI), `docs/`.
**Current phase: Phase 1 (solo MVP): built, merged, deployed to staging, E2E re-verified. Waiting for Evren's phone test + OK.** Next phase after OK: 1.5 (AI quests, `docs/roadmap.md`). Do not start it without that OK.

## 2. Merged to `main` and deployed to staging
- Phase 0 foundation (PRs #1, #8, #9).
- Phase 1: #11 quest engine, #12 backend API, #13 rate-limit test fix, #14 Android app, #15 pre-generated quest fix (migration 0003), #16 Phase 1 docs + phone checklist (`docs/demo/phase-1.md`). All merged 2026-12-10; Deploy staging green.
- Staging E2E re-run after #15 (main `f7e9a2a`): 16/16 checks (sign-in → profile → settings → Awakening with a partial push-up → wall push-ups → tomorrow pre-cached as `normal`, not `recovery` → complete quest → 125 XP, level 2, streak 1, title → idempotent replay → export → no AI route → delete).
- **Debug APK for the phone** (signed with the upload key): Deploy staging run 48512583770, artifact `rank-zero-debug-apk`, https://github.com/EvrenPhoenix/rank-zero/actions/runs/48512583770/artifacts/16388150277 (expires 2027-01-09; a newer Deploy staging run on main also works).

## 3. Open PRs
None from Phase 1. (This handoff update came in through its own small docs PR from `claude/upbeat-ride-jdm6nf`.)

## 4. Next steps, in order
1. **Phone test feedback (2026-12-10):** "It's perfect", but buttons need to feel much more responsive. Fixed in **PR #19** (merged, deployed; new APK: Deploy staging run 48554819753, https://github.com/EvrenPhoenix/rank-zero/actions/runs/48554819753/artifacts/16410632415): visible cyan press ripple everywhere (screens without a Surface rippled black-on-black), GlowButton press-in + spinner while busy, animated energy edge reads its phase only while drawing (it recomposed every button/panel/exercise card each frame), main nav fade 700 ms → 150 ms. Waiting for Evren to re-test. Open question for Evren (asked, no answer yet): make the phone build an optimised, non-debuggable build (same package `app.rankzero.android.debug`, so sign-in keeps working) since debuggable Compose builds are much slower.
2. Wait for Evren's **OK for Phase 1.5**. Fix anything else they report first (small PRs).
3. After the OK: start Phase 1.5 per `docs/roadmap.md` (AI stays behind `requireAi`; AI off on staging/production until Evren says otherwise).

## 5. Setup facts
- **Tests**: `cd backend && npm ci && npm run lint && npm run typecheck && npm test && npm run openapi:check && npm run vectors:check`. Android (JDK 21, SDK platform 37.1 at `/opt/android-sdk` if installed; set `sdk.dir` in `android/local.properties`): `cd android && ./gradlew :core:domain:test :core:data:testDebugUnitTest :app:assembleDebug`.
- **CI** (`.github/workflows/`): `ci.yml` on PRs/main (secret scan, backend, Android tests + lint + debug APK); `deploy-staging.yml` on push to main (Worker deploy + JWT secret if missing + smoke test; signed AAB + upload-key-signed debug APK); `deploy-production.yml` manual (type `deploy production`; production D1/KV don't exist yet: ask Evren first).
- **Staging**: https://rank-zero-api-staging.assistant-service.workers.dev (Cloudflare account `43f672781197cf875864f0ec7e414d98`, free plan). D1 `rank-zero-staging`, KV `rank-zero-config-staging`. AI is **off** (`AI_ENABLED=false`, no NVIDIA key on the Worker).
- **Secret names only** (values never in git or chat): GitHub Actions `CLOUDFLARE_API_TOKEN`, `RZ_UPLOAD_KEYSTORE_BASE64`, `RZ_UPLOAD_KEYSTORE_PASSWORD`. Worker secret `JWT_SECRET` (created by CI). Local `backend/.dev.vars`: `NVIDIA_API_KEY`, `JWT_SECRET` (git-ignored; recreate from `.dev.vars.example`). Signing-key backup: Evren's private Drive folder "Rank Zero - Signing Key (PRIVATE)".
- **Access from a Claude session**: git push via the session proxy; REST API via `gh api` (worked on 2026-12-10; fallback `curl https://api.github.com/...` with `Content-Type: application/json` on POST/PUT). No GraphQL, no Actions secrets. Cloudflare via the Cloudflare MCP connector.
- **Staging E2E without Google** (settings need 2-6 training days (`shared/game-config/rules.json`), e.g. `[1,2,3,4,5]`; 7 days → 400): `POST /v1/auth/magic-link` for a throwaway email → read the token from Workers logs (Cloudflare API `POST /accounts/{id}/workers/observability/telemetry/query`, filter `$metadata.service = rank-zero-api-staging`, logs lag ~2 min) → `POST /v1/auth/magic-link/verify` → exercise the API → `DELETE /v1/me` to clean up. Send a User-Agent header from scripts (Cloudflare blocks Python's default).

## 6. Google Sign-In
- Google Cloud project **`rank-zero-517304`**, consent screen External, **Testing** (only test users; publishing needs Evren's OK).
- **Web client ID** (public, already configured in `backend/wrangler.jsonc` and `android/app/build.gradle.kts`): `580909247682-214gqddllth5o1qhb86kt6fjnk6780jk.apps.googleusercontent.com`.
- **Android OAuth client: created by Evren 2026-12-10**: client ID `580909247682-ce1197ddrqcp8eqk6ct5u57p55uafrgf.apps.googleusercontent.com`, package `app.rankzero.android.debug`, SHA-1 `D6:C5:95:C7:5F:23:4C:8F:C1:BB:3A:D3:62:E7:E8:88:35:5E:9D:88` (upload key; CI signs debug builds with it). No app or Worker config uses this ID: Google matches the Android client by package + SHA-1, and the app/Worker keep using the Web client ID. A release client (`app.rankzero.android`, same SHA-1) doesn't exist yet: needed only for release builds.
- **Test users** on the consent screen: two of Evren's accounts (see the consent screen; addresses deliberately not in the repo). Never use Evren's main address for testing or anywhere in the repo.

## 7. Decisions and gotchas (details in `docs/decisions/` and `CLAUDE.md`)
- Original IP only: **Challenger** (never Hunter/Player), **Rift** (never Gate); banned-terms test; all game wording in `shared/game-config/game-strings.en.json`.
- Safety rules are code (ADR-0011): 0/partial push-ups → **wall push-ups**; weekly volume ≤110%; one stage at a time after 2 target hits; rest + light days; recovery 70% / slipping one set after missed training days; pain → gentle mobility; no diet/weight wording. Engine changes: update TS + Kotlin, run `npm run vectors`, review.
- Work only through PRs into main (no branch protection on the free plan); merge with `rebase` after CI is green. Ask Evren before anything that costs money, needs a payment method, is hard to undo, or makes something public. Cloudflare free plan only; **R2 not enabled**.
- Kotlin pinned 2.4.21 (Hilt), compileSdk 37.1, `backend/.npmrc` legacy-peer-deps. Robolectric's `nativeruntime-dist-compat` jar is rate-limited (429) from Claude sessions, so **app UI tests and lint only run in CI**.
- Verify scripted edits (a `str.replace` that matches nothing fails silently; PR #8's "fix" changed nothing). Rate-limit tests must tolerate 60 s window rollover.
- NVIDIA key must be rotated before going public (Evren).

## 8. Waiting on Evren
- Test the Phase 1 APK on the phone and give the OK for Phase 1.5.
- Later: rotate the NVIDIA test key before anything goes public.
