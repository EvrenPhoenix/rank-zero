# Security & secrets

## Where secrets live
| Secret | Local | Deployed Worker | CI |
|---|---|---|---|
| `NVIDIA_API_KEY` | `backend/.dev.vars` (git-ignored) | `wrangler secret put` | only if a workflow needs it |
| Cloudflare API token | `wrangler login` | — | `CLOUDFLARE_API_TOKEN` |
| `JWT_SECRET` (signs access tokens) | `backend/.dev.vars` | created by CI if missing (never seen by anyone) | — |
| Upload keystore + password | owner's private Drive folder "Rank Zero - Signing Key (PRIVATE)" | — | `RZ_UPLOAD_KEYSTORE_BASE64`, `RZ_UPLOAD_KEYSTORE_PASSWORD` |

The Android app never contains API keys; only the Worker calls the AI provider.

## Guards
- `.gitignore` covers `.dev.vars`, `.env`, keystores, `secrets/`, and any `*prompt*.md`.
- `scripts/check-secrets.sh` runs on every commit (`./scripts/install-hooks.sh`) and in CI, blocking `nvapi-…`, private keys, GitHub/Google tokens and keystore files.
- CI also runs gitleaks with a custom NVIDIA rule (`.gitleaks.toml`).
- Actions from outside GitHub (`gradle/actions/setup-gradle`, `gitleaks/gitleaks-action`) are pinned to a commit, with the version in a comment, because Gradle's runs inside the build that holds the signing key and a tag can be moved. To update one, look up the new tag's commit (`git ls-remote https://github.com/gradle/actions 'refs/tags/v6.6.0^{}'`) and replace both.
- Before each commit we also check `git diff --cached` for `nvapi-`.

## AI cost/abuse protection
- AI is **off** in production (`AI_ENABLED="false"`, no `NVIDIA_API_KEY` secret). On staging, AI is **live** (`AI_ENABLED="true"`, 50/day cap, key set and queue bound) exclusively for opted-in Challengers (`player_settings.ai_tuning_at`, plus optional `ai_personal_at` for Personalisation). `/health` reports `features.ai` (true only when the flag **and** the key are present).
- Any route that can call the AI must sit behind `requireAi` (`backend/src/ai/guard.ts`): AI enabled **and** a signed-in user **and** a per-user limit (`RL_AI`, 10/min). Tests cover all three gates and check the deployed config keeps AI off. Phase 1.5 adds **no** AI route: tuning runs in the background (ADR-0013).
- AI quest tuning (ADR-0013): only via the hourly cron and check-ins, through a queue; nothing is queued or called unless AI is enabled **and** a queue is bound. Caps: 2 attempts per player per day, `AI_DAILY_CAP` per day overall, 20 s timeout, 1 retry. Every attempt is logged in `ai_generations` (status, model, latency, tokens; never the prompt or answer), kept 30 days.
- The model can only pick from a closed menu (keep / ease 70-90% / light day) and a whitelisted reason line; validation rejects anything else and the rule quest stays. It can never add volume or progression, and no model text reaches the player.
- All routes have a per-IP limit (`RL_PUBLIC`, 120/min, returns 429 + `Retry-After`).
- Every text field and list a client can send has a size limit in its schema (`test/request-bounds.test.ts` checks the whole API), so a request can't make the Worker hash, check or store more than it needs.

## Accounts and sessions
- Google ID tokens are verified server-side (signature, issuer, audience = our Web client ID, verified email). Magic links are dev/staging only (disabled in production and pinned by tests), single-use, 15 minutes, 3 per email per 15 minutes, logged via `EmailSender` (not emailed).
- A deleted account can't sign in again until the daily cleanup erases it (30 days on); signing in says within how many days it can start again, and the delete question says so before it happens.
- Access tokens: 15-minute HS256 JWTs. Refresh tokens: random, stored hashed, single-use with family revocation on reuse, 60 days.
- On the phone: refresh token encrypted with an Android Keystore key; access token only in memory; HTTP logs never include headers or bodies.
- Anti-cheat: sets above 3× prescription (or 200 reps / 2 h) are capped and flagged; XP uses the capped values.

## Data protection
- Injuries, pain and check-ins are health data: explicit consent (`player_settings.health_consent_at`), minimal retention, never in logs.
- When AI is switched on, the model provider (NVIDIA, optionally via Cloudflare AI Gateway) receives, per tuning: goals, limitations and the player's short note, training days, today's rule quest, the last 7 days (kind, completion, ratings) and the last 3 check-ins (energy, soreness, sleep, pain area). Never user ID, name, email or birth year. **Only for players who opted in** ("System tuning (AI)" in Settings, off by default; `player_settings.ai_tuning_at`): the cron, the check-in trigger and the tuner all skip everyone else. The switch text and the privacy line in Settings say what is sent and to whom (owner decision 2026-12-11).
- Android backup/device-transfer of app data is disabled (`data_extraction_rules.xml`).
- Age gate 13+. Limitations/pain need explicit consent (`health_consent_at`).
- `GET /v1/me/export` returns everything stored about the player (every table that refers to them, the AI tuning log and party chat messages included; left out, with the reason in `NOT_EXPORTED` and checked by a test: sign-in token hashes, the index of which party chats hold their messages, and who blocked them); `DELETE /v1/me` signs out everywhere at once and a daily cron purges the data after 30 days.

## Key rotation
The NVIDIA key used during testing was shared in a chat; rotate it before the app goes public.
