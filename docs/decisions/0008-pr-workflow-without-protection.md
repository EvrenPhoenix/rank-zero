# 0008 · PR workflow without branch protection (for now)
**Status:** accepted (Phase 0)

**Context.** Branch protection on private repos needs a paid GitHub plan.

**Decision.** No protection rules yet, but all work still goes through PRs into `main`, and CI runs on every PR. Revisit when the repo goes public or the plan is upgraded.
