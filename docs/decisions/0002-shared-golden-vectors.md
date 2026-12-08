# 0002 · Server-authoritative progression, mirrored in Kotlin, shared golden vectors
**Status:** accepted (Phase 0)

**Context.** XP/ranks must be cheat-resistant (server decides) but the app must give instant feedback and work offline for days.

**Decision.** Rules are implemented twice: TypeScript (`backend/src/domain`) is authoritative; Kotlin (`android/core/domain`) predicts locally and builds fallback quests offline. Both test suites run the same JSON cases in `shared/test-vectors/`. Formulas avoid platform-dependent rounding (e.g. round() of values that are never exactly .5).

**Consequences.** Any change to a rule must update the vectors, and CI fails if either side drifts. The server reconciles client predictions on sync.
