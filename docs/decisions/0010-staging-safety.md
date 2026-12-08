# 0010 · Staging: test data only, AI off, rate limits everywhere
**Status:** accepted (Phase 0)

**Context.** Staging is public on workers.dev. The NVIDIA key is a free test key that must not be burned by strangers.

**Decision.**
- Staging has its own D1 + KV with test data only; production resources are separate and not created yet.
- AI is off on every deployed env: `AI_ENABLED="false"` and no `NVIDIA_API_KEY` Worker secret. AI routes (Phase 1.5) must use `requireAi`: AI on + signed-in user + per-user `RL_AI` limit (10/min).
- Every route has a per-IP `RL_PUBLIC` limit (120/min) via the Workers Rate Limiting binding (free plan). Limits are per Cloudflare location and approximate, good enough for abuse/cost protection.
- `account_id` is committed in `wrangler.jsonc` (not secret) so CI needs only `CLOUDFLARE_API_TOKEN`.

**Consequences.** Turning AI on is a deliberate, reviewed change (config + secret), with tests guarding the default.
