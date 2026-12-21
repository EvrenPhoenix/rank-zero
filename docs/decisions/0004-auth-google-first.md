# 0004 · Google Sign-In first; magic links dev/staging only
**Status:** superseded by [ADR-0016](0016-passwordless-passkey-auth.md) (originally accepted in Phase 0, implemented in Phase 1; permanently removed in `v0.2.0`)

**Context.** No domain yet, so no email sending.

**Decision.** Google Sign-In is the main login. Email magic links exist only in dev/staging: the link is written to the server log instead of emailed. Email sending goes through an `EmailSender` interface (`LogEmailSender` now; Resend or Cloudflare Email later via config, no code changes). Short-lived JWT access tokens + rotating refresh tokens with reuse detection; rate limits on auth routes.

**Consequences.** Production has no email login until a domain + provider are added.

**Update (2026-12-14, #120): a lost reply.** A phone can miss the reply to a refresh (bad signal, app closed mid-request) and send the token it still holds again; strict reuse detection then signed the Challenger out for nothing. Now a replaced token can be exchanged again within a day (`REPLACED_GRACE_MS`) as long as its replacement has never been used. That unused replacement is revoked without being replaced, so whoever holds it ends the family when they use it. Any other reuse still revokes the whole family, and a family keeps one live token. Trade-off: someone who stole a token the phone had already used could take the session until the phone next refreshes (then the family ends). The token is stored only under a Keystore key and never logged, so that theft is unlikely, while lost replies are ordinary on phones.
