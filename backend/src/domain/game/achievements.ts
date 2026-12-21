import {
  gameConfig,
  highestAllowedStage,
  isAllowed,
  RANKS,
  stageDef,
  stagesOf,
  type AtomicTitleCondition,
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
  level?: number;
  rank?: Rank;
  dungeonsCleared?: number;
  stats?: { strength: number; endurance: number; agility: number; vitality: number };
  /** Local hour (0-23) when the latest quest was completed, if one just was. */
  lastCompletionHour?: number;
  limitations?: readonly Limitation[];
}

function meetsAtomicCondition(c: AtomicTitleCondition, facts: TitleFacts, cfg: GameConfig): boolean {
  switch (c.type) {
    case "questsCompleted":
      return facts.questsCompleted >= c.min;
    case "streak":
      return facts.bestStreak >= c.min;
    case "trackStage":
      return (facts.trackStages[c.track] ?? 0) >= c.min;
    case "allTracksStage":
      return (
        (facts.trackStages.push ?? 0) >= c.min &&
        (facts.trackStages.legs ?? 0) >= c.min &&
        (facts.trackStages.core ?? 0) >= c.min &&
        (facts.trackStages.cardio ?? 0) >= c.min
      );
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
      return facts.dungeonsCleared !== undefined && facts.dungeonsCleared >= c.min;
    case "level":
      return facts.level !== undefined && facts.level >= c.min;
    case "rank":
      return facts.rank !== undefined && RANKS.indexOf(facts.rank) >= RANKS.indexOf(c.rank);
    case "stat":
      return facts.stats !== undefined && facts.stats[c.stat] >= c.min;
  }
}

/** Title ids newly earned (not already owned), in config order. */
export function newTitles(facts: TitleFacts, owned: readonly string[], cfg: GameConfig = gameConfig): string[] {
  return cfg.titles
    .filter((t) => !owned.includes(t.id))
    .filter((t) => {
      const c = t.condition;
      // Rift titles during quest completion are awarded by services/rift.ts; retrospective checks pass dungeonsCleared.
      if (c.type === "combo") {
        return c.requirements.every((req) => meetsAtomicCondition(req, facts, cfg));
      }
      return meetsAtomicCondition(c, facts, cfg);
    })
    .map((t) => t.id);
}

export interface TitleProgress {
  current: number;
  target: number;
}

/**
 * How far a Challenger is toward a title, for conditions that count up (quests, best streak,
 * stages, level, rank, stats, combo milestones...). Null for one-off time-of-day moments and
 * party titles without a tracked counter. Display only: it never awards anything; newTitles does.
 */
export function titleProgress(
  title: TitleDef,
  facts: Omit<TitleFacts, "lastCompletionHour">,
  cfg: GameConfig = gameConfig,
): TitleProgress | null {
  const c = title.condition;
  const of = (current: number, target: number) => ({ current: Math.max(0, Math.min(current, target)), target });
  switch (c.type) {
    case "questsCompleted":
      return of(facts.questsCompleted, c.min);
    case "streak":
      return of(facts.bestStreak, c.min);
    case "trackStage":
      return of(facts.trackStages[c.track] ?? 0, c.min);
    case "allTracksStage":
      return of(
        Math.min(
          facts.trackStages.push ?? 0,
          facts.trackStages.legs ?? 0,
          facts.trackStages.core ?? 0,
          facts.trackStages.cardio ?? 0,
        ),
        c.min,
      );
    case "best":
      return of(
        Math.max(0, ...facts.bests.filter((b) => b.track === c.track && b.amount >= c.minAmount).map((b) => b.stage)),
        c.minStage,
      );
    case "slippingCompleted":
      return of(facts.slippingCompleted, c.min);
    case "hardRatings":
      return of(facts.hardRatings, c.min);
    case "riftCleared":
      return facts.dungeonsCleared !== undefined ? of(facts.dungeonsCleared, c.min) : null;
    case "level":
      return facts.level !== undefined ? of(facts.level, c.min) : null;
    case "rank":
      return facts.rank !== undefined ? of(RANKS.indexOf(facts.rank), RANKS.indexOf(c.rank)) : null;
    case "stat":
      return facts.stats !== undefined ? of(facts.stats[c.stat], c.min) : null;
    case "combo": {
      const met = c.requirements.filter((req) => meetsAtomicCondition(req, facts, cfg)).length;
      return of(met, c.requirements.length);
    }
    case "completedBeforeHour":
    case "completedFromHour":
      return null;
  }
}

const TRACK_LABELS: Record<Track, string> = {
  push: "Push",
  legs: "Legs",
  core: "Core",
  cardio: "Cardio",
};

const STAT_LABELS: Record<"strength" | "endurance" | "agility" | "vitality", string> = {
  strength: "Strength",
  endurance: "Endurance",
  agility: "Agility",
  vitality: "Vitality",
};

function formatDurationRequirement(seconds: number): string {
  if (seconds >= 120) {
    const mins = Math.round(seconds / 60);
    return `${mins} min`;
  }
  return `${seconds}s`;
}

function formatHour(hour: number): string {
  if (hour === 0) return "12 a.m.";
  if (hour === 12) return "12 p.m.";
  return hour < 12 ? `${hour} a.m.` : `${hour - 12} p.m.`;
}

function formatAtomicRequirement(c: AtomicTitleCondition, cfg: GameConfig): string {
  switch (c.type) {
    case "questsCompleted":
      return c.min === 1 ? "Complete 1 daily quest" : `Complete ${c.min} daily quests`;
    case "streak":
      return `Maintain a ${c.min}-day streak`;
    case "trackStage": {
      const def = stageDef(cfg, c.track, Math.min(c.min, stagesOf(cfg, c.track).length - 1));
      return `Reach ${TRACK_LABELS[c.track]} stage ${c.min} (${def.id.replace(/_/g, " ")})`;
    }
    case "allTracksStage":
      return `Reach stage ${c.min} on all four tracks`;
    case "best": {
      const def = stageDef(cfg, c.track, Math.min(c.minStage, stagesOf(cfg, c.track).length - 1));
      const amt =
        def.unit === "seconds"
          ? formatDurationRequirement(c.minAmount)
          : `${c.minAmount} ${c.minAmount === 1 ? "rep" : "reps"}`;
      return `${TRACK_LABELS[c.track]} stage ${c.minStage}: ${amt} in one set`;
    }
    case "slippingCompleted":
      return c.min === 1
        ? "Return after missing days and complete a comeback quest"
        : `Complete ${c.min} comeback quests after missing days`;
    case "completedBeforeHour":
      return `Finish a quest before ${formatHour(c.hour)} local time`;
    case "completedFromHour":
      return `Finish a quest from ${formatHour(c.hour)} local time`;
    case "hardRatings":
      return `Rate ${c.min} completed exercises as Hard`;
    case "riftCleared":
      return c.min === 1 ? "Clear 1 Rift with your party" : `Clear ${c.min} Rifts with your party`;
    case "level":
      return `Reach Level ${c.min}`;
    case "rank":
      return `Achieve Rank ${c.rank}`;
    case "stat":
      return `Reach ${c.min} ${STAT_LABELS[c.stat]}`;
  }
}

/** Human-readable unlock requirement generated directly from the authoritative title definition. */
export function describeTitleRequirement(title: TitleDef, cfg: GameConfig = gameConfig): string {
  const c = title.condition;
  if (c.type === "combo") {
    return c.requirements.map((req) => formatAtomicRequirement(req, cfg)).join(" · ");
  }
  return `${formatAtomicRequirement(c, cfg)}.`;
}

/** Actionable British-English guidance explaining how to earn a title safely. */
export function describeTitleHowTo(title: TitleDef): string {
  const c = title.condition;
  switch (c.type) {
    case "questsCompleted":
      return "Complete daily quests consistently on your scheduled training days. Rest days are always honoured.";
    case "streak":
      return "Finish at least your minimum daily quest on training days; scheduled rest days keep your streak intact automatically.";
    case "trackStage":
    case "allTracksStage":
      return "Hit your target sets twice at each stage to advance safely one step at a time along the exercise ladder.";
    case "best":
      return "Log a clean single set meeting the target at that stage (or equivalent higher/limitation-adapted stage).";
    case "slippingCompleted":
      return "If life interrupts your schedule, return without worry and complete the shorter recovery quest assigned to you.";
    case "completedBeforeHour":
      return "Complete and log a daily quest before the morning cut-off in your local time zone.";
    case "completedFromHour":
      return "Complete and log a daily quest later in the evening in your local time zone.";
    case "hardRatings":
      return "Rate genuinely challenging exercises as Hard after completing them so the System calibrates safely.";
    case "riftCleared":
      return "Join or create a party and contribute daily quests together to clear the weekly Rift.";
    case "level":
      return "Earn XP steadily from daily quests, stage progressions, streaks, and cleared Rifts.";
    case "rank":
      return "Meet all level, streak, and personal-best milestones for that rank on the Status tab.";
    case "stat":
      return "Build that attribute gradually by finishing sets and progressing along its linked training track.";
    case "combo":
      return "Combine sustained consistency, balanced progression, and safe recovery to fulfil every milestone listed above.";
  }
}
