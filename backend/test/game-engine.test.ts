import { describe, expect, it } from "vitest";
import { MAX_SET } from "../src/services/game";
import {
  addDays,
  applySession,
  currentStreak,
  dayType,
  evaluateRank,
  exerciseXp,
  gameConfig as cfg,
  generateQuest,
  isoWeekday,
  LIMITATIONS,
  milestoneAmount,
  milestoneNow,
  newTitles,
  stageDef,
  topStage,
  titleProgress,
  placeAwakening,
  questBonusXp,
  restDays,
  sum,
  type DayRecord,
  type GenerateInput,
  type TrackState,
} from "../src/domain/game";

const awakening = {
  pushups: 0,
  pushupsPartial: true,
  squats: 6,
  coreReps: 3,
  cardioMinutes: 12,
  cardioMode: "walk" as const,
  limitations: [],
};
const MON = "2026-12-07";
const ctx = { trainingDays: [1, 3, 5], limitations: [], startDate: MON };

function state(track: TrackState["track"], stage: number, amounts: number[], hits = 0, hardStreak = 0): TrackState {
  return { track, stage, amounts, hits, hardStreak };
}
const beginnerTracks = () => placeAwakening(awakening).tracks;
function gen(over: Partial<GenerateInput>): ReturnType<typeof generateQuest> {
  return generateQuest({
    ...ctx,
    date: MON,
    tracks: beginnerTracks(),
    history: [],
    painToday: false,
    painDaysLast7: 0,
    ...over,
  });
}
const done = (
  date: string,
  completion = 100,
  kind: DayRecord["kind"] = "normal",
  volume: DayRecord["volume"] = {},
): DayRecord => ({
  date,
  kind,
  completion,
  volume,
});

describe("Awakening placement", () => {
  it("a partial push-up (or zero) starts at wall push-ups with a tiny dose", () => {
    const push = placeAwakening(awakening).tracks.find((t) => t.track === "push")!;
    expect(push).toEqual({ track: "push", stage: 0, amounts: [5, 5], hits: 0, hardStreak: 0 });
    const zero = placeAwakening({ ...awakening, pushupsPartial: false }).tracks.find((t) => t.track === "push")!;
    expect(zero.stage).toBe(0);
  });

  it("places by ability and respects limitations", () => {
    const strong = placeAwakening({
      ...awakening,
      pushups: 25,
      squats: 60,
      coreReps: 40,
      cardioMinutes: 25,
      cardioMode: "jog",
    });
    expect(strong.tracks.map((t) => t.stage)).toEqual([6, 4, 3, 4]);
    const limited = placeAwakening({
      ...awakening,
      pushups: 25,
      squats: 60,
      cardioMinutes: 25,
      cardioMode: "jog",
      limitations: ["wrists", "knees"],
    });
    expect(limited.tracks.map((t) => t.stage)).toEqual([5, 4, 0, 1]);
  });

  it("scales the tested exercise to half the measured max, within the stage range", () => {
    const p = placeAwakening({ ...awakening, pushups: 10 }).tracks[0]!;
    expect(p).toMatchObject({ stage: 5, amounts: [5, 5] });
  });

  it("gives starting stats from placed stages", () => {
    expect(placeAwakening(awakening).stats).toEqual({ strength: 1, agility: 3, vitality: 1, endurance: 3 });
  });
});

describe("schedule", () => {
  it("picks 1-2 rest days after training days; the rest are light days", () => {
    expect(restDays(cfg, [1, 3, 5])).toEqual([2, 4]);
    expect(restDays(cfg, [1, 2, 3, 4, 5, 6])).toEqual([7]);
    expect(isoWeekday(MON)).toBe(1);
    expect([0, 1, 2, 3, 4, 5, 6].map((i) => dayType(cfg, addDays(MON, i), [1, 3, 5]))).toEqual([
      "training",
      "rest",
      "training",
      "rest",
      "training",
      "light",
      "light",
    ]);
  });
});

describe("progression (applySession)", () => {
  const wall = state("push", 0, [5, 5]);
  const run = (
    s: TrackState,
    prescribed: number[],
    d: number[],
    rating: "easy" | "okay" | "hard",
    kind = "normal" as const,
  ) => applySession(s, { kind, exerciseStage: s.stage, prescribed, done: d, rating }, []);

  it("adds one rep to one set after a good session (about 10%)", () => {
    expect(run(wall, [5, 5], [5, 5], "okay").state.amounts).toEqual([6, 5]);
    expect(run(wall, [6, 5], [6, 5], "easy").state.amounts).toEqual([6, 6]);
  });

  it("adds a set once every set reaches the target amount, keeping volume", () => {
    expect(run(state("push", 0, [12, 12]), [12, 12], [12, 12], "okay").state.amounts).toEqual([9, 8, 8]);
  });

  it("moves up one stage only after hitting the target twice in a row", () => {
    const atTarget = state("push", 0, [12, 12, 12]);
    const first = run(atTarget, [12, 12, 12], [12, 12, 12], "okay");
    expect(first).toMatchObject({ stageUp: false, state: { stage: 0, hits: 1 } });
    const second = run(first.state, [12, 12, 12], [12, 12, 12], "easy");
    expect(second).toMatchObject({ stageUp: true, state: { stage: 1, amounts: [5, 5], hits: 0 } });
  });

  it("a hard rating breaks the hit streak and holds; two hard sessions deload", () => {
    const h1 = run(state("push", 0, [10, 10, 10], 1), [10, 10, 10], [10, 10, 10], "hard");
    expect(h1.state).toMatchObject({ amounts: [10, 10, 10], hits: 0, hardStreak: 1 });
    const h2 = run(h1.state, [10, 10, 10], [10, 10, 10], "hard");
    expect(h2.state).toMatchObject({ amounts: [9, 8, 8], hardStreak: 0 });
  });

  it("an unfinished session never progresses; under half drops one step (not below start)", () => {
    expect(run(wall, [6, 6], [6, 3], "okay").state.amounts).toEqual([6, 6]);
    expect(run(wall, [6, 6], [2, 0], "okay").state.amounts).toEqual([6, 5]);
    expect(run(wall, [5, 5], [0, 0], "hard").state.amounts).toEqual([5, 5]);
  });

  it("recovery, slipping, light and mobility quests never progress", () => {
    for (const kind of ["recovery", "slipping", "light", "mobility"] as const) {
      expect(
        applySession(wall, { kind, exerciseStage: 0, prescribed: [5, 5], done: [5, 5], rating: "easy" }, []).state,
      ).toBe(wall);
    }
  });

  it("never moves up into a stage the Challenger's limitations rule out", () => {
    const lunge = state("legs", 4, [12, 12, 12], 1);
    const r = applySession(
      lunge,
      { kind: "normal", exerciseStage: 4, prescribed: [12, 12, 12], done: [12, 12, 12], rating: "easy" },
      ["knees"],
    );
    expect(r).toMatchObject({ stageUp: false, state: { stage: 4, hits: 2 } });
  });
});

describe("quest generation", () => {
  it("training day: all four tracks at the current prescription", () => {
    const q = gen({});
    expect(q.kind).toBe("normal");
    expect(q.exercises.map((e) => [e.exerciseId, e.amounts])).toEqual([
      ["wall_pushup", [5, 5]],
      ["box_squat", [5, 5]],
      ["dead_bug", [5, 5]],
      ["brisk_walk", [600]],
    ]);
  });

  it("rest day has no exercises; light day is two minutes of mobility", () => {
    expect(gen({ date: addDays(MON, 1), history: [done(MON)] })).toMatchObject({ kind: "rest", exercises: [] });
    const light = gen({ date: addDays(MON, 5), history: [done(MON), done(addDays(MON, 2)), done(addDays(MON, 4))] });
    expect(light).toMatchObject({ kind: "light", exercises: [{ exerciseId: "mobility_flow", amounts: [120] }] });
  });

  it("pain stops training: gentle mobility only, and persistent pain points to a professional", () => {
    expect(gen({ painToday: true, painDaysLast7: 1 })).toMatchObject({
      kind: "mobility",
      messageKey: "quest_pain",
      exercises: [{ exerciseId: "gentle_mobility" }],
    });
    expect(gen({ painToday: true, painDaysLast7: 3 }).messageKey).toBe("quest_pain_persistent");
  });

  it("one missed day: a lighter recovery quest, never more volume", () => {
    const tracks = [
      state("push", 0, [10, 10]),
      state("legs", 2, [12, 12]),
      state("core", 0, [6, 6]),
      state("cardio", 1, [900]),
    ];
    const normal = gen({ tracks, date: addDays(MON, 4), history: [done(MON), done(addDays(MON, 2))] });
    const recovery = gen({ tracks, date: addDays(MON, 4), history: [done(MON)] });
    expect(recovery.kind).toBe("recovery");
    expect(recovery.exercises[0]!.amounts).toEqual([7, 7]);
    recovery.exercises.forEach((e, i) => expect(sum(e.amounts)).toBeLessThan(sum(normal.exercises[i]!.amounts)));
  });

  it("two missed days: a 2-minute slipping quest instead of punishment", () => {
    const q = gen({ date: addDays(MON, 4), history: [] });
    expect(q).toMatchObject({ kind: "slipping", messageKey: "slipping_short_quest" });
    expect(q.exercises).toEqual([expect.objectContaining({ track: "legs", amounts: [5] })]);
  });

  it("weekly volume can rise at most 10% over the previous week", () => {
    const legs = state("legs", 2, [20, 20]);
    const tracks = beginnerTracks().map((t) => (t.track === "legs" ? legs : t));
    const date = "2026-12-21"; // Monday, third week
    const w = (d: number) => (2 + 4) * d; // weighted volume for stage 2
    const history = [
      done("2026-12-07", 100, "normal", { legs: w(30) }),
      done("2026-12-09", 100, "normal", { legs: w(30) }),
      done("2026-12-11", 100, "normal", { legs: w(30) }),
      done("2026-12-14", 100, "normal", { legs: w(32) }),
      done("2026-12-16", 100, "normal", { legs: w(32) }),
      done("2026-12-18", 100, "normal", { legs: w(32) }),
    ];
    // rolling windows before Dec 21: previous 7 days (Dec 8-14) = 30+30+32 = 92 reps -> cap 101;
    // the last 6 days (Dec 15-20) already hold 64 -> today <= 37 reps (not the 40 the state asks for)
    const q = generateQuest({
      ...ctx,
      startDate: "2026-12-07",
      date,
      tracks,
      history,
      painToday: false,
      painDaysLast7: 0,
    });
    expect(q.exercises[1]!.amounts).toEqual([19, 18]);
    expect(64 + 37).toBeLessThanOrEqual(Math.floor(92 * 1.1));
  });

  it("after a long break, prescriptions restart at the stage's start dose", () => {
    const tracks = [
      state("push", 3, [12, 12, 12]),
      state("legs", 2, [20, 20, 20]),
      state("core", 1, [15, 15]),
      state("cardio", 1, [1500]),
    ];
    const q = gen({
      tracks,
      startDate: "2026-11-01",
      date: "2026-12-07",
      history: [done("2026-11-20"), done("2026-12-06", 100, "slipping")],
    });
    expect(q.kind).toBe("normal");
    expect(q.exercises.map((e) => e.amounts)).toEqual([[4, 4], [8, 8], [8, 8], [600]]);
  });

  it("a new limitation drops to the highest allowed stage at its target dose", () => {
    const tracks = beginnerTracks().map((t) => (t.track === "legs" ? state("legs", 5, [6, 6]) : t));
    const q = gen({ tracks, limitations: ["knees"] });
    expect(q.exercises[1]).toMatchObject({ exerciseId: "reverse_lunge", amounts: [12, 12, 12] });
  });
});

describe("streak", () => {
  it("counts kept days; scheduled rest days and pain days keep it alive", () => {
    const history = [done(MON), done(addDays(MON, 2)), done(addDays(MON, 3), 0, "mobility")];
    expect(currentStreak(ctx, history, addDays(MON, 3))).toBe(4); // Mon, Tue(rest), Wed, Thu(pain)
  });
  it("needs 75% of the quest; nothing before the Awakening counts", () => {
    expect(currentStreak(ctx, [done(MON, 74)], MON)).toBe(0);
    expect(currentStreak(ctx, [done(MON, 75)], MON)).toBe(1);
    expect(currentStreak({ ...ctx, startDate: addDays(MON, 1) }, [], addDays(MON, 1))).toBe(1); // Tue is a rest day
  });
  it("a stored rest quest (no exercises, completion 0) keeps it like a rest day without one", () => {
    const history = [done(MON), done(addDays(MON, 1), 0, "rest"), done(addDays(MON, 2))];
    expect(currentStreak(ctx, history, addDays(MON, 2))).toBe(3); // Mon, Tue(rest quest), Wed
    expect(currentStreak(ctx, [done(addDays(MON, 1), 0, "rest")], addDays(MON, 1))).toBe(1); // Mon was missed; today's rest counts
  });
});

describe("XP", () => {
  it("per exercise by stage and completion, with a capped streak bonus", () => {
    expect(exerciseXp(0, 100, 0)).toBe(20);
    expect(exerciseXp(5, 100, 0)).toBe(45);
    expect(exerciseXp(0, 50, 0)).toBe(10);
    expect(exerciseXp(0, 100, 10)).toBe(30);
    expect(exerciseXp(0, 100, 50)).toBe(30);
  });
  it("quest bonus only for a complete quest", () => {
    expect(questBonusXp("normal", 100, 0)).toBe(30);
    expect(questBonusXp("light", 100, 0)).toBe(10);
    expect(questBonusXp("normal", 99, 0)).toBe(0);
    expect(questBonusXp("rest", 100, 0)).toBe(0);
  });
});

describe("ranks and titles", () => {
  it("everyone starts at F; E comes at Level 2", () => {
    expect(evaluateRank({ level: 1, bests: [], bestStreak: 0, currentRank: "F" })).toBe("F");
    expect(evaluateRank({ level: 2, bests: [], bestStreak: 0, currentRank: "F" })).toBe("E");
    // Players who were E at Level 1 before F existed keep E.
    expect(evaluateRank({ level: 1, bests: [], bestStreak: 0, currentRank: "E" })).toBe("E");
  });
  it("rank D needs the first full push-up, not just XP; ranks never drop", () => {
    expect(evaluateRank({ level: 30, bests: [], bestStreak: 0, currentRank: "E" })).toBe("E");
    expect(
      evaluateRank({ level: 3, bests: [{ track: "push", stage: 5, amount: 1 }], bestStreak: 0, currentRank: "E" }),
    ).toBe("D");
    expect(evaluateRank({ level: 1, bests: [], bestStreak: 0, currentRank: "C" })).toBe("C");
  });
  it("a milestone counts past its stage: the same amount in the same unit, else the same share of the target", () => {
    const plank = { track: "core" as const, minStage: 3, minAmount: 120 }; // rank A: Plank 2:00
    expect(milestoneAmount(plank, 2, [])).toBeNull(); // before its stage: no
    expect(milestoneAmount(plank, 3, [])).toBe(120);
    expect(milestoneAmount(plank, 4, [])).toBe(30); // sit-ups: twice the 15 target
    expect(milestoneAmount(plank, 5, [])).toBe(60); // hollow hold: twice the 30 s target
    expect(milestoneAmount(plank, 6, [])).toBe(24); // V-ups: twice the 12 target
    const fullPushups = { track: "push" as const, minStage: 5, minAmount: 25 }; // rank B: 25 of a 12 target
    expect(milestoneAmount(fullPushups, 6, [])).toBe(21); // diamond: the same share of a 10 target
    const easyJog = { track: "cardio" as const, minStage: 3, minAmount: 2700 }; // rank A: 45 min
    expect(milestoneAmount(easyJog, 4, [])).toBe(2700); // a harder run: the same 45 min, not 67
    // Rank A once past planks: the old rule compared 60 s of hollow hold with 120 s of plank.
    const a = {
      level: 35,
      bestStreak: 30,
      currentRank: "B" as const,
      bests: [
        { track: "push" as const, stage: 6, amount: 15 },
        { track: "legs" as const, stage: 5, amount: 10 },
        { track: "core" as const, stage: 5, amount: 60 },
        { track: "cardio" as const, stage: 4, amount: 2700 },
      ],
    };
    expect(evaluateRank(a)).toBe("A");
    expect(evaluateRank({ ...a, bests: a.bests.map((b) => (b.track === "core" ? { ...b, amount: 59 } : b)) })).toBe(
      "B",
    );
  });
  it("when limitations stop the ladder before a milestone, its last allowed stage counts", () => {
    const jog = { track: "cardio" as const, minStage: 3, minAmount: 1200 }; // rank C: Easy jog 20:00
    expect(topStage(cfg, "cardio", ["knees"])).toBe(1); // brisk walk
    expect(milestoneAmount(jog, 1, ["knees"])).toBe(1500); // 1x the brisk walk's 25 min target
    expect(milestoneAmount(jog, 0, ["knees"])).toBeNull(); // only the last stage they reach
    expect(milestoneAmount(jog, 1, [])).toBeNull(); // without limitations, the jog it is
    const c = {
      level: 10,
      bestStreak: 0,
      currentRank: "D" as const,
      bests: [
        { track: "push" as const, stage: 5, amount: 10 },
        { track: "cardio" as const, stage: 1, amount: 1500 },
      ],
    };
    expect(evaluateRank({ ...c, limitations: ["knees"] })).toBe("C");
    expect(evaluateRank(c)).toBe("D");
  });
  it("every rank and title milestone can be met on the last stage any limitations allow, within one set", () => {
    const milestones = [
      ...cfg.ranks.flatMap((r) => r.bests),
      ...cfg.titles.flatMap((t) => (t.condition.type === "best" ? [t.condition] : [])),
    ];
    for (let mask = 0; mask < 1 << LIMITATIONS.length; mask++) {
      const limitations = LIMITATIONS.filter((_, i) => mask & (1 << i));
      for (const m of milestones) {
        // the last stage they reach, and on the way there every stage from the milestone's own
        const top = topStage(cfg, m.track, limitations);
        for (let stage = Math.min(m.minStage, top); stage <= top; stage++) {
          const def = stageDef(cfg, m.track, stage);
          const need = milestoneAmount(m, stage, limitations);
          const what = `${m.track} ${m.minStage}/${m.minAmount} on stage ${stage} with ${limitations.join("+")}`;
          expect(need, what).not.toBeNull();
          expect(need!, what).toBeLessThanOrEqual(Math.min(3 * def.target.amount, MAX_SET[def.unit]));
        }
      }
    }
  });
  it("shows the milestone as the Challenger meets it or works toward it now", () => {
    const plank = { track: "core" as const, minStage: 3, minAmount: 120 };
    expect(milestoneNow(plank, { stage: 1, bests: [], limitations: [] })).toEqual({ stage: 3, amount: 120 });
    expect(milestoneNow(plank, { stage: 6, bests: [], limitations: [] })).toEqual({ stage: 6, amount: 24 });
    // a later stage that limitations rule out trains on the last allowed one
    expect(milestoneNow(plank, { stage: 6, bests: [], limitations: ["lower_back"] })).toEqual({
      stage: 3,
      amount: 120,
    });
    const jog = { track: "cardio" as const, minStage: 3, minAmount: 1200 };
    expect(milestoneNow(jog, { stage: 0, bests: [], limitations: ["ankles"] })).toEqual({ stage: 1, amount: 1500 });
    const met = [{ track: "push" as const, stage: 5, amount: 25 }];
    const full = { track: "push" as const, minStage: 5, minAmount: 25 };
    expect(milestoneNow(full, { stage: 6, bests: met, limitations: [] })).toEqual({ stage: 5, amount: 25 });
    expect(milestoneNow(full, { stage: 6, bests: [], limitations: [] })).toEqual({ stage: 6, amount: 21 });
  });
  it("awards titles once", () => {
    const facts = {
      questsCompleted: 1,
      bestStreak: 3,
      trackStages: { push: 1, legs: 0, core: 0, cardio: 0 },
      bests: [],
      slippingCompleted: 0,
      hardRatings: 0,
      lastCompletionHour: 6,
    };
    expect(newTitles(facts, [])).toEqual(["first_step", "spark_3", "wall_breaker", "dawn_patrol"]);
    expect(newTitles(facts, ["first_step", "spark_3", "wall_breaker", "dawn_patrol"])).toEqual([]);
  });
  it("reports progress toward titles that count up, capped at the target", () => {
    const facts = {
      questsCompleted: 4,
      bestStreak: 9,
      trackStages: { push: 2, legs: 0, core: 0, cardio: 0 },
      bests: [
        { track: "push" as const, stage: 3, amount: 4 },
        { track: "push" as const, stage: 4, amount: 0 },
      ],
      slippingCompleted: 0,
      hardRatings: 2,
    };
    const byId = (id: string) =>
      titleProgress(
        cfg.titles.find((t) => t.id === id)!,
        facts,
      );
    expect(byId("ten_quests")).toEqual({ current: 4, target: 10 });
    expect(byId("week_warden")).toEqual({ current: 7, target: 7 });
    expect(byId("iron_habit")).toEqual({ current: 9, target: 30 });
    expect(byId("floor_is_mine")).toEqual({ current: 3, target: 5 }); // stage 4 had no full rep
    expect(byId("honest_effort")).toEqual({ current: 2, target: 10 });
    expect(byId("dawn_patrol")).toBeNull();
    expect(byId("rift_sealer")).toBeNull();
  });
  it("supports 60+ unique titles with level, rank, allTracksStage, stat, and combo conditions", () => {
    expect(cfg.titles.length).toBeGreaterThanOrEqual(60);
    const ids = new Set(cfg.titles.map((t) => t.id));
    expect(ids.size).toBe(cfg.titles.length);
    const frames = new Set(cfg.titles.map((t) => t.frame ?? t.id));
    expect(frames.size).toBe(cfg.titles.length);

    const facts = {
      questsCompleted: 55,
      bestStreak: 32,
      trackStages: { push: 6, legs: 5, core: 5, cardio: 5 },
      bests: [],
      slippingCompleted: 2,
      hardRatings: 12,
      level: 25,
      rank: "C" as const,
      dungeonsCleared: 3,
      stats: { strength: 42, endurance: 30, agility: 20, vitality: 20 },
    };
    const earned = newTitles(facts, []);
    expect(earned).toContain("awakening");
    expect(earned).toContain("the_outlier");
    expect(earned).toContain("vanguard");
    expect(earned).toContain("ascendant");
    expect(earned).toContain("veteran");
    expect(earned).toContain("the_faithful");
    expect(earned).toContain("beyond_limits");
    expect(earned).not.toContain("apex");
    expect(earned).not.toContain("absolute");
    expect(
      titleProgress(
        cfg.titles.find((t) => t.id === "absolute")!,
        facts,
      ),
    ).toEqual({ current: 0, target: 4 });
  });
});

describe("missed days", () => {
  it("skipping optional light days is not 'missed'; skipping training days is", () => {
    const fri = addDays(MON, 4);
    const nextMon = addDays(MON, 7);
    // trained Mon/Wed/Fri, skipped the Sat/Sun light days -> normal quest on Monday
    expect(gen({ date: nextMon, history: [done(MON), done(addDays(MON, 2)), done(fri)] }).kind).toBe("normal");
    // skipped Fri training -> recovery on Monday
    expect(gen({ date: nextMon, history: [done(MON), done(addDays(MON, 2))] }).kind).toBe("recovery");
    // a light day done after a missed Friday ends the missed count
    expect(
      gen({ date: nextMon, history: [done(MON), done(addDays(MON, 2)), done(addDays(MON, 5), 100, "light")] }).kind,
    ).toBe("normal");
  });
});

describe("pre-generated quests", () => {
  it("a day still in progress is never 'missed' when building tomorrow's quest", () => {
    // Mon done, Wed = today (not done yet), generating Fri in advance
    const history = [done(MON)];
    const wed = addDays(MON, 2);
    const fri = addDays(MON, 4);
    expect(gen({ date: fri, history }).kind).toBe("recovery"); // without asOf, Wed looks missed
    expect(gen({ date: fri, history, asOf: wed }).kind).toBe("normal");
    // once Wed is truly over and missed, Friday's quest is a recovery quest
    expect(gen({ date: fri, history, asOf: fri }).kind).toBe("recovery");
  });
});
