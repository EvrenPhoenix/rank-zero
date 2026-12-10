import type { StageDef } from "./config";

export const sum = (xs: readonly number[]) => xs.reduce((a, b) => a + b, 0);

/** Spread `total` over `sets` sets as evenly as possible, larger sets first. */
export function distribute(total: number, sets: number): number[] {
  const n = Math.max(1, Math.min(sets, total));
  const base = Math.floor(total / n);
  const rem = total - base * n;
  return Array.from({ length: n }, (_, i) => base + (i < rem ? 1 : 0));
}

export function startAmounts(def: StageDef): number[] {
  return Array.from({ length: def.start.sets }, () => def.start.amount);
}

export function targetAmounts(def: StageDef): number[] {
  return Array.from({ length: def.target.sets }, () => def.target.amount);
}

export const startTotal = (def: StageDef) => def.start.sets * def.start.amount;

export function atTarget(amounts: readonly number[], def: StageDef): boolean {
  return amounts.length >= def.target.sets && amounts.every((a) => a >= def.target.amount);
}

/** Next prescription after a good session: +1 step on the smallest set, or add a set. */
export function increase(amounts: readonly number[], def: StageDef): number[] {
  if (atTarget(amounts, def)) return [...amounts];
  if (amounts.every((a) => a >= def.target.amount)) {
    return distribute(sum(amounts) + def.step, amounts.length + 1);
  }
  const next = [...amounts];
  let i = 0;
  for (let j = 1; j < next.length; j++) if (next[j]! < next[i]!) i = j;
  next[i] = Math.min(def.target.amount, next[i]! + def.step);
  return next;
}

/** Keep the set count, shrink the total to `percent`%, never below the stage start dose. */
export function scaleDown(amounts: readonly number[], def: StageDef, percent: number): number[] {
  const total = Math.max(startTotal(def), Math.floor((sum(amounts) * percent) / 100));
  return total >= sum(amounts) ? [...amounts] : distribute(total, amounts.length);
}

export function minusStep(amounts: readonly number[], def: StageDef): number[] {
  const total = Math.max(startTotal(def), sum(amounts) - def.step);
  return total >= sum(amounts) ? [...amounts] : distribute(total, amounts.length);
}

/** Weighted volume in quarter units: harder stages weigh more, so stages compare fairly. */
export function weightedVolume(amounts: readonly number[], stage: number, weightQuarters: number): number {
  return sum(amounts) * (weightQuarters + stage);
}
