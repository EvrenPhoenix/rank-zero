import { describe, expect, it } from "vitest";
import vectors from "../../shared/test-vectors/level-curve.json";
import { bundledProgression } from "../src/config/game-config";
import { levelForTotalXp, totalXpToReach, xpToNextLevel } from "../src/domain/leveling";

const curve = vectors.curve;

describe("level curve (shared golden vectors)", () => {
  it("vectors were generated from the shipped config", () => {
    expect(curve).toEqual(bundledProgression.levelCurve);
  });

  it.each(vectors.levels)(
    "level $level needs $xpToNextLevel XP",
    ({ level, xpToNextLevel: next, totalXpToReach: total }) => {
      expect(xpToNextLevel(level, curve)).toBe(next);
      expect(totalXpToReach(level, curve)).toBe(total);
    },
  );

  it.each(vectors.cases)("$totalXp total XP -> level $level", ({ totalXp, level, xpIntoLevel, xpForNextLevel }) => {
    expect(levelForTotalXp(totalXp, curve)).toEqual({ level, xpIntoLevel, xpForNextLevel });
  });

  it("rejects invalid input", () => {
    expect(() => levelForTotalXp(-1, curve)).toThrow(RangeError);
    expect(() => levelForTotalXp(1.5, curve)).toThrow(RangeError);
    expect(() => xpToNextLevel(0, curve)).toThrow(RangeError);
  });
});
