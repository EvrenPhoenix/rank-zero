# Changelog

All notable changes to **Rank Zero** are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and releases use [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- Automated GitHub Release workflow (`.github/workflows/release.yml`) for semver tags (`v*`) publishing signed `rank-zero.apk`, versioned APK, and `SHA256SUMS.txt`.
- Strengthened proprietary `LICENSE`, root `NOTICE`, `THIRD_PARTY_NOTICES.md`, `SECURITY.md`, `CONTRIBUTING.md`, issue templates, and pull request template.
- Rewritten `README.md` with permanent **Download APK** link, install instructions, screenshots, and full F-to-S ranking table.
- Monotonic `SystemClock.elapsedRealtime()` rest and hold timers with pause/resume, `keepScreenOn`, reboot-safe re-anchoring, and injectable test clock (`PR #171`).
- Live block/unblock enforcement on open party chat WebSockets and RFC 6455 case-insensitive `Upgrade` handling (`PR #171`).
- Additional D1 round-trip batching (`GET /v1/titles`, `chatPage`, `/v1/party/chat/ws`, AI tuning context) and atomic `DELETE /v1/me` batch (`PR #171`).
- New unit tests for Android auth/error resilience (`ResilienceTest`) and timer math (`ExerciseTimerTest`).

### Changed
- Re-recorded `37-exercise-rest.png` to drift-free `35s` (exact 10 s elapsed from 45 s) (`PR #171`).
- Refreshed `docs/product-spec.md`, `docs/roadmap.md`, `docs/architecture.md`, `docs/glossary.md`, `docs/security.md`, `docs/deploy.md`, `docs/demo/phase-1.md`, and `docs/progress.md`.

### Fixed
- `TokenStore` keystore synchronization, short-payload guard, and key-reset recovery; `AuthInterceptors` redirect-safe `401` retry; `ChatRepository` WebSocket lifecycle stopping retries on `401`/`403`; `QuestRepository` corrupt-op cleanup and safe enum lookup (`PR #171`).
- `PartyRoom.deleteUser` now refreshes the 30-day expiry alarm after deleting a departed Challenger's messages (`PR #171`).
- Double-tap guards, bounds checks, off-main hardware bitmap sharing, resource-ID caching in `GameText`, `reducedMotion()` compliance, and `drawWithCache` optimizations across Compose components (`PR #171`).

---

## [0.1.0] — 2026-12-20

First public early-access Android release (built from commit `b4c8790`, signed with the official upload key, connected to the live staging Worker).

### Added
- **Phase 0 · Foundation:** Monorepo (`android/`, `backend/`, `shared/`, `docs/`), Cloudflare Worker with Hono/D1/KV, shared game config and golden test vectors, OpenAPI 3.1 contract, secret scanning, CI/CD, and upload-key signing.
- **Phase 1 · Solo MVP:** Google Sign-In (Credential Manager + server-side ID-token verification, rotating refresh tokens), Awakening placement test (`0`/partial reps start at wall push-ups), four adaptive tracks (Push, Legs, Core, Cardio) + mobility, hard-coded safety guardrails (≤ 110% weekly volume cap, joint-limitation exclusions, pain → gentle mobility), XP/level curve `round(100 × L^1.5)`, **F-to-S ranking system** (ranks never drop; ADR-0015 reachable milestones), 13 unlockable titles, offline-first Room cache + idempotent WorkManager sync, streak-aware local reminders, data export, and account deletion with 30-day purge.
- **Phase 1.5 · AI Quest Tuning:** Opt-in, bounded AI tuning via hourly cron and Cloudflare Queue (`keep` / `ease 70–90%` / `light day` + whitelisted reasons), optional Personalisation opt-in, deterministic fallback, daily caps, and model eval suite. Live on staging for opted-in Challengers; disabled in production.
- **Phase 2 · Parties & Social:** Parties of 2–5 with 8-character invite codes, shared weekly **Rift** boss (equal per-quest damage, +150 XP & *Rift Sealer* title), live party chat on SQLite Durable Objects with WebSocket hibernation (18+ text-chat gate / preset signals, block/report moderation, 30-day retention), opt-in 18+ matchmaking, and on-device share cards.
- **Obsidian Design, Accessibility & Performance:** Dark matte "Obsidian" UI with XP Ring launcher icon, floating spring-animated tab dock, 55 golden Robolectric screenshots with TalkBack transcripts, WCAG AA contrast, 200% font scaling, recorded Baseline Profile, English-only resource packaging (~2.2 MB R8-optimised APK), and automated emulator smoke/E2E CI verification.
- **Proprietary Licence:** Transitioned from MIT to proprietary all-rights-reserved terms starting at commit `ede85a3` (preserving non-retroactive rights for earlier MIT commits).
