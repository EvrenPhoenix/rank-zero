# Changelog

All notable changes to **Rank Zero** are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and releases use [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

---

## [0.3.0] — 2026-12-21

Major visual and reliability update introducing the redesigned ornamental **Titles** collection (68 bespoke frames) and fixing false "username unavailable" results and rate-limit error handling during registration.

### Added
- **Ornamental Titles Redesign (`PR #178`):**
  - Expanded the title collection from 13 to **68 unique, data-driven titles** across 8 categories (*Beginner*, *Consistency*, *Physical Progression*, *Quests*, *Recovery*, *Ranks*, *Long-Term Dedication*, and *Exceptional*) and 7 rarities (*Common* silver through *Unique*).
  - Built 68 individual native Jetpack Compose `Canvas` ornamental frames (`TitleFrame.kt`) with serif typography, muted graphite locked states, full-colour unlocked states, a cyan-underlined equipped title at the top of the collection, and a one-shot metallic shimmer on newly unlocked titles.
  - Added a minimalist 2-column Titles collection screen with unlocked/total counter and a circular **ⓘ Title Guide** button opening a searchable, filterable guide covering every title's rarity, requirement, progress, and unlock date.
  - Added an interactive **Title Detail bottom sheet** with enlarged preview, in-place preview beneath your username, and Equip / Unequip controls, plus miniature inline title frames beneath usernames on Status, Party, Share Card, and Celebration screens.
  - Upgraded `GET /v1/titles` to award eligible historical titles retrospectively server-side and return frame metadata, unlock timestamps, progress, and requirement guidance.

### Fixed
- **Username Availability & Auth Error Handling (`PR #179`):**
  - Removed `"evren"` from the backend reserved list and replaced broad substring matching against `RESERVED` and `banned-terms.json` with exact matches (`RESERVED_EXACT`) and clear impersonation prefixes (`RESERVED_PREFIXES`), aligned identically between backend and Android. Ordinary names such as `Evren`, `Evren99`, `Player1`, `Hunter99`, `Groot`, `Navigate`, and `Submit` now report **Username available**.
  - Added `UsernameStatus.RateLimited` (`"Too many requests. Please try again shortly."`) with a Retry action, decoupled HTTP `409`/`429` helpers (`isConflict()` / `isTooFast()`) in `:core:data`, added a 30-second availability cache TTL, cleared cached entries on cancelled/failed passkey creation, and tightened response parsing so API errors or malformed payloads never display as **Username already taken**.
  - Confirmed abandoned `register/start` challenges never lock usernames (ephemeral 5-minute `auth_challenges` row only; account creation happens atomically in `finishRegistration`).

---

## [0.2.0] — 2026-12-21

Public beta release introducing passwordless WebAuthn/FIDO2 passkey authentication, 32-character recovery keys, Account & Security settings, biometric app lock, and live Digital Asset Links on staging.

### Changed
- **Passwordless Passkey Authentication & 32-Character Recovery Keys ([ADR-0016](docs/decisions/0016-passwordless-passkey-auth.md)):**
  - Permanently removed Google Sign-In, Google OAuth (`googleid`), email magic links, password-based auth, dual-password auth, ownership passwords, and legacy tables (`auth_identities`, `magic_links`, `password_credentials`).
  - Implemented WebAuthn / FIDO2 passkey authentication via Android Credential Manager and `@simplewebauthn/server` on Cloudflare Workers, with discoverable sign-in, Digital Asset Links (`GET /.well-known/assetlinks.json`), fresh passkey re-authentication grants, and instant server-side session revocation (`sid` claim).
  - Added single-use **32-character unambiguous recovery keys** (`ABCDEFGHJKLMNPQRSTUVWXYZ23456789`, 160-bit uniform entropy, `8×4` hyphenated) stored only as peppered PBKDF2-HMAC-SHA256 verifiers, with `FLAG_SECURE`, sensitive clipboard auto-clear, SAF file export/import, offline ZXing QR code generation/decoding, 2-group verification challenge, and atomic recovery rotation.
  - Added flagship Obsidian **Welcome**, **Create account**, **Sign in with passkey**, **Protect your account (Recovery key)**, and **Recover account** screens in British English.
  - Upgraded Settings with a dedicated **Account & Security** section (change username, list/add/remove passkeys with last-passkey guard, view/revoke active sessions, regenerate recovery key, optional biometric app lock with auto-lock delay, and reauth-protected account deletion).
  - Added Cloudflare Workers cost estimates for 1,000 / 5,000 / 10,000 / 50,000 MAU in ADR-0016.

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
