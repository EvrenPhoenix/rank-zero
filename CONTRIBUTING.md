# Contributing to Rank Zero

Thank you for your interest in **Rank Zero**!

Rank Zero is **proprietary, source-available software** (see [`LICENSE`](LICENSE)). Because all rights are reserved by Evren Phoenix, **unsolicited code pull requests cannot be accepted or merged** without a prior written agreement.

## How You Can Help

- **Report bugs:** Use the [Bug report](.github/ISSUE_TEMPLATE/bug_report.yml) template with your app version, Android version, device model, and reproduction steps.
- **Suggest features or improvements:** Use the [Feature request](.github/ISSUE_TEMPLATE/feature_request.yml) template.
- **Report security issues:** Follow [`SECURITY.md`](SECURITY.md) — never post vulnerabilities publicly.
- **Licensing, partnerships, or contributor enquiries:** Contact [Evren Phoenix](https://github.com/EvrenPhoenix) directly.

## For Authorised Contributors

If you have prior written permission to contribute code, follow the engineering rules in [`CLAUDE.md`](CLAUDE.md) (summarised in [`AGENTS.md`](AGENTS.md)) and run the full verification suite before opening a PR:

```bash
# Install local pre-commit secret scanner once
./scripts/install-hooks.sh

# Backend checks
cd backend && npm ci && npm run lint && npm run format:check && npm run typecheck && npm test && npm run openapi:check && npm run vectors:check && npm run build

# Android checks
cd android && ./gradlew :core:domain:test testDebugUnitTest :app:lintDebug :app:assembleStaging
```

Key repository rules:
- Use original IP terminology only (**Challenger**, **Rift**; never banned terms checked by `backend/test/original-ip.test.ts`).
- Keep TypeScript (`backend/src/domain/game`) and Kotlin (`android/core/domain/.../game`) progression logic and `shared/test-vectors/` in sync.
- Treat D1 migrations and Room schemas as append-only — never edit shipped migrations or silently rewrite `android/core/data/schemas/*.json`.
- Never commit secrets, tokens, `.dev.vars`, or keystores.
