import {
  gameConfig,
  highestAllowedStage,
  stageDef,
  TRACKS,
  type GameConfig,
  type Limitation,
  type Track,
} from "./config";
import { startAmounts } from "./dose";
import type { TrackState } from "./types";

export interface AwakeningInput {
  pushups: number;
  /** Could only do part of a push-up (counts as 0 full ones). */
  pushupsPartial: boolean;
  squats: number;
  coreReps: number;
  cardioMinutes: number;
  cardioMode: "walk" | "jog";
  limitations: Limitation[];
}

export interface Stats {
  strength: number;
  endurance: number;
  agility: number;
  vitality: number;
}

const bucket = (n: number, edges: number[]) => {
  let i = 0;
  while (i < edges.length && n >= edges[i]!) i++;
  return i;
};

function placedStage(track: Track, a: AwakeningInput): number {
  switch (track) {
    case "push": // 0 or partial -> wall push-ups (stage 0). 1-2 -> knee, 3-7 -> slow-lowering, 8-19 -> full, 20+ -> close-hand
      return [0, 3, 4, 5, 6][bucket(a.pushups, [1, 3, 8, 20])]!;
    case "legs":
      return bucket(a.squats, [5, 15, 30, 50]);
    case "core":
      return bucket(a.coreReps, [5, 15, 30]);
    case "cardio":
      return a.cardioMode === "walk"
        ? bucket(a.cardioMinutes, [10, 20])
        : [2, 3, 4][bucket(a.cardioMinutes, [10, 20])]!;
  }
}

const clamp = (v: number, lo: number, hi: number) => Math.max(lo, Math.min(hi, v));

/** Prescription on the placed stage: start dose, scaled to measured ability on the exercise that was tested. */
function placedAmounts(cfg: GameConfig, track: Track, stage: number, a: AwakeningInput): number[] {
  const def = stageDef(cfg, track, stage);
  const amounts = startAmounts(def);
  const tested: Partial<Record<Track, [number, number]>> = {
    push: [5, a.pushups],
    legs: [2, a.squats],
    core: [1, a.coreReps],
  };
  const t = tested[track];
  if (t && t[0] === stage) return amounts.map(() => clamp(Math.floor(t[1] / 2), def.start.amount, def.target.amount));
  if (track === "cardio") {
    const secs = Math.floor((a.cardioMinutes * 60 * 60) / 100 / def.step) * def.step;
    return amounts.map(() => clamp(secs, def.start.amount, def.target.amount));
  }
  return amounts;
}

export function placeAwakening(
  a: AwakeningInput,
  cfg: GameConfig = gameConfig,
): { tracks: TrackState[]; stats: Stats } {
  for (const k of ["pushups", "squats", "coreReps", "cardioMinutes"] as const) {
    if (!Number.isInteger(a[k]) || a[k] < 0 || a[k] > 1000) throw new RangeError(`invalid ${k}`);
  }
  const tracks = TRACKS.map((track): TrackState => {
    const stage = highestAllowedStage(cfg, track, placedStage(track, a), a.limitations);
    return { track, stage, amounts: placedAmounts(cfg, track, stage, a), hits: 0, hardStreak: 0 };
  });
  const s = cfg.rules.stats;
  const statFor = (track: Track) => s.startBase + s.startPerStage * tracks.find((t) => t.track === track)!.stage;
  return {
    tracks,
    stats: {
      strength: statFor("push"),
      agility: statFor("legs"),
      vitality: statFor("core"),
      endurance: statFor("cardio"),
    },
  };
}
