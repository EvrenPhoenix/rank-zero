# Architecture

```
Android app (Compose, offline-first)          Cloudflare
┌───────────────────────────────┐   HTTPS   ┌──────────────────────────────────┐
│ app ── feature screens        │ ────────▶ │ Worker (Hono, Zod, OpenAPI)      │
│ core:designsystem (theme, UI) │           │  ├─ D1 (SQLite): players, quests │
│ core:data (Room, Retrofit)    │           │  ├─ KV: config overrides, caches │
│ core:domain (pure Kotlin)     │           │  ├─ Cron + Queues (Phase 1.5)    │
└───────────────────────────────┘           │  ├─ Durable Objects (Phase 2/3)  │
            ▲                               │  └─ AI via NVIDIA (Phase 1.5)    │
            │ shared/ (contracts)           └──────────────────────────────────┘
            └── game-config · test-vectors · openapi
```

## Principles
- **Server is the source of truth** for XP, stats, ranks (anti-cheat). The app computes the same values locally for instant feedback and offline play.
- **Same logic, two languages, one set of tests**: progression rules exist in TypeScript (`backend/src/domain`) and Kotlin (`android/core/domain`). Both run the golden vectors in `shared/test-vectors/`, so any drift fails CI. ([ADR-0002](decisions/0002-shared-golden-vectors.md))
- **Config over code**: numbers live in `shared/game-config/progression.json`, served by `GET /v1/config`, overridable in KV without a release.
- **Offline-first**: the app reads from Room; network refreshes write through. A failed refresh never clears the cache. Client writes (Phase 1) carry client-generated op ids so replays are idempotent (`sync_ops` table).
- **Secrets never reach the app**: only the Worker talks to the AI provider.
- **Protected by default**: per-IP rate limit on every route; AI routes need AI enabled + auth + per-user limit (`requireAi`).

## Backend (`backend/`)
- `src/app.ts`: Hono app (request id, security headers, ETag on config, standard error shape `{ error: { code, message, requestId } }`).
- `src/routes/*`: one file per area, each route defined with `@hono/zod-openapi` so validation and the OpenAPI contract come from one schema.
- `src/domain/*`: pure functions (no I/O), unit-tested.
- `migrations/`: D1 SQL migrations (STRICT tables, epoch-ms timestamps, local dates as `YYYY-MM-DD`). Never edit a shipped migration.
- Tests run inside the real Workers runtime (`@cloudflare/vitest-plugin`) against migrated D1/KV.

### Endpoints (Phase 0)
| Method | Path | Purpose |
|---|---|---|
| GET | `/health` | liveness + D1 check + feature flags (`features.ai`) |
| GET | `/v1/config` | progression numbers + game wording (ETag) |
| GET | `/openapi.json` | live contract |

## Android (`android/`)
- `build-logic/`: convention plugins (`rankzero.android.application/library/compose`, `rankzero.hilt`, `rankzero.jvm.library`) and the game-strings generator.
- `core:domain`: pure Kotlin/JVM, fastest tests.
- `core:data`: Retrofit + kotlinx.serialization, Room (schemas exported to `core/data/schemas`), repositories, Hilt module.
- `core:designsystem`: dark-only theme, `SystemWindow`, `GlowButton`, `EnergyBar`, `StatRow`, `RankBadge`, generated game strings.
- `app`: activity, navigation (type-safe routes), feature screens. Feature modules split out as they grow (Phase 1+).
- Min SDK 26, target/compile SDK 37 (compile 37.1).

## Data model
See `backend/migrations/0001_init.sql` (Phase 0/1 tables): users, auth identities, magic links (dev/staging only), rotating refresh tokens, profiles, player settings, Awakening results, track progress, daily quests + exercises, check-ins, XP ledger, player stats, rank history, titles, sync ops.
