import { gameConfig, type GameConfig } from "./config";
import { sum } from "./dose";
import type { QuestExercise, QuestKind } from "./types";

/** 0..100: share of the prescription done (each set capped at its prescription). */
export function exerciseCompletion(prescribed: readonly number[], done: readonly number[]): number {
  const total = sum(prescribed);
  if (total === 0) return 100;
  return Math.floor((100 * sum(prescribed.map((a, i) => Math.min(a, done[i] ?? 0)))) / total);
}

export function questCompletion(exercises: readonly QuestExercise[], done: readonly (readonly number[])[]): number {
  if (exercises.length === 0) return 100;
  return Math.floor(sum(exercises.map((e, i) => exerciseCompletion(e.amounts, done[i] ?? []))) / exercises.length);
}

export function streakMultiplierPercent(streak: number, cfg: GameConfig = gameConfig): number {
  const x = cfg.rules.xp;
  return 100 + Math.min(Math.max(0, streak), x.streakBonusMaxDays) * x.streakBonusPercentPerDay;
}

export function exerciseXp(
  stage: number,
  completionPercent: number,
  streak: number,
  cfg: GameConfig = gameConfig,
): number {
  const x = cfg.rules.xp;
  const raw = Math.floor(((x.exerciseBase + x.exercisePerStage * stage) * completionPercent) / 100);
  return Math.floor((raw * streakMultiplierPercent(streak, cfg)) / 100);
}

export function questBonusXp(
  kind: QuestKind,
  completionPercent: number,
  streak: number,
  cfg: GameConfig = gameConfig,
): number {
  if (kind === "rest" || completionPercent < 100) return 0;
  const bonus = kind === "normal" ? cfg.rules.xp.questBonusNormal : cfg.rules.xp.questBonusOther;
  return Math.floor((bonus * streakMultiplierPercent(streak, cfg)) / 100);
}
