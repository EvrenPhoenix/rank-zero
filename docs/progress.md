# Progress log

Newest first. One entry per phase (plus notable mid-phase events).

## ⏸ Paused here (2026-12-10 ~05:00 UTC): finishing Phase 1

Nothing is merged or deployed beyond what's listed. Open PRs (all mine, none merged):
- **#14** `phase-1/android-app`: the Android app. Backend + secret-scan CI ✅; **Android CI job was still running** at pause.
- **#15** `fix/precached-quests`: engine `asOf` + `generated_on` (migration 0003), found by the staging E2E. Backend + secret-scan CI ✅; Android job still running.
- **This branch** `docs/phase-1` (draft PR): the Phase 1 docs below + `docs/demo/phase-1.md` + CLAUDE.md updates.

Already merged + deployed to staging: #11 (engine), #12 (backend API), #13 (real rate-limit test fix). Staging E2E passed (see "Verified on staging" below).

**Exact next steps on resume**
1. **#14 CI failed on Android lint** (5 errors, run 48475526419). First: `NonObservableLocale` at `android/app/src/main/kotlin/app/rankzero/android/feature/onboarding/Onboarding.kt:179` (`Locale.getDefault()` inside a composable; use `LocalConfiguration.current.locales[0]` or format day names outside composition). Get the full list from the job log (`Lint found 5 errors`), fix all on `phase-1/android-app`, push, re-check. **#15 CI is green** (head `dfb596a`).
2. Merge #14, then rebase #15 onto main (only `android/core/domain` overlaps: Models.kt/Engine.kt `asOf`), re-run CI, merge #15 (deploys migration 0003 to staging).
3. Rebase this docs branch onto main, mark the PR ready, merge.
4. Re-run the staging E2E (`/tmp/.../e2e/run.py` is gone after a restart: see CLAUDE.md "Staging E2E without Google") and check the pre-cached tomorrow quest is no longer "recovery".
5. Get the debug APK link from the **Deploy staging** run on `main` (signed with the upload key) and send the end-of-phase summary + phone checklist (`docs/demo/phase-1.md`).

**Waiting on the owner**
- Android OAuth client in Google Cloud `rank-zero-517304`: package `app.rankzero.android.debug`, SHA-1 `D6:C5:95:C7:5F:23:4C:8F:C1:BB:3A:D3:62:E7:E8:88:35:5E:9D:88` (Web client ID already received and configured).

## Phase 1 · MVP (solo): built, finishing (2026-12-10)

**Done**
- **Engine** (PR #11, #15): rule-based quests in TS (authoritative) + Kotlin (offline), golden vectors (190 quest cases). Push starts at **wall push-ups** (0 or partial push-ups). Safety in code: weekly volume ≤110%, one stage at a time after 2 target hits, 1-2 rest days + light days, recovery (70%) and slipping (one small set) after missed training days, pain → gentle mobility, limitations respected, no diet/weight wording.
- **Backend** (PR #12, #13, #15): Google Sign-In (ID-token verification), rotating refresh tokens + JWT access tokens, dev/staging-only magic links via `EmailSender` (log), auth rate limit; profile (13+, built-in avatars), settings (health-data consent), Awakening, status, quests (today + tomorrow, rebuilt when stale), idempotent sync, titles, export, delete + 30-day purge cron. Migrations 0002-0003.
- **Android** (PR #14): Credential Manager sign-in (+ debug test-token sign-in), onboarding, Awakening test + animated result, Today, exercise screen (sets, rest timer, hold timer, ratings, XP), check-in, Status, Titles, Settings (reminder, export, delete, sign out), rank-up sequence + share card, stage-up/title/level dialogs. Offline-first (Room + outbox + WorkManager), local reminders + midnight pre-build. Original avatars and exercise illustrations drawn in code.
- **Verified on staging** (end-to-end script): sign-in → Awakening (partial push-up → wall push-ups 2×5) → today's quest → complete → 120 XP, level 2, streak 1, First Step → idempotent replay → export → no AI route → delete.

**Incidents**
- PR #8 hadn't actually fixed the rate-limit test (scripted edit silently matched nothing); it failed the PR #12 deploy. Fixed for real in #13.
- E2E found tomorrow's pre-cached quest showing "recovery" while today was still in progress. Fixed in #15 (`asOf`, `generated_on`).

**Owner actions**
- Create the **Android OAuth client** in Google Cloud (`app.rankzero.android.debug`, SHA-1 `D6:C5:95:C7:5F:23:4C:8F:C1:BB:3A:D3:62:E7:E8:88:35:5E:9D:88`). Until then Google Sign-In on the phone shows a set-up message.

**Not in Phase 1 (by design):** AI (Phase 1.5), push notifications (Phase 2), avatar uploads (R2, Phase 3).

## Next: Phase 1.5 · AI
NVIDIA model selection, AI Gateway, cron + queue generation, strict validation + rule-engine fallback, check-ins into the prompt, slipping detection. AI stays behind `requireAi`.

## Phase 0 · Foundation ✅ (done 2026-12-08)

**Done**
- Private repo `EvrenPhoenix/rank-zero`, monorepo layout, secret guards (pre-commit hook, custom scanner, gitleaks in CI).
- Backend: Hono Worker with `/health` (DB check + `features.ai`), `/v1/config` (ETag, KV override), `/openapi.json`; D1 migration 0001 (17 Phase 1 tables); per-IP rate limit on all routes (120/min); AI guard (`requireAi`) + AI switched off everywhere; 70 tests in the Workers runtime.
- Shared: single game-strings file (Challenger, Rift), progression config, level-curve golden vectors, banned-terms guard, generated OpenAPI.
- Android: AGP 9.5 multi-module app, original dark design system, animated Awakening intro, Status preview, Room + Retrofit offline-first config, Hilt, R8 release, signing from CI secrets. Kotlin + TS pass the same vectors.
- CI: PR checks (secrets, backend, Android tests + lint + debug APK). Staging deploy + signed AAB on merge. Manual production deploy.
- **Staging live** (free plan, test data only): https://rank-zero-api-staging.assistant-service.workers.dev. Worker `rank-zero-api-staging`, D1 `rank-zero-staging` (17 tables, migrated by CI), KV `rank-zero-config-staging`. Verified: `/health` ok with `features.ai:false`, no Worker secrets (no NVIDIA key), no AI routes, live per-IP 429s.
- CI on merge to `main`: tests → D1 migrations → deploy → smoke test; signed release AAB (upload key) + staging-pointed debug APK.
- Upload signing key generated; backup in owner's private Drive folder "Rank Zero - Signing Key (PRIVATE)".
- Milestones 1–6 + tracking issues #2–#7. PRs #1 (foundation), #8 (rate-limit test fix).

**Incidents**
- First staging deploy stopped at `npm test`: the rate-limit test assumed no 60 s window rollover. Fixed in #8 (assert ≥N pass and one 429 within two windows).

**Open (optional)**
- GitHub Project board (can't be created from a Claude session; milestones + issues cover the roadmap).
- Rotate the NVIDIA test key before going public.

**Deviations from plan**
- Kotlin 2.4.21 instead of 2.5 (Hilt). Robolectric UI tests/lint run in CI only (Maven Central rate-limited the dev container).

## Next: Phase 1 · MVP (solo)
Google Sign-In + tokens, Awakening flow, built-in avatars, ladders, rule-based quests, XP/stats/ranks/titles, offline sync, reminders. Needs: Google Cloud OAuth client (owner, guided).
