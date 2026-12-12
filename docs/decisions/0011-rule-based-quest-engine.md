# 0011 · Rule-based quest engine (Phase 1)
**Status:** accepted (Phase 1)

**Context.** Phase 1 needs daily quests without AI that start truly small, adapt, and can never hurt a beginner. The same logic must run offline on the phone.

**Decision.** A pure, deterministic engine in TypeScript (`backend/src/domain/game`, authoritative) mirrored in Kotlin (`android/core/domain/.../game`), both driven by the JSON in `shared/game-config/` and held equal by generated golden vectors (`shared/test-vectors/game`, checked in CI).

Rules (safety rules are code, never config the AI can touch):
- **Placement:** 0 or partial push-ups → **wall push-ups** (stage 0). Other tracks by measured reps/minutes; limitations push placement down to the highest allowed stage.
- **Schedule:** the Challenger picks 2–6 training weekdays; 1–2 of the other days are **rest days** (prefer the day after training), the rest are **light days** (2-minute mobility). Rest and pain days keep the streak.
- **Progression:** prescriptions are per set. After a session that completed every set rated easy/okay: +1 step on the smallest set, or add a set once all sets reach the target amount. A **stage up** needs the stage target hit in **2 consecutive** sessions (easy/okay), moves **one stage** only, restarts at that stage's small start dose, and never enters a stage the Challenger's limitations rule out. Hard holds; 2 hards in a row deload to 85%; under 50% done drops one step. Never below the stage start dose.
- **Weekly cap:** today's planned weighted volume + the last 6 days ≤ **110%** of the 7 days before. Weight = amount × (4 + stage) so stages compare. No cap while there's no previous week (the first week only adds +1 step per session).
- **Missed days:** only missed *training* days count (light days are optional). 1 missed → **recovery** quest at 70% volume, no progression. 2+ missed → **slipping** quest: one small set ("2 minutes today, Challenger"). After >7 days without training, doses restart at the stage start dose. Missed days never add volume.
- **Pain:** a pain check-in replaces the day with gentle mobility; 3+ pain days in a week → advice to see a professional. No progression.
- **No diet, calorie or weight targets** anywhere (banned-terms test covers all game wording).
- **XP:** per exercise (20 + 5 × stage) × completion; full-quest bonus (30 normal, 10 other); streak bonus +5%/day capped at +50%.
- **Ranks** need milestones (personal bests at given stages + level + best streak), never drop. Everyone starts at F and reaches E at Level 2 (Evren, 2026-12-12; players who were already E keep it; migration 0011 lets `player_stats.rank` hold F). **Titles** from simple conditions.

**Consequences.** Every engine change updates both languages and regenerates vectors (`npm run vectors`); CI fails on drift. Ranks and titles are server-only (shown after sync).
