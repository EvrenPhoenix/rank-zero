/**
 * Level curve. Pure functions, no I/O, mirrored 1:1 by the Kotlin
 * implementation in android/core/domain. Both are tested against
 * shared/test-vectors/level-curve.json.
 *
 * XP needed to go from level L to L+1 = round(base * L^exponent).
 * (base * L^exponent is never exactly x.5 for the integer L we use, so the
 * rounding is identical on every platform.)
 */
export interface LevelCurve {
  base: number;
  exponent: number;
  maxLevel: number;
}

export interface LevelProgress {
  level: number;
  /** XP earned inside the current level. */
  xpIntoLevel: number;
  /** XP needed for the next level; 0 at max level. */
  xpForNextLevel: number;
}

export function xpToNextLevel(level: number, curve: LevelCurve): number {
  if (!Number.isInteger(level) || level < 1) throw new RangeError(`invalid level ${level}`);
  if (level >= curve.maxLevel) return 0;
  return Math.round(curve.base * Math.pow(level, curve.exponent));
}

/** Total XP needed to reach `level` from zero (level 1 = 0 XP). */
export function totalXpToReach(level: number, curve: LevelCurve): number {
  let sum = 0;
  for (let l = 1; l < Math.min(level, curve.maxLevel); l++) sum += xpToNextLevel(l, curve);
  return sum;
}

export function levelForTotalXp(totalXp: number, curve: LevelCurve): LevelProgress {
  if (!Number.isInteger(totalXp) || totalXp < 0) throw new RangeError(`invalid xp ${totalXp}`);
  let level = 1;
  let floor = 0;
  while (level < curve.maxLevel) {
    const next = xpToNextLevel(level, curve);
    if (totalXp < floor + next) break;
    floor += next;
    level++;
  }
  return { level, xpIntoLevel: totalXp - floor, xpForNextLevel: xpToNextLevel(level, curve) };
}
