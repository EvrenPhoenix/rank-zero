import { gameConfig, RANKS, type GameConfig, type Rank, type Track } from "./config";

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
