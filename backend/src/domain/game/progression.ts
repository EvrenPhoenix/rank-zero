import { gameConfig, isAllowed, stageDef, stagesOf, type GameConfig, type Limitation, type Rating } from "./config";
import { atTarget, increase, minusStep, scaleDown, startAmounts, sum } from "./dose";
import type { QuestKind, TrackState } from "./types";

export interface SessionResult {
  kind: QuestKind;
  /** Stage of the exercise that was prescribed (may differ if a limitation forced a lower stage). */
  exerciseStage: number;
  prescribed: number[];
  done: number[];
  rating: Rating;
  /** Prescription eased by the AI (ADR-0013): never changes progression, up or down. */
  adapted?: boolean;
}

/**
 * Progression after one finished exercise. Safety rules (cannot be overridden):
 * - only normal quests progress (recovery/slipping/light/mobility never do)
 * - AI-adapted exercises never change the state (no hit, no step, no deload)
 * - +1 step at a time; one stage up at most, only after `hitsToAdvance`
 *   consecutive sessions at the stage target rated easy/okay
 * - never into a stage the Challenger's limitations rule out
 * - hard ratings hold; repeated hard ratings deload
 */
export function applySession(
  state: TrackState,
  r: SessionResult,
  limitations: readonly Limitation[],
  cfg: GameConfig = gameConfig,
): { state: TrackState; stageUp: boolean } {
  if (r.kind !== "normal" || r.adapted === true || r.exerciseStage !== state.stage || r.prescribed.length === 0)
    return { state, stageUp: false };
  const p = cfg.rules.progression;
  const def = stageDef(cfg, state.track, state.stage);
  const completedAll = r.done.length >= r.prescribed.length && r.prescribed.every((a, i) => (r.done[i] ?? 0) >= a);
  const keep = (amounts: number[], hits: number, hardStreak: number) => ({
    state: { ...state, amounts, hits, hardStreak },
    stageUp: false,
  });

  if (!completedAll) {
    const pct = Math.floor((100 * sum(r.done.map((d, i) => Math.min(d, r.prescribed[i] ?? 0)))) / sum(r.prescribed));
    const hard = r.rating === "hard" ? state.hardStreak + 1 : 0;
    return keep(pct < p.lowCompletionPercent ? minusStep(r.prescribed, def) : [...r.prescribed], 0, hard);
  }
  if (r.rating === "hard") {
    const hard = state.hardStreak + 1;
    if (hard >= p.hardStreakToDeload) return keep(scaleDown(r.prescribed, def, p.deloadPercent), 0, 0);
    return keep([...r.prescribed], 0, hard);
  }
  if (atTarget(r.prescribed, def)) {
    const hits = state.hits + 1;
    const next = stagesOf(cfg, state.track)[state.stage + 1];
    if (hits >= p.hitsToAdvance && next && isAllowed(next, limitations)) {
      return {
        state: { ...state, stage: next.stage, amounts: startAmounts(next), hits: 0, hardStreak: 0 },
        stageUp: true,
      };
    }
    return keep([...r.prescribed], hits, 0);
  }
  return keep(increase(r.prescribed, def), 0, 0);
}
