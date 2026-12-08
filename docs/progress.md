# Progress log

Newest first. One entry per phase (plus notable mid-phase events).

## Phase 0 · Foundation (finishing 2026-12-08)

**Done**
- Private repo `EvrenPhoenix/rank-zero`, monorepo layout, secret guards (pre-commit hook, custom scanner, gitleaks in CI).
- Backend: Hono Worker with `/health` (DB check + `features.ai`), `/v1/config` (ETag, KV override), `/openapi.json`; D1 migration 0001 (17 Phase 1 tables); per-IP rate limit on all routes (120/min); AI guard (`requireAi`) + AI switched off everywhere; 70 tests in the Workers runtime.
- Shared: single game-strings file (Challenger, Rift), progression config, level-curve golden vectors, banned-terms guard, generated OpenAPI.
- Android: AGP 9.5 multi-module app, original dark design system, animated Awakening intro, Status preview, Room + Retrofit offline-first config, Hilt, R8 release, signing from CI secrets. Kotlin + TS pass the same vectors.
- CI: PR checks (secrets, backend, Android tests + lint + debug APK). Staging deploy + signed AAB on merge. Manual production deploy.
- Cloudflare staging (free plan): D1 `rank-zero-staging`, KV `rank-zero-config-staging`. Worker `rank-zero-api-staging` at https://rank-zero-api-staging.assistant-service.workers.dev (deploys once the `CLOUDFLARE_API_TOKEN` secret exists).
- Upload signing key generated; backup in owner's private Drive folder "Rank Zero - Signing Key (PRIVATE)".
- Milestones 1–6 + tracking issues #2–#7. PR #1.

**Open / owner actions**
- Add GitHub secrets `CLOUDFLARE_API_TOKEN`, `RZ_UPLOAD_KEYSTORE_BASE64`, `RZ_UPLOAD_KEYSTORE_PASSWORD` (this session can't write Actions secrets).
- Optional: GitHub Project board (can't be created from the session; milestones cover the roadmap).

**Deviations from plan**
- Kotlin 2.4.21 instead of 2.5 (Hilt). Robolectric UI tests/lint run in CI only (Maven Central rate-limited the dev container).

## Next: Phase 1 · MVP (solo)
Google Sign-In + tokens, Awakening flow, built-in avatars, ladders, rule-based quests, XP/stats/ranks/titles, offline sync, reminders. Needs: Google Cloud OAuth client (owner, guided).
