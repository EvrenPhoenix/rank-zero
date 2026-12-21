# ADR-0016: Passwordless Passkey Authentication & 32-Character Recovery Keys

- **Status:** Accepted (supersedes ADR-0004 and temporary dual-password auth)
- **Date:** 2026-12-20

## Context

Rank Zero is preparing for a public beta launch promoted on X with potential traffic spikes from thousands of new Challengers. Earlier approaches introduced friction and unnecessary personal data:

- **Google Sign-In / OAuth (ADR-0004):** Required a Google account, OAuth consent screens, and test-user allowlists during early access.
- **Temporary dual-password auth:** Improved testing freedom but still relied on user-chosen passwords, password reuse risk, and high KDF CPU cost on every login.

## Decision

Permanently remove all obsolete authentication systems (Google Sign-In, Google OAuth, email magic links, password-based auth, dual-password auth, and ownership passwords). Establish a single, definitive, passwordless architecture with three pillars:

1. **Username (public identity)**
   - ASCII alphanumeric only (`^[A-Za-z0-9]{3,20}$`).
   - Preserves original capitalisation while enforcing case-insensitive uniqueness via `accounts.username_lower`.
   - Reserved and impersonation names rejected server-side via exact match (`RESERVED_EXACT`) and clear impersonation prefixes (`RESERVED_PREFIXES`) in `backend/src/lib/auth/username.ts`, aligned identically with Android (`shared/game-config/banned-terms.json` remains strictly for in-game copy, not user handles).
   - Debounced live availability checking with request cancellation, stale-response protection, and dedicated `RL_USERNAME` rate limiting (60/min per IP).
   - Immutable internal `users.id` (UUID v4) is independent of the username, so renaming preserves all progression, rank, stats, streaks, titles, and party history.

2. **Passkey (WebAuthn / FIDO2 primary credential)**
   - Android Credential Manager (`androidx.credentials` + `androidx.credentials.play.services`, **zero** `googleid` dependency).
   - Server-side verification via `@simplewebauthn/server` on Cloudflare Workers.
   - Discoverable (usernameless) sign-in: returning Challengers tap **Sign in with passkey** without typing a username.
   - Short-lived (5 min), single-use cryptographic challenges in `auth_challenges`.
   - Strictly validates relying party ID (`RP_ID`), expected origins (`WEBAUTHN_ORIGINS` + SHA-256 Android APK key hashes from `ASSETLINKS_SHA256_FINGERPRINTS`), user verification (`required`), and authenticator signature counter monotonicity.
   - Android Digital Asset Links served at `GET /.well-known/assetlinks.json`.
   - Fresh passkey re-authentication issues short-lived (5 min), single-use, scoped grants (`reauth_grants`) required for: changing username, adding/removing passkeys, regenerating recovery key, and deleting the account.
   - Instant server-side session revocation: access tokens carry `sid` (`family_id`), checked against live `refresh_tokens` in the same D1 read as `users.deleted_at`.

3. **32-Character Recovery Key (emergency backup)**
   - Exactly **32** randomly generated characters from the unambiguous 32-character alphabet `ABCDEFGHJKLMNPQRSTUVWXYZ23456789` (uppercase ASCII letters and digits; excludes `O`, `0`, `I`, `1`, and special symbols).
   - **160 bits of uniform cryptographic entropy** via `crypto.getRandomValues` masked with `byte & 0x1f` (256 is evenly divisible by 32 — zero modulo bias).
   - Displayed in eight groups of four separated by hyphens (`K7XM-9PQR-4TWN-8HDF-6ZBY-3VJK-5MRC-2XGA`); hyphens are purely visual and recovery input automatically normalises case, spaces, and hyphens.
   - Backend stores **only** a non-reversible salted verifier: `PBKDF2-HMAC-SHA256(100,000 iterations, 16-byte random salt, HMAC-SHA-256(pepper, canonicalKey))` (`rk_v2$...`).
   - Single-use, atomically claimed during recovery before revoking previous passkeys, signing out all active sessions, and issuing a replacement passkey + fresh 32-character recovery key.
   - Interrupted recovery leaves existing passkeys, sessions, and the recovery key intact.
   - Lockout after 5 failed recovery attempts per account (15 minutes).
   - Android presentation screen applies `FLAG_SECURE`, sensitive clipboard protection (`EXTRA_IS_SENSITIVE` + 60-second auto-clear), SAF file export/import, offline local QR generation & decoding via ZXing, and a lightweight 2-group save verification challenge before continuing.

## Database Changes

`backend/migrations/0014_passkey_auth.sql` drops `password_credentials`, `magic_links`, and `auth_identities`, adds `accounts`, `passkeys`, `recovery_keys` (partial unique index ensuring at most one `'active'` key per user), `auth_challenges`, and `reauth_grants`, and extends `refresh_tokens` with non-PII session metadata (`device_name`, `last_used_at`, `country_code` — no IP addresses stored).

## Cloudflare Operating Cost Estimates (Public Beta)

Assumptions per monthly active user (MAU):
- **Average daily active ratio:** ~40% DAU/MAU.
- **Requests per DAU per day:** ~35 HTTP requests (launch `/v1/me`, quest fetch, sync batches, occasional party/chat/auth) ≈ **420 requests/MAU/month**.
- **D1 rows read per request (avg, after `readTogether` batching):** ~18 rows; **rows written:** ~2.5 rows.
- **Durable Object party chat:** ~20% of users in active parties with WebSocket hibernation (~40 messages/month/user).
- **Cloudflare Workers Paid Plan:** base \$5/month includes 10M requests, 30M CPU ms, 25B D1 rows read, 50M D1 rows written, 5 GB D1 storage, 1M DO requests.
- **AI quest tuning:** assumed off in production (`AI_ENABLED=false`); if enabled with NVIDIA NIM or Workers AI, budget separately.

| Active Users (MAU) | Est. Requests / mo | Est. D1 Reads / mo | Est. D1 Writes / mo | Est. Monthly Cloudflare Cost | Notes |
| :---: | :---: | :---: | :---: | :---: | :--- |
| **1,000** | ~0.42M | ~7.6M | ~1.1M | **\$0 – \$5 / mo** | Fits inside Free tier limits for light traffic; Paid (\$5/mo) recommended for headroom during X launch spikes. |
| **5,000** | ~2.1M | ~38M | ~5.3M | **\$5 / mo** | Comfortably inside Workers Paid base allowance (10M req / 25B reads / 50M writes). |
| **10,000** | ~4.2M | ~76M | ~10.5M | **\$5 / mo** | Still inside base allowances; add billing budget alert at \$15/mo. |
| **50,000** | ~21M | ~380M | ~53M | **\$10 – \$18 / mo** | ~11M overage Worker req (~\$3.30), ~3M overage D1 writes (~\$3.00), DO hibernation + small KV/Logpush headroom. |

> **Cost-safety recommendation:** Upgrade to the **Workers Paid Plan (\$5/month)** before promoting on X (to remove free-tier CPU/daily D1 caps and prevent launch-day 503s), configure a custom production domain (e.g. `api.rankzero.app`) so `RP_ID` is permanent and portable, and set a Cloudflare billing notification threshold (e.g. \$20/month). No financial commitments have been made automatically.

## Required External Steps Before Real-Device Passkey Launch

1. **Custom production domain** (recommended before public X launch): set `RP_ID` and `WEBAUTHN_ORIGINS` in `backend/wrangler.jsonc` to your permanent domain (WebAuthn passkeys are bound to `RP_ID`).
2. **Digital Asset Links fingerprint:** extract the SHA-256 certificate fingerprint of the real signing keystore (`RZ_UPLOAD_KEYSTORE_BASE64`) and set `ASSETLINKS_SHA256_FINGERPRINTS` on the Worker so `GET /.well-known/assetlinks.json` serves valid app links.
3. **Optional dedicated recovery pepper:** run `wrangler secret put RECOVERY_PEPPER --env staging` (and `production`) with ≥ 32 random characters. (Falls back safely to a domain-separated HMAC sub-key of `JWT_SECRET` when unset.)
4. **Reset staging D1 & deploy:** confirm the staging reset scope, run `.github/workflows/reset-staging-data.yml` (`mode: execute-reset`), apply migration `0014_passkey_auth.sql`, and deploy the Worker.
