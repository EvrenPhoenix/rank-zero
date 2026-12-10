# HANDOFF: read this first (written 2026-12-10, end of a long session)

A new Claude session continues from here with no memory of the previous one.
Read this file, then `CLAUDE.md` (working rules), then `docs/progress.md` **on branch `docs/phase-1`** (newer than main's copy).

## 1. Project and phase
**Rank Zero**: original fitness RPG for Android ("Everyone starts at zero."). Real workouts as daily quests, XP/stats, ranks E→S; later parties, guilds, Rifts, dungeons. Owner: **Evren** (GitHub `EvrenPhoenix`), often on a phone: keep summaries short.
Monorepo: `android/` (Kotlin/Compose), `backend/` (Cloudflare Worker, Hono, D1, KV), `shared/` (game config, test vectors, OpenAPI), `docs/`.
**Current phase: Phase 1 (solo MVP): built, finishing.** Next phase after OK: 1.5 (AI quests).

## 2. Merged to `main` and deployed to staging
- Phase 0 foundation (PRs #1, #8, #9).
- #11 rule-based quest engine (TS authoritative + Kotlin mirror + golden vectors), game config + wording.
- #12 backend: Google Sign-In, sessions, dev/staging magic links, profile/settings/Awakening/status/quests/sync/titles/export/delete, migration 0002, cleanup cron.
- #13 real fix of the window-sensitive rate-limit test (PR #8 had not actually changed it).
- Staging E2E passed with this code (sign-in → Awakening with a partial push-up → wall push-ups 2×5 → complete quest → 120 XP, level 2, streak 1, First Step → idempotent replay → export → no AI route → delete).
- `main` head at handoff: `13d118d` (plus this handoff commit).

## 3. Open PRs (all opened by Claude; none merged)
| PR | Branch | Head | CI | What's left |
|---|---|---|---|---|
| **#14** Android app (solo MVP) | `phase-1/android-app` | `2329124` | **running** at handoff (previous run failed Android lint: 5 errors, fixed in `2329124`) | Wait for green. If lint fails again, download the `android-test-reports` artifact and read `app/build/reports/lint-results-debug.xml` (lint can't run locally, see gotchas). Then merge (rebase). |
| **#15** pre-generated quest fix (`asOf` + `generated_on`, migration 0003) | `fix/precached-quests` | `dfb596a` | ✅ green | After #14 merges: rebase onto main (overlap only `android/core/domain/.../game/Models.kt` + `Engine.kt`: the `asOf` field), re-run CI, merge. Merging deploys migration 0003 to staging. |
| **#16** Phase 1 docs (draft) | `docs/phase-1` | `561ffe9` | ✅ green | Rebase onto main (will conflict on `CLAUDE.md`: keep both the handoff pointer and the new Phase 1 sections), update the "Paused here" block in `docs/progress.md`, mark ready (GitHub UI or close + reopen as non-draft: GraphQL isn't available), merge. Contains `docs/demo/phase-1.md` (phone checklist). |

## 4. Next steps, in order
1. #14 green → merge (`PUT /repos/EvrenPhoenix/rank-zero/pulls/14/merge`, `merge_method: rebase`).
2. Rebase #15 onto main, CI green → merge → wait for **Deploy staging** (migrates D1, deploys, smoke-tests).
3. Rebase #16, finalize docs (Phase 1 "done", remove pause block, link this handoff), merge.
4. Re-run the staging E2E (see "Staging E2E" below) and confirm tomorrow's pre-cached quest is **not** "recovery" right after the Awakening.
5. Get the debug APK link from the latest **Deploy staging** run on `main` (artifact `rank-zero-debug-apk`; this one is signed with the upload key, so Google Sign-In works once the Android client exists). Not the PR CI artifact.
6. Send Evren the end-of-Phase-1 summary (short) + APK link + "how to try it on my phone" checklist (`docs/demo/phase-1.md`: own Awakening with a quarter push-up → wall push-ups, then first daily quest). Then **wait for OK** before Phase 1.5.

## 5. Setup facts
- **Tests**: `cd backend && npm ci && npm run lint && npm run typecheck && npm test && npm run openapi:check && npm run vectors:check`. Android (JDK 21, SDK platform 37.1 at `/opt/android-sdk` if installed; set `sdk.dir` in `android/local.properties`): `cd android && ./gradlew :core:domain:test :core:data:testDebugUnitTest :app:assembleDebug`.
- **CI** (`.github/workflows/`): `ci.yml` on PRs/main (secret scan, backend, Android tests + lint + debug APK); `deploy-staging.yml` on push to main (Worker deploy + JWT secret if missing + smoke test; signed AAB + upload-key-signed debug APK); `deploy-production.yml` manual (type `deploy production`; production D1/KV don't exist yet: ask Evren first).
- **Staging**: https://rank-zero-api-staging.assistant-service.workers.dev (Cloudflare account `43f672781197cf875864f0ec7e414d98`, free plan). D1 `rank-zero-staging`, KV `rank-zero-config-staging`. AI is **off** (`AI_ENABLED=false`, no NVIDIA key on the Worker).
- **Secret names only** (values never in git or chat): GitHub Actions `CLOUDFLARE_API_TOKEN`, `RZ_UPLOAD_KEYSTORE_BASE64`, `RZ_UPLOAD_KEYSTORE_PASSWORD`. Worker secret `JWT_SECRET` (created by CI). Local `backend/.dev.vars`: `NVIDIA_API_KEY`, `JWT_SECRET` (git-ignored; recreate from `.dev.vars.example`). Signing-key backup: Evren's private Drive folder "Rank Zero - Signing Key (PRIVATE)".
- **Access from a Claude session**: git push via the session proxy; REST API via `curl https://api.github.com/...` (needs `Content-Type: application/json` on POST/PUT). No GraphQL, no Actions secrets, `gh` CLI token invalid. Cloudflare via the Cloudflare MCP connector.
- **Staging E2E without Google**: `POST /v1/auth/magic-link` for a throwaway email → read the token from Workers logs (Cloudflare API `POST /accounts/{id}/workers/observability/telemetry/query`, filter `$metadata.service = rank-zero-api-staging`, logs lag ~2 min) → `POST /v1/auth/magic-link/verify` → exercise the API → `DELETE /v1/me` to clean up. Send a User-Agent header from scripts (Cloudflare blocks Python's default).

## 6. Google Sign-In
- Google Cloud project **`rank-zero-517304`**, consent screen External, **Testing** (only test users; publishing needs Evren's OK).
- **Web client ID** (public, already configured in `backend/wrangler.jsonc` and `android/app/build.gradle.kts`): `580909247682-214gqddllth5o1qhb86kt6fjnk6780jk.apps.googleusercontent.com`.
- **Android OAuth client: still pending (Evren)**. Package `app.rankzero.android.debug`, SHA-1 `D6:C5:95:C7:5F:23:4C:8F:C1:BB:3A:D3:62:E7:E8:88:35:5E:9D:88` (upload key; CI signs debug builds with it). Optional second client: `app.rankzero.android`, same SHA-1. Until it exists, the app shows a set-up message; debug builds still offer the test-token sign-in.

## 7. Decisions and gotchas (details in `docs/decisions/` and `CLAUDE.md`)
- Original IP only: **Challenger** (never Hunter/Player), **Rift** (never Gate); banned-terms test; all game wording in `shared/game-config/game-strings.en.json`.
- Safety rules are code (ADR-0011): 0/partial push-ups → **wall push-ups**; weekly volume ≤110%; one stage at a time after 2 target hits; rest + light days; recovery 70% / slipping one set after missed training days; pain → gentle mobility; no diet/weight wording. Engine changes: update TS + Kotlin, run `npm run vectors`, review.
- Work only through PRs into main (no branch protection on the free plan); merge with `rebase` after CI is green. Ask Evren before anything that costs money, needs a payment method, is hard to undo, or makes something public. Cloudflare free plan only; **R2 not enabled**.
- Kotlin pinned 2.4.21 (Hilt), compileSdk 37.1, `backend/.npmrc` legacy-peer-deps. Robolectric's `nativeruntime-dist-compat` jar is rate-limited (429) from Claude sessions, so **app UI tests and lint only run in CI**.
- Verify scripted edits (a `str.replace` that matches nothing fails silently; PR #8's "fix" changed nothing). Rate-limit tests must tolerate 60 s window rollover.
- NVIDIA key must be rotated before going public (Evren).

## 8. Waiting on Evren
- Create the **Android OAuth client** (section 6).
- Test the Phase 1 APK on the phone and give the OK for Phase 1.5.
- Later: rotate the NVIDIA test key before anything goes public.
