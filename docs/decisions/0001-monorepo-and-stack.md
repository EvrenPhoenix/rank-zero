# 0001 · Monorepo; Kotlin/Compose app + Cloudflare Worker
**Status:** accepted (Phase 0)

**Context.** One developer + Claude, an Android app and an API that share contracts and game rules.

**Decision.** Single repo: `android/`, `backend/`, `shared/`, `docs/`. Android: Kotlin, Compose, Material 3, Hilt, Room, Retrofit + kotlinx.serialization, WorkManager, Coil. Backend: Cloudflare Workers + Hono + Zod/OpenAPI, D1, KV (Queues, Durable Objects, Cron later).

**Consequences.** Contract and rule changes land in one PR with both sides. CI runs both stacks on every PR.
