# Security & secrets

## Where secrets live
| Secret | Local | Deployed Worker | CI |
|---|---|---|---|
| `NVIDIA_API_KEY` | `backend/.dev.vars` (git-ignored) | `wrangler secret put` | only if a workflow needs it |
| Cloudflare API token | `wrangler login` | — | `CLOUDFLARE_API_TOKEN` |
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

## Data protection
- Injuries, pain and check-ins are health data: explicit consent (`player_settings.health_consent_at`), minimal retention, never in logs.
- Android backup/device-transfer of app data is disabled (`data_extraction_rules.xml`).
- Account deletion (soft delete + purge) and data export are planned in Phase 1.

## Key rotation
The NVIDIA key used during testing was shared in a chat; rotate it before the app goes public.
