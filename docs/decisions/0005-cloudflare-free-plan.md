# 0005 · Stay on the Cloudflare free plan; no R2 yet
**Status:** accepted (Phase 0)

**Decision.** Use only free-plan products (Workers, D1, KV; Queues, Durable Objects (SQLite), Cron and AI Gateway when needed, after checking they're free). R2 is **not** enabled (it may require a payment method). Phase 1 uses a set of original built-in avatars (`profiles.avatar_id`); uploads arrive when R2 is turned on (`profiles.avatar_key` already reserved).

**Consequences.** Anything that might need a payment method is asked for first.
