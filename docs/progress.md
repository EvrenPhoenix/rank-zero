# Progress log

Newest first. One entry per phase (plus notable mid-phase events).

## Phase 1 · MVP (solo): built, waiting for the owner's phone test (2026-12-10)

All Phase 1 PRs (#11-#16) are merged and deployed to staging. Live state: [`docs/HANDOFF.md`](HANDOFF.md).

**Done**
- **Engine** (PR #11, #15): rule-based quests in TS (authoritative) + Kotlin (offline), golden vectors (190 quest cases). Push starts at **wall push-ups** (0 or partial push-ups). Safety in code: weekly volume ≤110%, one stage at a time after 2 target hits, 1-2 rest days + light days, recovery (70%) and slipping (one small set) after missed training days, pain → gentle mobility, limitations respected, no diet/weight wording.
- **Backend** (PR #12, #13, #15): Google Sign-In (ID-token verification), rotating refresh tokens + JWT access tokens, dev/staging-only magic links via `EmailSender` (log), auth rate limit; profile (13+, built-in avatars), settings (health-data consent), Awakening, status, quests (today + tomorrow, rebuilt when stale), idempotent sync, titles, export, delete + 30-day purge cron. Migrations 0002-0003.
- **Android** (PR #14): Credential Manager sign-in (+ debug test-token sign-in), onboarding, Awakening test + animated result, Today, exercise screen (sets, rest timer, hold timer, ratings, XP), check-in, Status, Titles, Settings (reminder, export, delete, sign out), rank-up sequence + share card, stage-up/title/level dialogs. Offline-first (Room + outbox + WorkManager), local reminders + midnight pre-build. Original avatars and exercise illustrations drawn in code.
- **Verified on staging** (end-to-end script): sign-in → Awakening (partial push-up → wall push-ups 2×5) → today's quest → complete → 120 XP, level 2, streak 1, First Step → idempotent replay → export → no AI route → delete.
- **Re-verified after #15** (2026-12-10, main `f7e9a2a`): same flow, 16/16 checks; tomorrow's pre-cached quest is `normal`, not `recovery`, both right after the Awakening and after completing today.

**Incidents**
- PR #8 hadn't actually fixed the rate-limit test (scripted edit silently matched nothing); it failed the PR #12 deploy. Fixed for real in #13.
- E2E found tomorrow's pre-cached quest showing "recovery" while today was still in progress. Fixed in #15 (`asOf`, `generated_on`).

**Owner actions**
- ✅ Android OAuth client created in Google Cloud (`app.rankzero.android.debug`, upload-key SHA-1) on 2026-12-10, so Google Sign-In works with the Deploy staging APK.
- Test the APK on the phone (`docs/demo/phase-1.md`) and give the OK for Phase 1.5.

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
