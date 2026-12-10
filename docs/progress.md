# Progress log

Newest first. One entry per phase (plus notable mid-phase events).

## Phase 1 · MVP (solo): in progress

- [x] Game config: ladders (push starts at wall push-ups), rules, ranks, titles, exercise/title wording
- [x] Engine (TS + Kotlin) + golden vectors, ADR-0011 (PR #10)
- [ ] Backend: Google Sign-In + tokens, dev/staging magic links, game API, migration 0002
- [ ] Android: sign-in, Awakening, daily quests, status, titles, rank-up, offline sync, reminders
- [ ] Staging deploy + end-to-end check, docs, APK link

Google Sign-In: Web client ID received (`580909247682-…apps.googleusercontent.com`, project `rank-zero-517304`, Testing mode). **Waiting on owner:** an Android OAuth client for `app.rankzero.android.debug` with SHA-1 `D6:C5:95:C7:5F:23:4C:8F:C1:BB:3A:D3:62:E7:E8:88:35:5E:9D:88` (CI signs debug builds with the upload key so the SHA-1 is stable).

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
