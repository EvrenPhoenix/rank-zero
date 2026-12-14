import {
  gameConfig,
  highestAllowedStage,
  isAllowed,
  RANKS,
  stageDef,
  stagesOf,
  type GameConfig,
  type Limitation,
  type Rank,
  type TitleDef,
  type Track,
} from "./config";

export interface PersonalBest {
  track: Track;
  stage: number;
  /** Best single set (reps or seconds). */
  amount: number;
}

/** A rank or title milestone: a best set at a stage of a track ("Plank: 2:00 in one set"). */
export interface Milestone {
  track: Track;
  minStage: number;
  minAmount: number;
}

/** The last stage the ladder reaches with these limitations: it never steps onto a stage they avoid. */
export function topStage(cfg: GameConfig, track: Track, limitations: readonly Limitation[]): number {
  const stages = stagesOf(cfg, track);
  let s = 0;
  while (s + 1 < stages.length && isAllowed(stages[s + 1]!, limitations)) s++;
  return s;
}

/**
 * What a best set at `stage` needs to meet the milestone, or null when a set there doesn't count.
 * The ladder never gives an exercise again once it's passed, and limitations stop it before some
 * stages, so a milestone also counts:
 * - on a later stage, at the same share of that exercise's target (twice the plank's 60 s target
 *   is twice the hollow hold's 30 s, or twice 12 V-ups), or at the same amount when that is less
 *   and in the same unit (45 minutes of a harder run count for 45 of an easy jog);
 * - when limitations stop the ladder before the milestone's stage, on the last stage they allow, at
 *   the same share of its target (with bad knees, an easy jog's 20 minutes become a brisk walk's 25).
 * A milestone within 3x its own target (what one set may log) stays within that on every stage.
 */
export function milestoneAmount(
  m: Milestone,
  stage: number,
  limitations: readonly Limitation[],
  cfg: GameConfig = gameConfig,
): number | null {
  const want = stageDef(cfg, m.track, m.minStage);
  const at = stageDef(cfg, m.track, stage);
  if (stage < m.minStage) {
    const top = topStage(cfg, m.track, limitations);
    if (top >= m.minStage || stage !== top) return null;
  }
  const share = Math.max(1, Math.ceil((m.minAmount * at.target.amount) / want.target.amount));
  return stage > m.minStage && at.unit === want.unit ? Math.min(m.minAmount, share) : share;
}

/** Whether one of the bests meets the milestone (see milestoneAmount). */
export function milestoneMet(
  bests: readonly PersonalBest[],
  m: Milestone,
  limitations: readonly Limitation[],
  cfg: GameConfig = gameConfig,
): boolean {
  return bests.some(
    (b) => b.track === m.track && b.amount >= (milestoneAmount(m, b.stage, limitations, cfg) ?? Infinity),
  );
}

/**
 * The milestone as this Challenger meets it, or works toward it now: the set that met it; else
 * the stage they train on once it's at or past the milestone's, the milestone's own stage before
 * that, or the last stage their limitations allow when those stop the ladder before it.
 */
export function milestoneNow(
  m: Milestone,
  facts: { stage: number; bests: readonly PersonalBest[]; limitations: readonly Limitation[] },
  cfg: GameConfig = gameConfig,
): { stage: number; amount: number } {
  const need = (stage: number) => milestoneAmount(m, stage, facts.limitations, cfg);
  const met = facts.bests.find((b) => b.track === m.track && b.amount >= (need(b.stage) ?? Infinity));
  const top = topStage(cfg, m.track, facts.limitations);
  const on = highestAllowedStage(cfg, m.track, facts.stage, facts.limitations);
  const stage = met?.stage ?? (top < m.minStage ? top : Math.max(m.minStage, on));
  return { stage, amount: need(stage)! };
}

/** Highest rank whose milestones are all met. Ranks never go down. */
export function evaluateRank(
  facts: {
    level: number;
    bests: PersonalBest[];
    bestStreak: number;
    currentRank: Rank;
    limitations?: readonly Limitation[];
  },
  cfg: GameConfig = gameConfig,
): Rank {
  let best = RANKS.indexOf(facts.currentRank);
  for (const r of cfg.ranks) {
    const i = RANKS.indexOf(r.rank);
    const ok =
      facts.level >= r.minLevel &&
      facts.bestStreak >= r.minBestStreak &&
      r.bests.every((b) => milestoneMet(facts.bests, b, facts.limitations ?? [], cfg));
    if (ok && i > best) best = i;
  }
  return RANKS[best]!;
}

export interface TitleFacts {
  questsCompleted: number;
  bestStreak: number;
  trackStages: Record<Track, number>;
  bests: PersonalBest[];
  slippingCompleted: number;
  hardRatings: number;
  /** Local hour (0-23) when the latest quest was completed, if one just was. */
  lastCompletionHour?: number;
  limitations?: readonly Limitation[];
}

/** Title ids newly earned (not already owned), in config order. */
export function newTitles(facts: TitleFacts, owned: readonly string[], cfg: GameConfig = gameConfig): string[] {
  return cfg.titles
    .filter((t) => !owned.includes(t.id))
    .filter((t) => {
      const c = t.condition;
      switch (c.type) {
        case "questsCompleted":
          return facts.questsCompleted >= c.min;
        case "streak":
          return facts.bestStreak >= c.min;
        case "trackStage":
          return facts.trackStages[c.track] >= c.min;
        case "best":
          return milestoneMet(facts.bests, c, facts.limitations ?? [], cfg);
        case "slippingCompleted":
          return facts.slippingCompleted >= c.min;
        case "completedBeforeHour":
          return facts.lastCompletionHour !== undefined && facts.lastCompletionHour < c.hour;
        case "completedFromHour":
          return facts.lastCompletionHour !== undefined && facts.lastCompletionHour >= c.hour;
        case "hardRatings":
          return facts.hardRatings >= c.min;
        case "riftCleared":
          return false; // awarded when the party clears its Rift (services/rift.ts), not by a quest
      }
    })
    .map((t) => t.id);
}

export interface TitleProgress {
  current: number;
  target: number;
}

/**
 * How far a Challenger is toward a title, for conditions that count up (quests, best streak,
 * stages, hard ratings...). Null for one-off moments (time of day) and party titles. Display only:
 * it never awards anything; newTitles does.
 */
export function titleProgress(title: TitleDef, facts: Omit<TitleFacts, "lastCompletionHour">): TitleProgress | null {
  const c = title.condition;
  const of = (current: number, target: number) => ({ current: Math.max(0, Math.min(current, target)), target });
  switch (c.type) {
    case "questsCompleted":
      return of(facts.questsCompleted, c.min);
    case "streak":
      return of(facts.bestStreak, c.min);
    case "trackStage":
      return of(facts.trackStages[c.track] ?? 0, c.min);
    case "best":
      return of(
        Math.max(0, ...facts.bests.filter((b) => b.track === c.track && b.amount >= c.minAmount).map((b) => b.stage)),
        c.minStage,
      );
    case "slippingCompleted":
      return of(facts.slippingCompleted, c.min);
    case "hardRatings":
      return of(facts.hardRatings, c.min);
    case "completedBeforeHour":
    case "completedFromHour":
    case "riftCleared":
      return null;
  }
}
