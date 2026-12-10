import {
  gameConfig,
  highestAllowedStage,
  mobilityDef,
  stageDef,
  TRACKS,
  type GameConfig,
  type StageDef,
  type Track,
} from "./config";
import { addDays, daysBetween } from "./dates";
import { distribute, startAmounts, startTotal, sum, targetAmounts, weightedVolume } from "./dose";
import { dayType } from "./schedule";
import type { DayRecord, PlayerContext, Quest, QuestExercise, TrackState } from "./types";

export interface GenerateInput extends PlayerContext {
  date: string;
  tracks: TrackState[];
  /** Past days (any order). Days without a record count as not done. */
  history: DayRecord[];
  painToday: boolean;
  /** Check-ins reporting pain in the last 7 days, including today. */
  painDaysLast7: number;
  /**
   * The player's current local date. Days on or after it haven't finished yet,
   * so they never count as missed (matters when pre-generating tomorrow's quest).
   */
  asOf?: string;
}

const byDate = (history: DayRecord[]) => new Map(history.map((h) => [h.date, h]));

/**
 * Consecutive missed TRAINING days before `date` (back to the Awakening).
 * Rest days are skipped; light days are optional (skipping one is not "missed"),
 * but doing anything on any day (or a pain check-in) ends the count.
 */
export function missedStreak(cfg: GameConfig, input: GenerateInput): number {
  const records = byDate(input.history);
  let missed = 0;
  for (let i = 1; i <= 60; i++) {
    const d = addDays(input.date, -i);
    if (daysBetween(input.startDate, d) < 0) break;
    if (input.asOf !== undefined && daysBetween(input.asOf, d) >= 0) continue; // still in progress
    const rec = records.get(d);
    if (rec && (rec.completion >= cfg.rules.missedDays.missedBelowPercent || rec.kind === "mobility")) break;
    if (dayType(cfg, d, input.trainingDays) === "training") missed++;
  }
  return missed;
}

function exercise(track: Track | "mobility", def: StageDef, amounts: number[]): QuestExercise {
  return {
    track,
    exerciseId: def.id,
    stage: def.stage,
    unit: def.unit,
    perSide: def.perSide ?? false,
    amounts,
    restS: def.restS,
  };
}

/** Sum of a track's weighted volume over dates [from, to] relative to `date` (inclusive, negative offsets). */
function windowVolume(input: GenerateInput, track: Track, from: number, to: number): number {
  let total = 0;
  for (const h of input.history) {
    const off = daysBetween(input.date, h.date);
    if (off >= from && off <= to) total += h.volume[track] ?? 0;
  }
  return total;
}

/** Weekly cap: today's planned volume + last 6 days <= cap% of the 7 days before that (when that week had any volume). */
function applyWeeklyCap(
  cfg: GameConfig,
  input: GenerateInput,
  track: Track,
  def: StageDef,
  amounts: number[],
): number[] {
  const p = cfg.rules.progression;
  const prev = windowVolume(input, track, -13, -7);
  if (prev <= 0) return amounts;
  const allowed = Math.floor((prev * p.weeklyVolumeCapPercent) / 100) - windowVolume(input, track, -6, -1);
  if (weightedVolume(amounts, def.stage, p.stageWeightQuarters) <= allowed) return amounts;
  const rawAllowed = Math.floor(Math.max(0, allowed) / (p.stageWeightQuarters + def.stage));
  const total = Math.min(sum(amounts), Math.max(rawAllowed, startTotal(def)));
  return distribute(total, amounts.length);
}

/**
 * Today's quest from the Challenger's state. Deterministic and pure; mirrored
 * in Kotlin for offline days. Safety rules enforced here:
 * pain -> gentle mobility only; missed days never add volume (recovery = 70%,
 * slipping = one tiny set); weekly volume cap; limitations respected.
 */
export function generateQuest(input: GenerateInput, cfg: GameConfig = gameConfig): Quest {
  const type = dayType(cfg, input.date, input.trainingDays);
  const base = { date: input.date, dayType: type };

  if (input.painToday) {
    return {
      ...base,
      kind: "mobility",
      messageKey: input.painDaysLast7 >= 3 ? "quest_pain_persistent" : "quest_pain",
      exercises: [
        exercise("mobility", mobilityDef(cfg, "gentle_mobility"), startAmounts(mobilityDef(cfg, "gentle_mobility"))),
      ],
    };
  }

  const missed = missedStreak(cfg, input);
  const stateOf = (t: Track) => input.tracks.find((s) => s.track === t)!;

  if (missed >= cfg.rules.missedDays.slippingAfterMissed) {
    const legs = stateOf("legs");
    const def = stageDef(cfg, "legs", highestAllowedStage(cfg, "legs", legs.stage, input.limitations));
    return {
      ...base,
      kind: "slipping",
      messageKey: "slipping_short_quest",
      exercises: [exercise("legs", def, [def.start.amount])],
    };
  }
  if (type === "rest") return { ...base, kind: "rest", messageKey: "quest_rest", exercises: [] };
  if (type === "light") {
    const def = mobilityDef(cfg, "mobility_flow");
    return {
      ...base,
      kind: "light",
      messageKey: "quest_light",
      exercises: [exercise("mobility", def, startAmounts(def))],
    };
  }

  const recovery = missed === 1;
  const sinceStart = daysBetween(input.startDate, input.date);
  const lastTraining = input.history
    .filter(
      (h) => (h.kind === "normal" || h.kind === "recovery") && h.completion >= cfg.rules.missedDays.missedBelowPercent,
    )
    .map((h) => daysBetween(h.date, input.date))
    .filter((d) => d > 0);
  const longBreak =
    sinceStart >= cfg.rules.missedDays.resetDoseAfterMissed &&
    (lastTraining.length === 0 || Math.min(...lastTraining) > cfg.rules.missedDays.resetDoseAfterMissed);

  const exercises = TRACKS.map((track) => {
    const st = stateOf(track);
    const stage = highestAllowedStage(cfg, track, st.stage, input.limitations);
    const def = stageDef(cfg, track, stage);
    let amounts: number[];
    if (stage !== st.stage)
      amounts = targetAmounts(def); // forced down by a limitation: they've mastered this stage
    else if (longBreak) amounts = startAmounts(def);
    else amounts = [...st.amounts];
    amounts = recovery
      ? scaleDownAllowBelowStart(amounts, cfg.rules.missedDays.recoveryVolumePercent)
      : applyWeeklyCap(cfg, input, track, def, amounts);
    return exercise(track, def, amounts);
  });
  return {
    ...base,
    kind: recovery ? "recovery" : "normal",
    messageKey: recovery ? "quest_recovery" : "quest_normal",
    exercises,
  };
}

/** Recovery quests may go below the stage start dose (min 1 per set). */
function scaleDownAllowBelowStart(amounts: number[], percent: number): number[] {
  return amounts.map((a) => Math.max(1, Math.floor((a * percent) / 100)));
}
