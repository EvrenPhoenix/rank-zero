# Architecture

```
Android app (Compose, offline-first)          Cloudflare
┌───────────────────────────────┐   HTTPS   ┌──────────────────────────────────┐
│ app ── feature screens        │ ────────▶ │ Worker (Hono, Zod, OpenAPI)      │
│ core:designsystem (theme, UI) │           │  ├─ D1 (SQLite): players, quests │
│ core:data (Room, Retrofit)    │           │  ├─ KV: config overrides, caches │
│ core:domain (pure Kotlin)     │           │  ├─ Cron + Queue (AI tuning)     │
└───────────────────────────────┘           │  ├─ Durable Objects (PartyRoom)    │
            ▲                               │  └─ AI via NVIDIA (opt-in/stg)   │
            │ shared/ (contracts)           └──────────────────────────────────┘
            └── game-config · test-vectors · openapi
```

## Principles
- **Server is the source of truth** for XP, stats, ranks (anti-cheat). The app computes the same values locally for instant feedback and offline play.
- **Same logic, two languages, one set of tests**: progression rules exist in TypeScript (`backend/src/domain`) and Kotlin (`android/core/domain`). Both run the golden vectors in `shared/test-vectors/`, so any drift fails CI. ([ADR-0002](decisions/0002-shared-golden-vectors.md))
- **Config over code**: numbers live in `shared/game-config/progression.json`, served by `GET /v1/config`, overridable in KV without a release.
- **Offline-first**: the app reads from Room; network refreshes write through. A failed refresh never clears the cache. Client writes (Phase 1) carry client-generated op ids so replays are idempotent (`sync_ops` table, which keeps each op's game events for 30 days so a replay after a lost reply brings back the same celebrations).
- **Secrets never reach the app**: only the Worker talks to the AI provider.
- **Protected by default**: per-IP rate limit on every route; AI routes need AI enabled + auth + per-user limit (`requireAi`).

## Backend (`backend/`)
- `src/app.ts`: Hono app (request id, security headers, ETag on config, standard error shape `{ error: { code, message, requestId } }`).
- `src/routes/*`: one file per area, each route defined with `@hono/zod-openapi` so validation and the OpenAPI contract come from one schema.
- `src/domain/*`: pure functions (no I/O), unit-tested.
- `migrations/`: D1 SQL migrations (STRICT tables, epoch-ms timestamps, local dates as `YYYY-MM-DD`). Never edit a shipped migration.
- Tests run inside the real Workers runtime (`@cloudflare/vitest-plugin`) against migrated D1/KV.

### Endpoints
Full contract: `shared/openapi/openapi.json` (also served at `/openapi.json`).

| Area | Routes |
|---|---|
| System | `GET /health`, `GET /v1/config`, `GET /openapi.json` |
| Auth & Security (rate-limited) | `GET /.well-known/assetlinks.json`, `GET /v1/auth/username-available`, `POST /v1/auth/register/{start,finish}`, `/v1/auth/login/{start,finish}`, `/v1/auth/recover/{start,finish}`, `/v1/auth/refresh`, `/v1/auth/logout`; signed-in: `/v1/me/reauth/{start,finish}`, `PUT /v1/me/username`, `/v1/me/passkeys`, `/v1/me/sessions`, `/v1/me/recovery-key/{status,confirm,regenerate}` |
| Me | `GET /v1/me`, `PUT /v1/me/profile`, `PUT /v1/me/settings`, `PUT /v1/me/timezone`, `PUT /v1/me/title`, `GET /v1/me/export`, `DELETE /v1/me` |
| Game | `POST /v1/awakening`, `GET /v1/status`, `GET /v1/quests`, `POST /v1/sync`, `GET /v1/titles` |
| Party & Social | `POST/GET /v1/party`, `/v1/party/join`, `/v1/party/leave`, `/v1/party/invite/renew`, `DELETE /v1/party/members/{userId}`, `POST/DELETE /v1/party/match`, `GET/POST /v1/party/chat`, `GET /v1/party/chat/ws`, `POST /v1/party/chat/{id}/report`, `GET/PUT/DELETE /v1/blocks` |

### AI-tuned quests (Phase 1.5, [ADR-0013](decisions/0013-ai-quests.md))
The rule engine always writes the quest first. When AI is on, it tunes the quest in the background:
1. An hourly cron (`7 * * * *`) queues players at their local midnight, and a no-pain check-in also queues them.
2. The queue consumer (`src/jobs/ai.ts`) calls `tuneQuest` (`src/ai/tune.ts`). It skips when caps are hit or the quest is not a normal one, or the player has already started it.
3. Otherwise it sends a minimal context (`src/ai/prompt.ts`: no identity) to an OpenAI-compatible provider (`src/ai/client.ts`). The model picks from a closed menu (`src/ai/decision.ts`). The answer is parsed strictly, applied, and checked so volume never goes up.
4. The quest is swapped with a guarded write, then the result is logged in `ai_generations`.

Every failure keeps the rule quest. Off unless `AI_ENABLED="true"`, the `NVIDIA_API_KEY` secret is set and `AI_QUEUE` is bound. Model choice: `docs/ai-eval.md`.

Game state lives in D1 (`track_progress`, `daily_quests` + `quest_exercises`, `xp_events` ledger, `player_stats`, `personal_bests`, `player_titles`). `src/services/game.ts` runs the quest life cycle: ensure (generate/rebuild) → idempotent ops → finalize (progression, XP, stats, bests, streak, titles, rank).

## Android (`android/`)
- `build-logic/`: convention plugins (`rankzero.android.application/library/compose`, `rankzero.hilt`, `rankzero.jvm.library`) and the game-strings generator.
- `core:domain`: pure Kotlin/JVM, fastest tests.
- `core:data`: Retrofit + kotlinx.serialization, Room (schemas exported to `core/data/schemas`), repositories, Hilt module.
- `core:designsystem`: dark-only Obsidian theme, `SystemWindow`, `GlowButton`, `EnergyBar`, `StatRow`, `RankBadge`, generated game strings.
- `core:data` also holds sessions (Keystore-encrypted refresh token, refresh on 401), the offline outbox + `SyncWorker`, and the bundled game config (ADR-0012).
- `baselineprofile`: Macrobenchmark module used on demand by CI to record the app's baseline profile into `app/src/main/generated/baselineProfiles/`.
- `app`: root navigation (intro → sign-in → onboarding → Awakening → tabs), feature screens (`feature/*`), reminders (`notifications/`). Feature modules can be split out when they grow.
- Min SDK 26, target/compile SDK 37 (compile 37.1).

## Data model
See `backend/migrations/0001_init.sql` (base tables) and `0014_passkey_auth.sql` (definitive passwordless auth: drops `password_credentials`, `magic_links`, `auth_identities`; adds `accounts`, `passkeys`, `recovery_keys`, `auth_challenges`, `reauth_grants`; extends `refresh_tokens` with non-PII session metadata). Later game/social migrations: `0002`–`0003` (Phase 1 game state), `0004` (`ai_generations` log, `quest_exercises.adapted`), `0005` (`player_settings.ai_tuning_at`: AI opt-in), `0006` (parties and invites), `0007` (weekly Rifts), `0008` (party chat, blocks, reports), `0009` (18+ matchmaking), `0010` (`ai_personal_at`: AI Personalisation opt-in), `0011` (Rank F starting rank), `0012` (`sync_ops.events_json` replay receipts), `0013` (`rifts.cleared_by` atomic clear claim), `0014` (passwordless passkey auth & 32-char recovery keys).
