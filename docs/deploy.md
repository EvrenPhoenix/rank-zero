# Deploy

## Environments
| Env | Worker name | Trigger |
|---|---|---|
| dev | local `wrangler dev` | you |
| staging | `rank-zero-api-staging` | every merge to `main` (once enabled) |
| production | `rank-zero-api` | manual workflow, type `deploy production` |

## Switching staging on (end of Phase 0, with owner's OK)
1. Create the staging D1 database and KV namespace (free plan), put their IDs in `backend/wrangler.jsonc` (`env.staging`).
2. Create a Cloudflare API token (Phase 0 permissions): *Account › Workers Scripts › Edit*, *Account › D1 › Edit*, *Account › Workers KV Storage › Edit*, *Account › Account Settings › Read*, *User › Memberships › Read*, *User › User Details › Read*. Later: *Queues › Edit*, *R2 › Edit*, *AI Gateway › Edit*.
3. GitHub repo → Settings → Secrets and variables → Actions:
   - Secrets: `CLOUDFLARE_API_TOKEN`, `CLOUDFLARE_ACCOUNT_ID`
   - Variables: `STAGING_DEPLOY_ENABLED` = `true`, `STAGING_API_BASE_URL` = the staging URL (ends with `/`)
4. Set Worker secrets once: `npx wrangler secret put NVIDIA_API_KEY --env staging`.

## Android signing
Release builds are signed with the **upload key** (Play App Signing holds the real app-signing key, so a lost upload key can be reset through Play Console).
CI secrets: `RZ_UPLOAD_KEYSTORE_BASE64`, `RZ_UPLOAD_KEYSTORE_PASSWORD`, `RZ_UPLOAD_KEY_ALIAS`, `RZ_UPLOAD_KEY_PASSWORD`.
Without them, CI still builds an **unsigned** AAB and warns.

## Artifacts
Actions → a run → *Artifacts*: `rank-zero-debug-apk` (install on a phone), `rank-zero-release-aab` (for Play Console).
