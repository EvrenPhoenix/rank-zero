## Summary
<!-- Briefly describe what this PR changes and why. -->

## Verification
- [ ] Backend checks passed (`npm run lint && npm run format:check && npm run typecheck && npm test && npm run openapi:check && npm run vectors:check && npm run build`) — *if `backend/` or `shared/` changed*
- [ ] Android checks passed (`./gradlew :core:domain:test testDebugUnitTest :app:lintDebug :app:assembleStaging`) — *if `android/` or `shared/` changed*
- [ ] Room schema untouched, or `RankZeroDatabase` version raised with migration + committed `core/data/schemas/<version>.json`
- [ ] D1 migrations untouched (append-only)
- [ ] Original-IP wording checked (Challenger, Rift — never banned terms)
- [ ] Secret scan clean (`./scripts/check-secrets.sh`; no keys, tokens, or `.dev.vars`)
- [ ] UI screenshots updated & visually inspected — *if UI changed*
