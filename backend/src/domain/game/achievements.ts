import { gameConfig, RANKS, type GameConfig, type Rank, type TitleDef, type Track } from "./config";

export interface PersonalBest {
  track: Track;
  stage: number;
  /** Best single set (reps or seconds). */
  amount: number;
}

const meets = (bests: readonly PersonalBest[], track: Track, minStage: number, minAmount: number) =>
  bests.some((b) => b.track === track && b.stage >= minStage && b.amount >= minAmount);

/** Highest rank whose milestones are all met. Ranks never go down. */
export function evaluateRank(
  facts: { level: number; bests: PersonalBest[]; bestStreak: number; currentRank: Rank },
  cfg: GameConfig = gameConfig,
): Rank {
  let best = RANKS.indexOf(facts.currentRank);
  for (const r of cfg.ranks) {
    const i = RANKS.indexOf(r.rank);
    const ok =
      facts.level >= r.minLevel &&
      facts.bestStreak >= r.minBestStreak &&
      r.bests.every((b) => meets(facts.bests, b.track, b.minStage, b.minAmount));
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
          return meets(facts.bests, c.track, c.minStage, c.minAmount);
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
