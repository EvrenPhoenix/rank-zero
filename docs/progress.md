# Progress log

Newest first. One entry per phase (plus notable mid-phase events).

## ⏸ Paused here (2026-12-08): Phase 1 in progress

**Branch:** `phase-1/game-engine` (WIP, not merged; draft PR "WIP: Phase 1 game engine"). `main` is untouched and staging is unchanged.

**Finished on this branch (builds, all tests green):**
- `shared/game-config/ladders.json`: progression ladders. Push starts at **wall push-up** (stage 0) → high incline → low incline → knee → slow-lowering → full → close-hand → feet-up. Legs (sit-to-stand → … → assisted single-leg squat), core (dead bug → … → V-up), cardio (easy walk → … → endurance run), plus mobility. Each stage: start dose, target dose, step, rest, and `avoid` limitations.
- `shared/game-config/rules.json`: schedule (2–6 training days, 1–2 rest days), progression (2 target hits to advance, **≤110% weekly volume**, deload after 2 hard ratings), missed days (recovery at 70% volume, never double; slipping mini-quest after 2 missed days; dose reset after 7), XP and stat mapping.
- `shared/game-config/ranks.json` (milestone-based E→S) and `titles.json` (12 original titles).
- `shared/game-config/game-strings.en.json` v2: names + 3 cues for all 31 exercises, title names/descriptions, new System lines (quest kinds, pain, Awakening, rank-up). Banned terms now also block diet/calorie/weight-loss/penalty wording.

**Half-done / not started:**
- The engine code itself (TypeScript + Kotlin) and its golden vectors are **not written yet**. The Android string generator and the backend `GameStringsSchema` don't read the new `exercises`/`titles` sections yet (harmless: they're ignored).

**Exact next step when we resume:**
1. Write the TS engine in `backend/src/domain/game/` (config loader, schedule/day type, Awakening placement, progression `applySession`, `generateQuest` with weekly cap + recovery/slipping/pain rules, XP, streak, ranks, titles), following the design in this section's config files.
2. Generate golden vectors into `shared/test-vectors/game/` from reviewed scenarios (incl. "0/partial push-ups → wall push-up"), then mirror the quest/progression/XP/streak logic in Kotlin `android/core/domain` and make both pass the same vectors.
3. Extend the Android string generator + backend schema to the `exercises`/`titles` sections and the banned-terms test to cover them. Then open PR A for review (Task list: PR A engine → PR B backend auth + game API → PR C Android app → staging + docs).

**Waiting on the owner:**
- **Google Sign-In Web client ID** (ends with `.apps.googleusercontent.com`; public, OK to paste in chat). Set-up steps were sent in chat: Google Cloud project "Rank Zero", consent screen in **Testing** with your Gmail as test user, a **Web application** client, and an **Android** client for `app.rankzero.android.debug` with SHA-1 `D6:C5:95:C7:5F:23:4C:8F:C1:BB:3A:D3:62:E7:E8:88:35:5E:9D:88`. Don't paste the client secret.
- Design decision taken for that: CI will sign **debug** builds with the upload key too, so the SHA-1 above stays stable.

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
