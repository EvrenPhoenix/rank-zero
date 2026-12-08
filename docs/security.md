# Security & secrets

## Where secrets live
| Secret | Local | Deployed Worker | CI |
|---|---|---|---|
| `NVIDIA_API_KEY` | `backend/.dev.vars` (git-ignored) | `wrangler secret put` | only if a workflow needs it |
| Cloudflare API token | `wrangler login` | — | `CLOUDFLARE_API_TOKEN` |
| Upload keystore + passwords | owner's password manager | — | `RZ_UPLOAD_*` |

The Android app never contains API keys; only the Worker calls the AI provider.

## Guards
- `.gitignore` covers `.dev.vars`, `.env`, keystores, `secrets/`, and any `*prompt*.md`.
- `scripts/check-secrets.sh` runs on every commit (`./scripts/install-hooks.sh`) and in CI, blocking `nvapi-…`, private keys, GitHub/Google tokens and keystore files.
- CI also runs gitleaks with a custom NVIDIA rule (`.gitleaks.toml`).
- Before each commit we also check `git diff --cached` for `nvapi-`.

## Data protection
- Injuries, pain and check-ins are health data: explicit consent (`player_settings.health_consent_at`), minimal retention, never in logs.
- Android backup/device-transfer of app data is disabled (`data_extraction_rules.xml`).
- Account deletion (soft delete + purge) and data export are planned in Phase 1.

## Key rotation
The NVIDIA key used during testing was shared in a chat; rotate it before the app goes public.
