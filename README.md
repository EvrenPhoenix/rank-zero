# Rank Zero

**Everyone starts at zero.**

Rank Zero is a fitness RPG for Android, built for people who have quit before.
Real workouts are run by an in-game **System**: small daily quests that adapt
every day, XP and stats, ranks from **E** to **S**, and (later) parties, guilds,
Rifts, dungeons and raids with other Challengers.

> **Proprietary software — All rights reserved**  
> You may view and study Rank Zero here. Copying, modifying, redistributing or using the code in another product or for commercial purposes requires prior written permission, except where applicable law, GitHub’s terms or existing licences permit it. See the [full terms](LICENSE).
>
> For licensing, partnerships or commercial enquiries, contact [Evren Phoenix](https://github.com/EvrenPhoenix).

> Status: **Phase 1 (solo MVP) done; Phase 1.5 (AI quests) next.** See [docs/progress.md](docs/progress.md) and [docs/roadmap.md](docs/roadmap.md).
> Staging API: https://rank-zero-api-staging.assistant-service.workers.dev/health

## Repository layout

| Path | What |
|---|---|
| `android/` | Kotlin + Jetpack Compose app (multi-module: `app`, `core/domain`, `core/data`, `core/designsystem`) |
| `backend/` | Cloudflare Worker (TypeScript, Hono, D1, KV) |
| `shared/game-config/` | **Single source** of game wording (`game-strings.en.json`) and tunable progression numbers |
| `shared/test-vectors/` | Golden test cases that both the Kotlin and TypeScript logic must pass |
| `shared/openapi/` | OpenAPI 3.1 contract, generated from the backend's Zod schemas |
| `docs/` | Product spec, architecture, decisions (ADRs), deploy, security, demo notes |
| `.github/workflows/` | CI (every PR), manual Worker deploy (staging then production), manual Android release build |

## Prerequisites

- **Node 22** + npm (backend)
- **JDK 21** and the **Android SDK** (platform 37.1) for the app; Android Studio is the easiest way to get both
- A Cloudflare account (free plan) for deploying; not needed for local dev

## First-time setup

```bash
git clone https://github.com/EvrenPhoenix/rank-zero.git && cd rank-zero
./scripts/install-hooks.sh                     # secret scan on every commit
cd backend && npm ci && cp .dev.vars.example .dev.vars   # then put your real values in .dev.vars
npm run db:migrate:local                       # create local D1 tables
```

`.dev.vars` is git-ignored. **Never** put keys in any tracked file (see [docs/security.md](docs/security.md)).

## Run locally

**Backend** (`backend/`):

```bash
npm run dev            # http://localhost:8787  — try /health, /v1/config, /openapi.json
```

**Android** (`android/`): open the folder in Android Studio and run the `app` configuration, or:

```bash
./gradlew :app:installDebug      # device/emulator connected
```

Debug builds talk to `http://10.0.2.2:8787/` (your computer's `wrangler dev`, seen from the emulator); CI builds point at staging.
Google Sign-In needs an Android OAuth client for the package + signing SHA-1 (see `docs/deploy.md`); debug builds also offer a test sign-in with a magic-link token.
Override with `rankzero.apiBaseUrl=https://…/` in `android/local.properties` or the `RZ_API_BASE_URL` env var.
With no server reachable the app still works (it shows "Offline").

## Test

```bash
cd backend && npm run lint && npm run typecheck && npm test
cd android && ./gradlew :core:domain:test testDebugUnitTest :app:lintDebug
```

## Deploy

- **Staging / Production Worker**: **Actions → Deploy → Run workflow** on `main` (`.github/workflows/deploy.yml`). Choose `staging` (default) or `staging-and-production` (requires typing `deploy production`, runs staging first). Nothing deploys automatically on push. As a fallback, run `cd backend && npm run deploy:staging` (or `deploy:production`) locally.
- **Android**: **Actions → Android release build → Run workflow** on `main` (`.github/workflows/deploy-staging.yml`) produces a signed release **AAB**, optimised test APK, and **debug APK** as workflow artifacts.

## Docs

- [Progress](docs/progress.md) · [Product spec](docs/product-spec.md) · [Architecture](docs/architecture.md) · [Roadmap](docs/roadmap.md)
- [Glossary & original-IP rules](docs/glossary.md) · [Decisions (ADRs)](docs/decisions/)
- [Deploy](docs/deploy.md) · [Security & secrets](docs/security.md) · [Demo notes](docs/demo/)
