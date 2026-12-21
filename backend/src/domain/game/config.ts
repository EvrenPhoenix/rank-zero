/**
 * Game configuration (shared/game-config/*.json), validated at load.
 * The Kotlin engine in android/core/domain reads the same files' numbers
 * (mirrored constants) and is held equal by shared/test-vectors/game.
 */
import { z } from "zod";
import laddersJson from "../../../../shared/game-config/ladders.json";
import rulesJson from "../../../../shared/game-config/rules.json";
import ranksJson from "../../../../shared/game-config/ranks.json";
import titlesJson from "../../../../shared/game-config/titles.json";
import progressionJson from "../../../../shared/game-config/progression.json";

export const TRACKS = ["push", "legs", "core", "cardio"] as const;
export type Track = (typeof TRACKS)[number];
export const LIMITATIONS = ["wrists", "shoulders", "lower_back", "knees", "ankles", "neck"] as const;
export type Limitation = (typeof LIMITATIONS)[number];
export type Rating = "easy" | "okay" | "hard";
export type Unit = "reps" | "seconds";
export const RANKS = ["F", "E", "D", "C", "B", "A", "S"] as const;
export type Rank = (typeof RANKS)[number];

const dose = z.object({ sets: z.number().int().min(1).max(10), amount: z.number().int().min(1) });
const stageSchema = z.object({
  id: z.string().regex(/^[a-z0-9_]+$/),
  stage: z.number().int().min(0),
  unit: z.enum(["reps", "seconds"]),
  perSide: z.boolean().optional(),
  start: dose,
  target: dose,
  step: z.number().int().min(0),
  restS: z.number().int().min(0),
  avoid: z.array(z.enum(LIMITATIONS)),
});
export type StageDef = z.infer<typeof stageSchema>;

const laddersSchema = z.object({
  version: z.number().int(),
  tracks: z.object({
    push: z.array(stageSchema),
    legs: z.array(stageSchema),
    core: z.array(stageSchema),
    cardio: z.array(stageSchema),
  }),
  mobility: z.array(stageSchema),
});

const rulesSchema = z.object({
  version: z.number().int(),
  schedule: z.object({
    minTrainingDays: z.number().int(),
    maxTrainingDays: z.number().int(),
    maxRestDays: z.number().int(),
    minRestDays: z.number().int(),
  }),
  progression: z.object({
    hitsToAdvance: z.number().int().min(1),
    weeklyVolumeCapPercent: z.number().int().min(100).max(150),
    hardStreakToDeload: z.number().int().min(1),
    deloadPercent: z.number().int().min(50).max(100),
    lowCompletionPercent: z.number().int().min(0).max(100),
    stageWeightQuarters: z.number().int().min(1),
  }),
  missedDays: z.object({
    missedBelowPercent: z.number().int(),
    recoveryVolumePercent: z.number().int().min(10).max(100),
    slippingAfterMissed: z.number().int().min(1),
    resetDoseAfterMissed: z.number().int().min(1),
  }),
  xp: z.object({
    exerciseBase: z.number().int(),
    exercisePerStage: z.number().int(),
    questBonusNormal: z.number().int(),
    questBonusOther: z.number().int(),
    streakBonusPercentPerDay: z.number().int(),
    streakBonusMaxDays: z.number().int(),
  }),
  stats: z.object({
    push: z.string(),
    legs: z.string(),
    core: z.string(),
    cardio: z.string(),
    startBase: z.number().int(),
    startPerStage: z.number().int(),
  }),
});

const bestReq = z.object({ track: z.enum(TRACKS), minStage: z.number().int(), minAmount: z.number().int() });
const ranksSchema = z.object({
  version: z.number().int(),
  ranks: z.array(
    z.object({
      rank: z.enum(RANKS),
      minLevel: z.number().int(),
      bests: z.array(bestReq),
      minBestStreak: z.number().int(),
    }),
  ),
});

export const TITLE_RARITIES = ["common", "uncommon", "rare", "epic", "legendary", "mythic", "unique"] as const;
export type TitleRarity = (typeof TITLE_RARITIES)[number];

export const STATS = ["strength", "endurance", "agility", "vitality"] as const;
export type StatName = (typeof STATS)[number];

const atomicTitleCondition = z.discriminatedUnion("type", [
  z.object({ type: z.literal("questsCompleted"), min: z.number().int().min(1) }),
  z.object({ type: z.literal("streak"), min: z.number().int().min(1) }),
  z.object({ type: z.literal("trackStage"), track: z.enum(TRACKS), min: z.number().int().min(1) }),
  z.object({ type: z.literal("allTracksStage"), min: z.number().int().min(1) }),
  z.object({
    type: z.literal("best"),
    track: z.enum(TRACKS),
    minStage: z.number().int().min(0),
    minAmount: z.number().int().min(1),
  }),
  z.object({ type: z.literal("slippingCompleted"), min: z.number().int().min(1) }),
  z.object({ type: z.literal("completedBeforeHour"), hour: z.number().int().min(0).max(23) }),
  z.object({ type: z.literal("completedFromHour"), hour: z.number().int().min(0).max(23) }),
  z.object({ type: z.literal("hardRatings"), min: z.number().int().min(1) }),
  z.object({ type: z.literal("riftCleared"), min: z.number().int().min(1) }),
  z.object({ type: z.literal("level"), min: z.number().int().min(1) }),
  z.object({ type: z.literal("rank"), rank: z.enum(RANKS) }),
  z.object({ type: z.literal("stat"), stat: z.enum(STATS), min: z.number().int().min(1) }),
]);
export type AtomicTitleCondition = z.infer<typeof atomicTitleCondition>;

const titleCondition = z.discriminatedUnion("type", [
  ...atomicTitleCondition.options,
  z.object({ type: z.literal("combo"), requirements: z.array(atomicTitleCondition).min(2).max(6) }),
]);
export type TitleCondition = z.infer<typeof titleCondition>;

const titlesSchema = z.object({
  version: z.number().int(),
  titles: z.array(
    z.object({
      id: z.string().regex(/^[a-z0-9_]+$/),
      category: z.string(),
      rarity: z.enum(TITLE_RARITIES),
      frame: z
        .string()
        .regex(/^[a-z0-9_]+$/)
        .optional(),
      condition: titleCondition,
    }),
  ),
});
export type TitleDef = z.infer<typeof titlesSchema>["titles"][number];

export interface GameConfig {
  ladders: z.infer<typeof laddersSchema>;
  rules: z.infer<typeof rulesSchema>;
  ranks: z.infer<typeof ranksSchema>["ranks"];
  titles: TitleDef[];
  /** A day keeps the streak at >= this quest completion (0..100), from progression.json. */
  streakMinPercent: number;
}

function validateLadders(l: z.infer<typeof laddersSchema>) {
  for (const track of TRACKS) {
    l.tracks[track].forEach((s, i) => {
      if (s.stage !== i) throw new Error(`ladder ${track}: stage ${s.id} must be ${i}`);
      if (s.target.sets < s.start.sets || s.target.amount < s.start.amount)
        throw new Error(`ladder ${s.id}: target below start`);
      if (s.step < 1) throw new Error(`ladder ${s.id}: step must be >= 1`);
    });
    if (l.tracks[track][0]!.avoid.length > 0) throw new Error(`ladder ${track}: stage 0 must be allowed for everyone`);
  }
}

export function loadGameConfig(raw?: {
  ladders?: unknown;
  rules?: unknown;
  ranks?: unknown;
  titles?: unknown;
  streakMinQuestCompletion?: number;
}): GameConfig {
  const ladders = laddersSchema.parse(raw?.ladders ?? laddersJson);
  validateLadders(ladders);
  return {
    ladders,
    rules: rulesSchema.parse(raw?.rules ?? rulesJson),
    ranks: ranksSchema.parse(raw?.ranks ?? ranksJson).ranks,
    titles: titlesSchema.parse(raw?.titles ?? titlesJson).titles,
    streakMinPercent: Math.round(100 * (raw?.streakMinQuestCompletion ?? progressionJson.streak.minQuestCompletion)),
  };
}

export const gameConfig: GameConfig = loadGameConfig();

export function stagesOf(cfg: GameConfig, track: Track): StageDef[] {
  return cfg.ladders.tracks[track];
}

export function stageDef(cfg: GameConfig, track: Track, stage: number): StageDef {
  const s = cfg.ladders.tracks[track][stage];
  if (!s) throw new RangeError(`no stage ${stage} on ${track}`);
  return s;
}

export function mobilityDef(cfg: GameConfig, id: string): StageDef {
  const s = cfg.ladders.mobility.find((m) => m.id === id);
  if (!s) throw new RangeError(`no mobility exercise ${id}`);
  return s;
}

export function isAllowed(def: StageDef, limitations: readonly Limitation[]): boolean {
  return !def.avoid.some((a) => limitations.includes(a));
}

/** Highest allowed stage <= `stage` (stage 0 is always allowed). */
export function highestAllowedStage(
  cfg: GameConfig,
  track: Track,
  stage: number,
  limitations: readonly Limitation[],
): number {
  for (let s = Math.min(stage, stagesOf(cfg, track).length - 1); s > 0; s--) {
    if (isAllowed(stageDef(cfg, track, s), limitations)) return s;
  }
  return 0;
}
