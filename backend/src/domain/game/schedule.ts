import { isoWeekday } from "./dates";
import type { GameConfig } from "./config";

export type DayType = "training" | "light" | "rest";

/**
 * Rest days from the chosen training weekdays: up to maxRestDays (at least
 * minRestDays) of the non-training days, preferring days right after a
 * training day. Remaining non-training days are "light" days (2-minute quest
 * that keeps the streak).
 */
export function restDays(cfg: GameConfig, trainingDays: readonly number[]): number[] {
  const training = new Set(trainingDays);
  const off = [1, 2, 3, 4, 5, 6, 7].filter((d) => !training.has(d));
  const afterTraining = off.filter((d) => training.has(d === 1 ? 7 : d - 1));
  const others = off.filter((d) => !afterTraining.includes(d));
  const wanted = Math.max(cfg.rules.schedule.minRestDays, Math.min(cfg.rules.schedule.maxRestDays, off.length));
  return [...afterTraining, ...others].slice(0, wanted).sort((a, b) => a - b);
}

export function validateTrainingDays(cfg: GameConfig, trainingDays: readonly number[]): void {
  const uniq = new Set(trainingDays);
  if (uniq.size !== trainingDays.length || trainingDays.some((d) => !Number.isInteger(d) || d < 1 || d > 7)) {
    throw new RangeError("training days must be unique weekdays 1..7");
  }
  const { minTrainingDays, maxTrainingDays } = cfg.rules.schedule;
  if (uniq.size < minTrainingDays || uniq.size > maxTrainingDays) {
    throw new RangeError(`choose ${minTrainingDays}-${maxTrainingDays} training days`);
  }
}

export function dayType(cfg: GameConfig, date: string, trainingDays: readonly number[]): DayType {
  const wd = isoWeekday(date);
  if (trainingDays.includes(wd)) return "training";
  return restDays(cfg, trainingDays).includes(wd) ? "rest" : "light";
}
