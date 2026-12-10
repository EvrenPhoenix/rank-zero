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
- Before each commit we also check `git diff --cached` for `nvapi-`.

## AI cost/abuse protection
- AI is **off** on every deployed environment: `AI_ENABLED="false"` and no `NVIDIA_API_KEY` Worker secret. `/health` reports `features.ai`.
- When AI ships (Phase 1.5), every AI route must sit behind `requireAi` (`backend/src/ai/guard.ts`): AI enabled **and** a signed-in user **and** a per-user limit (`RL_AI`, 10/min). Tests cover all three gates and check the deployed config keeps AI off.
- All routes have a per-IP limit (`RL_PUBLIC`, 120/min, returns 429 + `Retry-After`).

## Accounts and sessions
- Google ID tokens are verified server-side (signature, issuer, audience = our Web client ID, verified email). Magic links are dev/staging only, single-use, 15 minutes, 3 per email per 15 minutes; never emailed in Phase 1 (logged).
- Access tokens: 15-minute HS256 JWTs. Refresh tokens: random, stored hashed, single-use with family revocation on reuse, 60 days.
- On the phone: refresh token encrypted with an Android Keystore key; access token only in memory; HTTP logs never include headers or bodies.
- Anti-cheat: sets above 3× prescription (or 200 reps / 2 h) are capped and flagged; XP uses the capped values.

## Data protection
- Injuries, pain and check-ins are health data: explicit consent (`player_settings.health_consent_at`), minimal retention, never in logs.
- Android backup/device-transfer of app data is disabled (`data_extraction_rules.xml`).
- Age gate 13+. Limitations/pain need explicit consent (`health_consent_at`).
- `GET /v1/me/export` returns everything stored about the player; `DELETE /v1/me` signs out everywhere at once and a daily cron purges the data after 30 days.

## Key rotation
The NVIDIA key used during testing was shared in a chat; rotate it before the app goes public.
