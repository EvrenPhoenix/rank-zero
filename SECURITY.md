# Security Policy

## Reporting a Vulnerability

Please **do not** report security vulnerabilities, exposed secrets, auth bypasses, or privacy issues in public GitHub issues or pull requests.

Instead, report them privately via one of the following:

1. **GitHub Private Vulnerability Reporting** (if enabled on the repository): **Security → Advisories → Report a vulnerability**.
2. **Direct contact:** Reach [Evren Phoenix](https://github.com/EvrenPhoenix) privately with a clear summary, reproduction steps, affected component (Android app, Worker API, Party chat, etc.), and potential impact.

### Response Expectations

- **Acknowledgement:** within 72 hours (best effort; solo-maintained project).
- **Assessment & fix:** critical issues affecting user data, auth, or secrets are prioritised immediately.
- **Coordinated disclosure:** please allow reasonable time to deploy a fix before disclosing details publicly.

---

## Supported Versions

| Version | Supported |
| :--- | :---: |
| `0.1.x` (latest release on `main`) | Yes |
| Older snapshots / forks | No |

---

## Security & Privacy Highlights

- **No secrets in the Android app:** Only the Cloudflare Worker communicates with AI providers or signs tokens.
- **Authentication:** Entirely passwordless **WebAuthn / FIDO2 passkeys** (Android Credential Manager + `@simplewebauthn/server`) with discoverable sign-in, single-use short-lived challenges, `/.well-known/assetlinks.json`, fresh passkey re-authentication for sensitive actions, and a single-use **32-character recovery key** (160-bit uniform entropy, stored only as a peppered PBKDF2-HMAC-SHA256 verifier). 15-minute HS256 access tokens carry a session ID for instant server-side revocation; rotating single-use refresh tokens are stored hashed on the server and encrypted via Android Keystore on device.
- **No passwords or unnecessary PII:** Zero email addresses, phone numbers, traditional passwords, ownership passwords, or Google Sign-In accounts required.
- **Health & minor safety:** Explicit consent is required before storing limitations/pain check-ins; age gate is 13+; free-text party chat and matchmaking require 18+.
- **Data portability & deletion:** `GET /v1/me/export` returns stored player data (excluding passkey public keys, recovery verifiers, challenges, reauth grants, and refresh tokens); `DELETE /v1/me` requires fresh passkey confirmation, revokes sessions/challenges/recovery keys immediately, leaves parties, removes chat messages, and schedules full purge within 30 days.
- **Abuse controls:** Per-IP and per-user rate limits (`RL_PUBLIC`, `RL_AUTH`, `RL_USERNAME`, `RL_SOCIAL`, `RL_AI`), 5-attempt/15-min recovery lockout, strict Zod input bounds across all endpoints, bounded opt-in AI decision menus, and automated secret scanning (`scripts/check-secrets.sh` + gitleaks) on every PR.

For technical architecture and security internals, see [`docs/security.md`](docs/security.md).
