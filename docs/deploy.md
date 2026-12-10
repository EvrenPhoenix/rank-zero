# Deploy

## Environments
| Env | Worker name | Trigger |
|---|---|---|
| dev | local `wrangler dev` | you |
| staging | `rank-zero-api-staging` | every merge to `main` (needs `CLOUDFLARE_API_TOKEN` secret) |
| production | `rank-zero-api` | manual workflow, type `deploy production` |

## Staging
- URL: **https://rank-zero-api-staging.assistant-service.workers.dev** (`/health`, `/v1/config`, `/openapi.json`)
- Resources (free plan, test data only): D1 `rank-zero-staging` (`93f4f19e-…`), KV `rank-zero-config-staging`. IDs are in `backend/wrangler.jsonc`.
- AI is **off** (`AI_ENABLED="false"`, no `NVIDIA_API_KEY` secret). Every route is rate-limited per IP (120/min).
- Deploys on every merge to `main` once the `CLOUDFLARE_API_TOKEN` secret exists; the workflow migrates D1, deploys, then smoke-tests `/health`.

### Cloudflare API token (for CI)
Cloudflare dashboard → profile icon → **My Profile → API Tokens → Create Token** → template **Edit Cloudflare Workers** → **Use template** → under Permissions **+ Add more**: *Account · D1 · Edit* → Account Resources: your account → Zone Resources: *All zones* → **Continue to summary → Create Token** → copy it.
Then GitHub → repo → **Settings → Secrets and variables → Actions → New repository secret** → name `CLOUDFLARE_API_TOKEN`.
`account_id` is in `wrangler.jsonc` (not a secret), so no account-ID secret is needed.

## Google Sign-In
- Google Cloud project `rank-zero-517304`, consent screen **External / Testing** (only listed test users can sign in until it's published, which needs the owner's OK).
- **Web** client ID (public) is in `backend/wrangler.jsonc` (`GOOGLE_WEB_CLIENT_ID`) and `android/app/build.gradle.kts`.
- **Android** client(s): package `app.rankzero.android.debug` (and `app.rankzero.android` for release tests) with the upload-key SHA-1 `D6:C5:95:C7:5F:23:4C:8F:C1:BB:3A:D3:62:E7:E8:88:35:5E:9D:88`. CI signs debug builds with the upload key, so this SHA-1 covers CI APKs. Local builds use your own debug key: add its SHA-1 as another Android client.

## Android signing
Release builds are signed with the **upload key** (Play App Signing holds the real app-signing key, so a lost upload key can be reset through Play Console).
CI secrets: `RZ_UPLOAD_KEYSTORE_BASE64`, `RZ_UPLOAD_KEYSTORE_PASSWORD` (alias defaults to `rankzero-upload`; PKCS12 uses the same password for the key).
Backup: owner's private Google Drive folder **"Rank Zero - Signing Key (PRIVATE)"** (keystore as base64 text, credentials, restore steps). Never share it.
Without them, CI still builds an **unsigned** AAB and warns.

## Artifacts
Actions → a run → *Artifacts*: `rank-zero-debug-apk` (install on a phone), `rank-zero-release-aab` (for Play Console).
