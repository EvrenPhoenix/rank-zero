# 0004 · Google Sign-In first; magic links dev/staging only
**Status:** accepted (Phase 0, implemented in Phase 1)

**Context.** No domain yet, so no email sending.

**Decision.** Google Sign-In is the main login. Email magic links exist only in dev/staging: the link is written to the server log instead of emailed. Email sending goes through an `EmailSender` interface (`LogEmailSender` now; Resend or Cloudflare Email later via config, no code changes). Short-lived JWT access tokens + rotating refresh tokens with reuse detection; rate limits on auth routes.

**Consequences.** Production has no email login until a domain + provider are added.
