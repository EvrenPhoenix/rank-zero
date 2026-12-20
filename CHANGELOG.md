# Changelog

All notable changes to **Rank Zero** are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and releases use [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

_Nothing unreleased yet._

---

## [0.1.0] — 2026-12-20

First public early-access Android release, built from `main` via `.github/workflows/release.yml`, signed with the official upload key, and connected to the live staging Worker.

### Added
- **Phase 0 · Foundation:** Monorepo (`android/`, `backend/`, `shared/`, `docs/`), Cloudflare Worker with Hono/D1/KV, shared game config and golden test vectors, OpenAPI 3.1 contract, secret scanning, CI/CD, and upload-key signing.
- **Phase 1 · Solo MVP:** Google Sign-In (Credential Manager + server-side ID-token verification, rotating refresh tokens), Awakening placement test (`0`/partial reps start at wall push-ups), four adaptive tracks (Push, Legs, Core, Cardio) + mobility, hard-coded safety guardrails (≤ 110% weekly volume cap, joint-limitation exclusions, pain → gentle mobility), XP/level curve `round(100 × L^1.5)`, **F-to-S ranking system** (ranks never drop; ADR-0015 reachable milestones), 13 unlockable titles, offline-first Room cache + idempotent WorkManager sync, streak-aware local reminders, data export, and account deletion with 30-day purge.
- **Phase 1.5 · AI Quest Tuning:** Opt-in, bounded AI tuning via hourly cron and Cloudflare Queue (`keep` / `ease 70–90%` / `light day` + whitelisted reasons), optional Personalisation opt-in, deterministic fallback, daily caps, and model eval suite. Live on staging for opted-in Challengers; disabled in production.
- **Phase 2 · Parties & Social:** Parties of 2–5 with 8-character invite codes, shared weekly **Rift** boss (equal per-quest damage, +150 XP & *Rift Sealer* title), live party chat on SQLite Durable Objects with WebSocket hibernation (18+ text-chat gate / preset signals, block/report moderation, 30-day retention), opt-in 18+ matchmaking, and on-device share cards.
- **Obsidian Design, Accessibility & Performance:** Dark matte "Obsidian" UI with XP Ring launcher icon, floating spring-animated tab dock, 55 golden Robolectric screenshots with TalkBack transcripts, WCAG AA contrast, 200% font scaling, recorded Baseline Profile, English-only resource packaging (~2.3 MB R8-optimised APK), and automated emulator smoke/E2E CI verification.
- **Hardening & Timer Accuracy (`PR #171`):** Monotonic `SystemClock.elapsedRealtime()` rest and hold timers with pause/resume, `keepScreenOn`, reboot-safe re-anchoring, and injectable test clock (`37-exercise-rest.png` updated to drift-free `35s`); live block/unblock enforcement on open party chat WebSockets with RFC 6455 case-insensitive `Upgrade`; D1 round-trip batching (`GET /v1/titles`, `chatPage`, `/v1/party/chat/ws`, AI tuning context) and atomic `DELETE /v1/me` batch; `TokenStore` synchronization/recovery, redirect-safe `401` retry, `ChatRepository` `401`/`403` stop, `QuestRepository` corrupt-op cleanup, `PartyRoom.deleteUser` expiry alarm refresh, `GameText` resource-ID caching, off-main hardware bitmap sharing, `reducedMotion()` compliance, `drawWithCache` Compose caching, and new unit tests (`ResilienceTest`, `ExerciseTimerTest`).
- **Repository Polish, Licensing & Releases (`PR #172`):** Strengthened proprietary `LICENSE` (preserving non-retroactive rights for historical MIT commits prior to `ede85a3`), root `NOTICE`, `THIRD_PARTY_NOTICES.md`, rewritten `README.md` with permanent **Download APK** button and full F-to-S ranking table, `SECURITY.md`, `CONTRIBUTING.md`, issue/PR templates, automated tag-driven `.github/workflows/release.yml`, and updated `docs/`.
