/**
 * Golden vectors for the game engine: scenario inputs + the authoritative
 * TypeScript outputs. The Kotlin engine (android/core/domain) must reproduce
 * every case. `--check` fails if the committed vectors are stale.
 * Deterministic: hand-picked scenarios + seeded pseudo-random ones.
 */
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import path from "node:path";
import {
  addDays,
  applySession,
  currentStreak,
  dayType,
  exerciseXp,
  gameConfig as cfg,
  generateQuest,
  LIMITATIONS,
  questBonusXp,
  restDays,
  stagesOf,
  TRACKS,
  type DayRecord,
  type GenerateInput,
  type Limitation,
  type QuestKind,
  type Rating,
  type TrackState,
} from "../src/domain/game";

const outDir = path.join(import.meta.dirname, "../../shared/test-vectors/game");

// mulberry32: tiny seeded PRNG so vectors are reproducible
function rng(seed: number) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
const r = rng(20261210);
const int = (lo: number, hi: number) => lo + Math.floor(r() * (hi - lo + 1));
const pick = <T>(xs: readonly T[]): T => xs[int(0, xs.length - 1)]!;

function randomTrainingDays(): number[] {
  const n = int(2, 6);
  const days = [1, 2, 3, 4, 5, 6, 7].sort(() => r() - 0.5).slice(0, n);
  return days.sort((a, b) => a - b);
}
function randomLimitations(): Limitation[] {
  return LIMITATIONS.filter(() => r() < 0.15);
}
function randomState(track: (typeof TRACKS)[number]): TrackState {
  const stages = stagesOf(cfg, track);
  const def = stages[int(0, stages.length - 1)]!;
  const sets = int(def.start.sets, def.target.sets);
  const amounts = Array.from({ length: sets }, () => int(def.start.amount, def.target.amount));
  amounts.sort((a, b) => b - a);
  return { track, stage: def.stage, amounts, hits: int(0, 1), hardStreak: int(0, 1) };
}
function randomHistory(today: string, startDate: string): DayRecord[] {
  const out: DayRecord[] = [];
  for (let i = 1; i <= 20; i++) {
    const d = addDays(today, -i);
    if (d < startDate || r() < 0.3) continue;
    const kind = pick<QuestKind>(["normal", "normal", "normal", "light", "recovery", "slipping", "mobility"]);
    const volume: DayRecord["volume"] = {};
    if (kind === "normal" || kind === "recovery") for (const t of TRACKS) if (r() < 0.8) volume[t] = int(20, 400);
    out.push({ date: d, kind, completion: pick([0, 10, 40, 74, 75, 90, 100]), volume });
  }
  return out;
}

// ---------------------------------------------------------------- schedule
const schedule = [
  [1, 3, 5],
  [1, 2, 3, 4, 5, 6],
  [6, 7],
  [2, 4],
  [1, 2, 4, 5],
  [3, 4, 5, 6, 7],
].map((trainingDays) => ({
  trainingDays,
  restDays: restDays(cfg, trainingDays),
  week: [0, 1, 2, 3, 4, 5, 6].map((i) => dayType(cfg, addDays("2026-12-07", i), trainingDays)),
}));

// ---------------------------------------------------------------- progression
const progression: unknown[] = [];
for (let i = 0; i < 120; i++) {
  const track = pick(TRACKS);
  const state = randomState(track);
  const prescribed = [...state.amounts];
  const mode = int(0, 3);
  const done = prescribed.map((a) =>
    mode === 0 ? a : mode === 1 ? Math.max(0, a - int(0, a)) : mode === 2 ? a + int(0, 3) : 0,
  );
  const rating = pick<Rating>(["easy", "okay", "hard"]);
  const kind = r() < 0.85 ? "normal" : pick<QuestKind>(["recovery", "slipping", "light", "mobility"]);
  const limitations = randomLimitations();
  const result = { kind, exerciseStage: state.stage, prescribed, done, rating };
  progression.push({ state, result, limitations, expected: applySession(state, result, limitations) });
}
// targeted: at-target twice -> stage up, and the beginner wall push-up path
for (const [track, stage] of [
  ["push", 0],
  ["legs", 4],
  ["core", 1],
  ["cardio", 0],
] as const) {
  const def = stagesOf(cfg, track)[stage]!;
  const amounts = Array.from({ length: def.target.sets }, () => def.target.amount);
  for (const limitations of [[], ["knees"]] as Limitation[][]) {
    const state = { track, stage, amounts, hits: 1, hardStreak: 0 };
    const result = {
      kind: "normal" as const,
      exerciseStage: stage,
      prescribed: amounts,
      done: amounts,
      rating: "okay" as const,
    };
    progression.push({ state, result, limitations, expected: applySession(state, result, limitations) });
  }
}
// AI-adapted exercises (ADR-0013) never change the state: at target, all done + hard, and under 50% done
for (const [track, stage] of [
  ["push", 0],
  ["legs", 2],
] as const) {
  const def = stagesOf(cfg, track)[stage]!;
  const amounts = Array.from({ length: def.target.sets }, () => def.target.amount);
  const state = { track, stage, amounts, hits: 1, hardStreak: 1 };
  for (const [done, rating] of [
    [amounts, "okay"],
    [amounts, "hard"],
    [amounts.map(() => 0), "hard"],
  ] as const) {
    const result = {
      kind: "normal" as const,
      exerciseStage: stage,
      prescribed: amounts,
      done: [...done],
      rating,
      adapted: true,
    };
    progression.push({ state, result, limitations: [], expected: applySession(state, result, []) });
  }
}

// ---------------------------------------------------------------- quests
const quests: unknown[] = [];
const baseDate = "2026-12-21";
for (let i = 0; i < 150; i++) {
  const date = addDays(baseDate, int(0, 13));
  const startDate = addDays(date, -int(0, 40));
  const input: GenerateInput = {
    date,
    startDate,
    trainingDays: randomTrainingDays(),
    limitations: randomLimitations(),
    tracks: TRACKS.map(randomState),
    history: randomHistory(date, startDate),
    painToday: r() < 0.08,
    painDaysLast7: int(0, 4),
  };
  quests.push({ input, expected: generateQuest(input) });
}
// pre-generated "tomorrow" quests: today (asOf) is still in progress
for (let i = 0; i < 40; i++) {
  const asOf = addDays(baseDate, int(0, 13));
  const startDate = addDays(asOf, -int(0, 30));
  const input: GenerateInput = {
    date: addDays(asOf, 1),
    asOf,
    startDate,
    trainingDays: randomTrainingDays(),
    limitations: randomLimitations(),
    tracks: TRACKS.map(randomState),
    history: randomHistory(asOf, startDate),
    painToday: false,
    painDaysLast7: 0,
  };
  quests.push({ input, expected: generateQuest(input) });
}

// ---------------------------------------------------------------- streak
const streak: unknown[] = [];
for (let i = 0; i < 60; i++) {
  const today = addDays(baseDate, int(0, 13));
  const startDate = addDays(today, -int(0, 30));
  const ctx = { trainingDays: randomTrainingDays(), limitations: [], startDate };
  const history = randomHistory(today, startDate);
  if (r() < 0.5) history.push({ date: today, kind: "normal", completion: pick([50, 75, 100]), volume: {} });
  streak.push({ ctx, history, today, expected: currentStreak(ctx, history, today) });
}
// rest days with their stored rest quest (no exercises, completion 0) keep the streak; fixed, no r()
for (const trainingDays of [
  [1, 3, 5],
  [1, 2, 3, 4, 5, 6],
]) {
  const today = addDays(baseDate, 13);
  const ctx = { trainingDays, limitations: [], startDate: addDays(today, -20) };
  const history: DayRecord[] = [];
  for (let i = 14; i >= 1; i--) {
    const date = addDays(today, -i);
    const type = dayType(cfg, date, trainingDays);
    const kind: QuestKind = type === "training" ? "normal" : type;
    history.push({ date, kind, completion: kind === "rest" ? 0 : 100, volume: {} });
  }
  streak.push({ ctx, history, today, expected: currentStreak(ctx, history, today) });
}

// ---------------------------------------------------------------- xp
const xp: unknown[] = [];
for (const stage of [0, 1, 3, 5, 7])
  for (const completion of [0, 33, 50, 99, 100])
    for (const s of [0, 1, 4, 10, 30])
      xp.push({ stage, completion, streak: s, expected: exerciseXp(stage, completion, s) });
const bonus: unknown[] = [];
for (const kind of ["normal", "light", "rest", "recovery", "slipping", "mobility"] as QuestKind[])
  for (const completion of [74, 99, 100])
    for (const s of [0, 3, 12])
      bonus.push({ kind, completion, streak: s, expected: questBonusXp(kind, completion, s) });

const files: Record<string, unknown> = {
  "schedule.json": { cases: schedule },
  "progression.json": { cases: progression },
  "quests.json": { cases: quests },
  "streak.json": { cases: streak },
  "xp.json": { exercise: xp, bonus },
};

const header = {
  $comment: "GENERATED by backend/scripts/generate-game-vectors.ts from the TypeScript engine. Do not edit by hand.",
};
let stale = false;
mkdirSync(outDir, { recursive: true });
for (const [name, body] of Object.entries(files)) {
  const file = path.join(outDir, name);
  const json = JSON.stringify({ ...header, ...(body as object) }, null, 1) + "\n";
  if (process.argv.includes("--check")) {
    let current = "";
    try {
      current = readFileSync(file, "utf8");
    } catch {
      /* missing */
    }
    if (current !== json) {
      console.error(`shared/test-vectors/game/${name} is stale. Run \`npm run vectors\` and review the diff.`);
      stale = true;
    }
  } else writeFileSync(file, json);
}
if (stale) process.exit(1);
console.info(
  process.argv.includes("--check")
    ? "Game vectors are up to date."
    : `Wrote ${Object.keys(files).length} vector files.`,
);
