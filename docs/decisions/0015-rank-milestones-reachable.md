# 0015 · Rank milestones stay reachable
**Status:** accepted (2026-12-13, during the audit Evren asked for; open to Evren's veto)

**Context.** Ranks C to S ask for personal bests at given stages, such as "Plank: 2:00 in one set" (ADR-0011). Each was compared as a raw amount on that stage or any later one. Two holes made ranks impossible to reach:
- **Passed stages.** The ladder never gives an exercise again once it's passed. When a later stage uses another unit or has a smaller target, the amount can't be logged there.
  - Rank A asks for a 2-minute plank (stage 3). Past planks come sit-ups and V-ups (reps; at most 45 and 36 in one set) and the hollow hold (at most 90 s).
  - Rank A also needs level 35, and by then players are long past planks.
- **Limitations.** For safety, limitations stop the ladder before some stages (ADR-0011).
  - With knees or ankles, cardio stops at brisk walks. Ranks C to S all ask for an easy jog, so those Challengers stayed at rank D for good.
  - Knees, wrists, shoulders and lower back also blocked the A and S milestones on their tracks.

**Decision.** A milestone counts in three ways (`milestoneAmount` in `backend/src/domain/game/achievements.ts`):
- **On its own stage**, at its amount (as before).
- **On a later stage**, at the same share of that exercise's target, or at the same amount when that is less and in the same unit.
  - A later stage is harder per rep or second, so 45 minutes of a harder run count for 45 minutes of an easy jog.
  - Rank A's 2-minute plank becomes 60 s of hollow hold, 30 sit-ups or 24 V-ups.
  - Rank B's 25 full push-ups (against a target of 12) become 21 close-hand or feet-up push-ups (against a target of 10).
- **When limitations stop the ladder before its stage**, on the last stage they allow, at the same share of that stage's target. With bad knees:
  - Rank C's 20-minute easy jog (that stage's target) becomes a 25-minute brisk walk (the brisk walk's target).
  - Rank S's 60 minutes become 75.

The Status screen shows each milestone as the Challenger met it, or as they can work toward it now (`milestoneNow`). The server sends this as `stage` and `amount` beside the milestone's own fields, for example "Brisk walk: 25 min in one set".

A test covers every rank and title milestone, under every mix of limitations. On each stage from the milestone's own up to the last one the limitations allow, the amount must fit in what one set may log: 3× the stage's target, and at most `MAX_SET`.

**Consequences.**
- Ranks stay server-only: no Kotlin mirror and no vectors.
- A Challenger who reaches a milestone's own stage meets it exactly as written in `ranks.json`.
- A new milestone must stay within 3× its own stage's target, or the test fails.
- Ranks never drop, so a Challenger who removes a limitation keeps any rank earned while they had it.
