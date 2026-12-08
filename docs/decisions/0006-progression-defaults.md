# 0006 · Progression defaults
**Status:** accepted (Phase 0)

**Decision.** Streak day kept at ≥ 75% quest completion (rest days and completed recovery quests also count). XP to next level = round(100 × L^1.5), max level 100. Both live in `shared/game-config/progression.json`, overridable via KV (`progression:v1`). An invalid override is ignored, never served.
