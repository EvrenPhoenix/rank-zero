<div align="center">

<img src="docs/brand/app-icon-512.png" alt="Rank Zero app icon — stylised S inside an XP ring" width="96" height="96" />

# Rank Zero

**Everyone starts at zero.**

An offline-first fitness RPG for Android built for people who have quit before.
Real workouts become adaptive daily quests run by an in-game **System** — with XP, stats, **F-to-S ranks**, opt-in AI quest tuning, parties, and weekly **Rifts**.

<br />

<a href="https://github.com/EvrenPhoenix/rank-zero/releases/latest/download/rank-zero.apk">
  <img src="https://img.shields.io/badge/Download_APK-Latest_Stable-5CCDEE?style=for-the-badge&logo=android&logoColor=041019&labelColor=0B0F18" alt="Download latest Rank Zero Android APK" height="44" />
</a>

<sub>
  <a href="https://github.com/EvrenPhoenix/rank-zero/releases/latest">All Releases &amp; SHA-256 Checksums</a> ·
  <a href="#download--installation">Installation Guide</a> ·
  <a href="#ranking-system-f--s">Ranking System (F → S)</a> ·
  <a href="CHANGELOG.md">Changelog</a>
</sub>

<br /><br />

[![Release](https://img.shields.io/github/v/release/EvrenPhoenix/rank-zero?style=flat-square&color=5CCDEE&label=Release)](https://github.com/EvrenPhoenix/rank-zero/releases/latest)
[![CI](https://img.shields.io/github/actions/workflow/status/EvrenPhoenix/rank-zero/ci.yml?branch=main&style=flat-square&label=CI)](https://github.com/EvrenPhoenix/rank-zero/actions/workflows/ci.yml)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B_(API_26)-3FD9A0?style=flat-square&logo=android&logoColor=white)
[![Staging API](https://img.shields.io/badge/Staging_API-Live-3FD9A0?style=flat-square)](https://rank-zero-api-staging.assistant-service.workers.dev/health)
[![Licence: Proprietary](https://img.shields.io/badge/Licence-Proprietary_(All_Rights_Reserved)-8A95A8?style=flat-square)](LICENSE)

</div>

---

## Download & Installation

The **Download APK** button above uses a permanent URL that always serves the latest stable release:

```text
https://github.com/EvrenPhoenix/rank-zero/releases/latest/download/rank-zero.apk
```

- **Requirements:** Android 8.0 or newer (API 26+)
- **Build:** ~2.2 MB R8-optimised APK signed with the official Rank Zero upload key (seamless in-place updates across releases)
- **Previous versions & checksums:** [GitHub Releases](https://github.com/EvrenPhoenix/rank-zero/releases)

### Install in 4 steps

1. **Download** [`rank-zero.apk`](https://github.com/EvrenPhoenix/rank-zero/releases/latest/download/rank-zero.apk) on your Android device.
2. **Allow unknown apps:** when Android prompts, enable **Install unknown apps** for your browser or Files app.
3. **Install & open** Rank Zero.
4. **Create an account** with a unique username and a native Android **passkey** (no email address or password required), save your **32-character recovery key**, and complete your **Awakening** to unlock **F Rank** and your first daily quest.

### Integrity & Early-Access Notes

- **Verify your download:** Every release publishes `SHA256SUMS.txt` alongside `rank-zero.apk` and the versioned `rank-zero-vX.Y.Z.apk`.
  ```bash
  sha256sum -c SHA256SUMS.txt --ignore-missing
  ```
- **Official signing certificate (SHA-1):** `D6:C5:95:C7:5F:23:4C:8F:C1:BB:3A:D3:62:E7:E8:88:35:5E:9D:88`
- **Passwordless public beta:** Rank Zero uses **WebAuthn / FIDO2 passkeys** via Android Credential Manager and a **single-use 32-character recovery key** (`XXXX-XXXX-…`, 160 bits of entropy). There are no Google Sign-In requirements, traditional passwords, email addresses, or phone numbers. See [ADR-0016](docs/decisions/0016-passwordless-passkey-auth.md) for architecture and Cloudflare cost estimates.

---

## Screenshots

<div align="center">
<table>
  <tr>
    <td align="center"><img src="android/app/src/test/screenshots/03-today-in-progress.png" alt="Today screen showing Rank E, level XP bar, System daily quest ring, and Next Up exercise" width="150" /><br /><sub><b>Today</b> — Daily Quest</sub></td>
    <td align="center"><img src="android/app/src/test/screenshots/10-exercise-start.png" alt="Exercise screen with illustration, numbered form cues, safety note, and set list" width="150" /><br /><sub><b>Exercise</b> — Guided Sets</sub></td>
    <td align="center"><img src="android/app/src/test/screenshots/07-status.png" alt="Status screen showing avatar sigil, rank badge, four RPG stats, and next-rank checklist" width="150" /><br /><sub><b>Status</b> — Stats &amp; Rank Goals</sub></td>
    <td align="center"><img src="android/app/src/test/screenshots/08-titles.png" alt="Titles screen showing two-column collection of miniature ornamental title frames across rarities" width="150" /><br /><sub><b>Titles</b> — 68 Frames</sub></td>
    <td align="center"><img src="android/app/src/test/screenshots/27-party.png" alt="Party screen with weekly Rift HP bar, member game cards, party chat, and invite code" width="150" /><br /><sub><b>Party</b> — Weekly Rift</sub></td>
    <td align="center"><img src="android/app/src/test/screenshots/36-celebrate-rank.png" alt="Rank up screen celebrating progression from Rank F to Rank E with stat gains" width="150" /><br /><sub><b>Rank Up</b> — F → E</sub></td>
  </tr>
</table>
</div>

---

## Features

- **Zero-Barrier Awakening** — Short placement check across push-ups, squats, core, and cardio. Answering `0` or *partial* is completely valid and starts you at wall push-ups — no guilt, no gatekeeping.
- **Adaptive Progression Engine with Hard Safety Rules** — Deterministic quests across four tracks (**Push**, **Legs**, **Core**, **Cardio**) plus gentle mobility. Built-in guardrails enforce a ≤ 110% weekly volume cap, single-stage progression after consistent hits, 1–2 streak-safe rest days per week, joint-limitation exclusions, and immediate mobility days when pain is reported. Never uses punishment mechanics or diet/weight targets.
- **Opt-In AI Quest Tuning** — Off by default and available only on staging for Challengers who opt in via Settings. When enabled, the model picks strictly from a closed menu (*keep*, *ease 70–90%*, or *light day*) plus a pre-written reason line — it can never increase volume, alter progression rules, or send raw generated text. Optional *Personalisation* separately controls whether goals, limitations, and notes are shared.
- **Offline-First & Reliable** — Everything is stored locally in Room with an idempotent outbox synced by WorkManager. Workout rest and hold timers track real time accurately, and daily streak-aware reminders only fire while signed in.
- **Parties, Weekly Rifts & Live Chat** — Form invite-code parties (2–5 Challengers) or use opt-in **18+ matchmaking** to take down a shared weekly **Rift** boss with equal per-quest damage and bonus XP + the *Rift Sealer* title. Live chat runs on Cloudflare Durable Objects with WebSocket hibernation, 18+ text-chat gating (preset signals otherwise), block/report moderation, and automatic 30-day message retention.
- **68 Ornamental Titles & On-Device Share Cards** — Collect 68 bespoke, natively drawn serif title frames across 8 categories and 7 rarities (*Common* to *Unique*), complete with a searchable **Title Guide**, preview bottom sheet, and inline frames beneath usernames. Generate sleek share cards directly on your phone — nothing is uploaded.
- **Accessible "Obsidian" Design** — Dark matte panels with a single cyan accent, WCAG AA text contrast, 3:1 input-edge contrast, full TalkBack narration, clean 200% font scaling, and full reduced-motion support.

---

## Ranking System (F → S)

Every Challenger begins at **F Rank** immediately after completing Awakening and climbs permanently through seven ranks (**F, E, D, C, B, A, S**). Ranks require real fitness milestones — not just grinding XP — and **ranks never drop**.

| Rank | Min Level | Exercise Personal-Best Milestones (single set) | Min Best Streak |
| :---: | :---: | :--- | :---: |
| **F** | 1 | *Starting rank after Awakening — everyone starts at zero* | — |
| **E** | 2 | *No exercise milestone — earned from your first rank-up* | — |
| **D** | 3 | Push-up × 1 rep | — |
| **C** | 10 | Push-up × 10 reps · Easy jog 20 min | — |
| **B** | 20 | Push-up × 25 reps · Split squat × 20/side · Easy jog 30 min | 14 days |
| **A** | 35 | Close-hand push-up × 15 · Rear-foot split squat × 10/side · Plank 2 min · Easy jog 45 min | 30 days |
| **S** | 50 | Feet-up push-up × 15 · Assisted single-leg squat × 5/side · Hollow hold 30 s · Easy jog 60 min | 60 days |

- **Level curve:** XP needed for level `L → L + 1` is `round(100 × L^1.5)` (up to Level 100).
- **Streak rule:** Completing ≥ 75% of today's quest keeps your streak; scheduled rest days and gentle-mobility pain days keep it automatically.
- **Always reachable ([ADR-0015](docs/decisions/0015-rank-milestones-reachable.md)):** If you advance past a milestone's ladder stage — or if joint limitations stop a track earlier — the milestone automatically scales to the equivalent share of the target on your current/highest allowed stage so no Challenger is ever locked out of ranking up.

---

## Project Status & Roadmap

| Phase | Scope | Status |
| :--- | :--- | :--- |
| **0 · Foundation** | Monorepo, CI, Worker + D1 schema, Android skeleton, design system, signing | **Done** |
| **1 · Solo MVP** | Passwordless passkey auth & 32-char recovery key, Awakening, daily quests, progression ladders, F–S ranks, titles, offline sync, reminders | **Done** |
| **1.5 · AI Tuning** | Bounded opt-in AI quest tuning via cron + Queue, fallback rules, model eval | **Done** (opt-in live on staging; off in production) |
| **2 · Parties** | Parties (2–5), weekly Rifts, live chat, 18+ matchmaking, share cards, FCM nudges | **Nearly complete** (FCM nudges parked) |
| **3 · Guilds & Dungeons** | Guilds with roles, leaderboards, dungeons, raids, seasons, moderation, R2 uploads | Planned |
| **4 · Growth** | Cosmetic-only premium, AI coach, Health Connect, iOS evaluation | Planned |

See [`docs/roadmap.md`](docs/roadmap.md), [`docs/progress.md`](docs/progress.md), and [`CHANGELOG.md`](CHANGELOG.md) for details.

---

## Architecture & Repository Layout

Server-authoritative progression rules live in both TypeScript (`backend/src/domain`) and Kotlin (`android/core/domain`), pinned to the exact same configuration and golden test vectors in `shared/` so client and server never drift.

| Path | Description |
| :--- | :--- |
| `android/` | Kotlin + Jetpack Compose app (`app`, `core/domain`, `core/data`, `core/designsystem`, `baselineprofile`) |
| `backend/` | Cloudflare Worker (TypeScript, Hono, Zod OpenAPI, D1, KV, Queues, SQLite Durable Objects) |
| `shared/game-config/` | Single source of game wording (`game-strings.en.json`), ladders, ranks, titles, avatars, and banned-term guard |
| `shared/test-vectors/` | Golden test cases shared by TypeScript and Kotlin progression logic |
| `shared/openapi/` | Generated OpenAPI 3.1 contract from the backend's Zod schemas |
| `docs/` | Product spec, architecture, design direction, ADRs, deploy guide, security notes, optimisation plan |
| `scripts/` | Local secret scanning, pre-commit hook installer, APK checks, smoke & emulator E2E scripts |
| `.github/workflows/` | CI (`ci.yml`), manual Worker deploy (`deploy.yml`), manual Android build (`deploy-staging.yml`), tag-driven Releases (`release.yml`), Baseline Profile (`baseline-profile.yml`) |

---

## Developer Setup & Testing

### Prerequisites

- **Node.js 22** + npm (backend)
- **JDK 21** + **Android SDK** (platform `37.1`; Android Studio installs both)
- A Cloudflare account (free plan) only if deploying the Worker

### First-time setup

```bash
git clone https://github.com/EvrenPhoenix/rank-zero.git && cd rank-zero
./scripts/install-hooks.sh                           # secret scan on every commit
cd backend && npm ci && cp .dev.vars.example .dev.vars   # fill local secrets in .dev.vars
npm run db:migrate:local                             # initialise local D1 database
```

`.dev.vars` is git-ignored. Never commit keys, tokens, or keystores (see [`SECURITY.md`](SECURITY.md) and [`docs/security.md`](docs/security.md)).

### Run locally

```bash
# Backend (http://localhost:8787 — try /health, /v1/config, /openapi.json)
cd backend && npm run dev

# Android (connects to http://10.0.2.2:8787/ from an emulator by default)
cd android && ./gradlew :app:installDebug
```

Override the API endpoint with `rankzero.apiBaseUrl=https://…/` in `android/local.properties` or the `RZ_API_BASE_URL` environment variable.

### Run tests & checks

```bash
# Backend (lint, formatting, types, Workers runtime tests, contract & vector checks, bundle)
cd backend && npm run lint && npm run format:check && npm run typecheck && npm test && npm run openapi:check && npm run vectors:check && npm run build

# Android (domain tests, unit + 55 Robolectric screenshot checks, lint, R8 staging APK)
cd android && ./gradlew :core:domain:test testDebugUnitTest :app:lintDebug :app:assembleStaging
```

### Deploy & Release

- **Worker deploys** — **Actions → Deploy → Run workflow** on `main` (`.github/workflows/deploy.yml`). Runs staging first with byte-for-byte build verification; production requires typing `deploy production`.
- **Android CI builds** — **Actions → Android release build → Run workflow** on `main` (`.github/workflows/deploy-staging.yml`) produces `rank-zero-release-aab`, `rank-zero-test-apk`, and `rank-zero-debug-apk` artifacts.
- **Public APK releases** — Push a semver tag (`vX.Y.Z`) or trigger **Actions → Release → Run workflow** (`.github/workflows/release.yml`) to build, sign, verify game strings & signatures, generate `SHA256SUMS.txt`, and publish a GitHub Release updating the permanent `/releases/latest/download/rank-zero.apk` URL.

---

## Documentation

| Category | Links |
| :--- | :--- |
| **Product & Design** | [Product Spec](docs/product-spec.md) · [Roadmap](docs/roadmap.md) · [Progress Log](docs/progress.md) · [Obsidian UI Direction](docs/design/ui-direction.md) · [Glossary & Original-IP Rules](docs/glossary.md) |
| **Engineering** | [Architecture](docs/architecture.md) · [ADRs (0001–0015)](docs/decisions/) · [Android Optimisation Plan](docs/android-optimisation/) · [Deploy Guide](docs/deploy.md) · [Demo Guides](docs/demo/) |
| **Project & Governance** | [Changelog](CHANGELOG.md) · [Contributing](CONTRIBUTING.md) · [Security Policy](SECURITY.md) · [Security Internals](docs/security.md) |
| **Legal & Ownership** | [Licence (Proprietary)](LICENSE) · [Ownership Notice](NOTICE) · [Third-Party Notices](THIRD_PARTY_NOTICES.md) |

---

## Licence, Intellectual Property & Enquiries

**Rank Zero is proprietary software. Copyright © 2026 [Evren Phoenix](https://github.com/EvrenPhoenix). All rights reserved.**

You may view and study this repository on GitHub and install official unmodified binaries distributed directly by Evren Phoenix for personal, non-commercial use. **Copying, modification, reverse engineering, redistribution, hosting, rebranding, commercial exploitation, and automated AI/ML training without prior written permission are prohibited**, except where mandatory applicable law or GitHub's Terms of Service apply.

- Historical commits from `ebbfad5` (17 Dec 2026) up to prior to `ede85a3` (19 Dec 2026) remain subject to the MIT License granted at the time (non-retroactive); all commits from `ede85a3` onward are exclusively proprietary.
- Third-party open-source dependencies remain under their respective upstream licences; see [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
- For full legal terms, warranties, and the fitness/health disclaimer, read [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE).
- For licensing, partnerships, press, test-access, or commercial enquiries, contact **[Evren Phoenix](https://github.com/EvrenPhoenix)**.
