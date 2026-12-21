# Architecture Decision Records

One file per decision: context → decision → consequences. Never rewrite an accepted ADR; supersede it with a new one.

| # | Decision |
|---|---|
| [0001](0001-monorepo-and-stack.md) | Monorepo; Kotlin/Compose app + Cloudflare Worker |
| [0002](0002-shared-golden-vectors.md) | Server-authoritative progression, mirrored in Kotlin, shared golden vectors |
| [0003](0003-single-game-strings-file.md) | One game-strings file + original-IP guard |
| [0004](0004-auth-google-first.md) | ~~Google Sign-In first; magic links dev/staging only~~ *(superseded by [0016](0016-passwordless-passkey-auth.md))* |
| [0005](0005-cloudflare-free-plan.md) | Stay on Cloudflare free plan; no R2 yet (built-in avatars) |
| [0006](0006-progression-defaults.md) | 75% streak rule, round(100 × L^1.5) level curve |
| [0007](0007-toolchain-pins.md) | Toolchain pins and workarounds |
| [0008](0008-pr-workflow-without-protection.md) | PR workflow without branch protection (for now) |
| [0009](0009-android-signing.md) | Upload key + Play App Signing |
| [0010](0010-staging-safety.md) | Staging: test data only, AI off, rate limits everywhere |
| [0011](0011-rule-based-quest-engine.md) | Rule-based quest engine: placement, schedule, progression, weekly cap, missed days, pain |
| [0012](0012-android-auth-and-offline.md) | Android sign-in, sessions and offline-first sync |
| [0013](0013-ai-quests.md) | AI-tuned quests: a closed menu of safe adjustments to the rule quest |
| [0014](0014-parties-and-rifts.md) | Phase 2: parties, weekly Rift, party chat, nudges, share cards, matchmaking |
| [0015](0015-rank-milestones-reachable.md) | Rank milestones stay reachable past their stage and with limitations |
| [0016](0016-passwordless-passkey-auth.md) | Passwordless WebAuthn/FIDO2 passkey authentication & 32-character recovery keys |
