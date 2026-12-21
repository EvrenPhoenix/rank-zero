import { describe, expect, it } from "vitest";
import { dailyCleanup, PURGE_AFTER_MS, SYNC_RECEIPT_MS } from "../src/jobs/cleanup";
import { awakenedUser, call, env, signIn, todayUtc } from "./helpers";
import { localDate } from "../src/lib/time";
import { addDays, dayType, gameConfig } from "../src/domain/game";
import { EXPORT_TABLES, NOT_EXPORTED } from "../src/routes/me";

type Quest = {
  id: string;
  date: string;
  kind: string;
  checkedIn: boolean;
  checkin: {
    energy: number | null;
    soreness: number | null;
    sleep: number | null;
    pain: boolean;
    painArea: string | null;
  } | null;
  exercises: { position: number; exerciseId: string; track: string; amounts: number[]; finalized: boolean }[];
};
let opCounter = 0;
const opId = () => `op-${Date.now()}-${opCounter++}-${crypto.randomUUID().slice(0, 6)}`;

/** Ops that complete every set of every exercise exactly as prescribed, then rate it. */
function completeOps(q: Quest, rating = "okay", scale = 1) {
  return q.exercises.flatMap((e) => [
    ...e.amounts.map((a, i) => ({
      opId: opId(),
      type: "set_done",
      date: q.date,
      position: e.position,
      setIndex: i,
      amount: Math.round(a * scale),
    })),
    { opId: opId(), type: "exercise_rated", date: q.date, position: e.position, rating },
  ]);
}

describe("onboarding", () => {
  it("validates the profile: name rules, locked username, 13+ only, unique names", async () => {
    const t = await signIn();
    const put = (body: object) => call("/v1/me/profile", { method: "PUT", token: t.accessToken, body });
    expect((await put({ username: "a", avatarId: "a01", birthYear: 1990 })).status).toBe(400);
    expect((await put({ username: "bad_name", avatarId: "a01", birthYear: 1990 })).status).toBe(400);
    expect((await put({ username: "SystemAdmin", avatarId: "a01", birthYear: 1990 })).status).toBe(400);
    expect(
      (await put({ username: t.username, avatarId: "a01", birthYear: new Date().getUTCFullYear() - 10 })).status,
    ).toBe(403);
    expect((await put({ username: t.username, avatarId: "zz9", birthYear: 1990 })).status).toBe(400);
    // Changing username via PUT /v1/me/profile is blocked; must use /v1/me/username with reauth
    expect((await put({ username: "OtherValid", avatarId: "a02", birthYear: 1990 })).status).toBe(400);
    expect((await put({ username: t.username, avatarId: "a02", birthYear: 1990 })).status).toBe(200);
    const other = await signIn();
    expect((await call("/v1/auth/register/start", { body: { username: t.username.toUpperCase() } })).status).toBe(409);
    // Also locked on /v1/me/profile for other users
    expect(
      (
        await call("/v1/me/profile", {
          method: "PUT",
          token: other.accessToken,
          body: { username: other.username, avatarId: "a01", birthYear: 1990 },
        })
      ).status,
    ).toBe(200);
  });

  it("settings need 2-6 training days, a real timezone and health-data consent", async () => {
    const t = await signIn();
    const put = (body: object) =>
      call("/v1/me/settings", {
        method: "PUT",
        token: t.accessToken,
        body: { goals: [], limitations: [], timezone: "UTC", healthConsent: true, ...body },
      });
    expect((await put({ trainingDays: [1] })).status).toBe(400);
    expect((await put({ trainingDays: [1, 2, 3, 4, 5, 6, 7] })).status).toBe(400);
    expect((await put({ trainingDays: [1, 3], timezone: "Mars/Olympus" })).status).toBe(400);
    expect((await put({ trainingDays: [1, 3], healthConsent: false })).status).toBe(400);
    expect((await put({ trainingDays: [1, 3], goals: ["lose_weight"] })).status).toBe(400); // no weight goals exist
    const ok = await put({ trainingDays: [5, 1, 3], limitations: ["knees"] });
    expect(ok.body).toMatchObject({ trainingDays: [1, 3, 5], restDays: [2, 4] });
  });

  it("the Awakening places a partial push-up at wall push-ups, Rank F", async () => {
    const u = await awakenedUser({ pushups: 0, pushupsPartial: true });
    expect(u.awakening.rank).toBe("F");
    expect(u.awakening.tracks[0]).toMatchObject({
      track: "push",
      stage: 0,
      exerciseId: "wall_pushup",
      amounts: [5, 5],
    });
    const me = await call("/v1/me", { token: u.accessToken });
    expect(me.body).toMatchObject({
      awakened: true,
      settings: { startDate: todayUtc() },
      status: { level: 1, xp: 0, rank: "F", streak: 0 },
    });
  });

  it("the Awakening respects limitations", async () => {
    const u = await awakenedUser({ squats: 80, cardioMinutes: 30, cardioMode: "jog" }, { limitations: ["knees"] });
    expect(u.awakening.tracks.map((t: { exerciseId: string }) => t.exerciseId)).toEqual([
      "wall_pushup",
      "reverse_lunge",
      "dead_bug",
      "brisk_walk",
    ]);
  });
});

describe("daily quests", () => {
  it("serves today's and tomorrow's quests (pre-cache for offline)", async () => {
    const u = await awakenedUser();
    const r = await call("/v1/quests", { token: u.accessToken });
    expect(r.status).toBe(200);
    expect(r.body!.quests).toHaveLength(2);
    const [today] = r.body!.quests as Quest[];
    expect(today!.date).toBe(todayUtc());
    expect(today!.kind).toBe("normal");
    expect(today!.exercises.map((e) => e.exerciseId)).toEqual(["wall_pushup", "box_squat", "dead_bug", "brisk_walk"]);
  });

  it("completing the first quest gives XP, stats, a streak and the First Step title", async () => {
    const u = await awakenedUser();
    const today = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
    const r = await call("/v1/sync", { token: u.accessToken, body: { ops: completeOps(today) } });
    expect(r.status).toBe(200);
    expect(r.body!.skipped).toEqual([]);
    const types = (r.body!.events as { type: string }[]).map((e) => e.type);
    expect(types).toContain("quest_completed");
    expect(r.body!.events).toContainEqual(expect.objectContaining({ type: "title_unlocked", titleId: "first_step" }));
    // 4 exercises x 20 XP + 30 bonus (stages 0/1/0/1 -> 20+25+20+25 = 90) + 30
    expect(r.body!.status).toMatchObject({
      xp: 120,
      streak: 1,
      questsCompleted: 1,
      stats: { strength: 2, agility: 4, vitality: 2, endurance: 4 },
    });
    // progression: wall push-ups [5,5] -> [6,5] next time
    expect(r.body!.status.tracks[0].amounts).toEqual([6, 5]);
  });

  it("replaying the same ops changes nothing, and brings back the reply the phone never got", async () => {
    const u = await awakenedUser();
    const today = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
    const ops = completeOps(today);
    const first = await call("/v1/sync", { token: u.accessToken, body: { ops } });
    expect(first.body!.events.map((e: { type: string }) => e.type)).toContain("quest_completed");
    const again = await call("/v1/sync", { token: u.accessToken, body: { ops } });
    expect(again.body!.applied).toEqual(ops.map((o) => o.opId));
    expect(again.body!.events).toEqual(first.body!.events); // celebrations are not lost with the reply
    expect(again.body!.status.xp).toBe(first.body!.status.xp); // and nothing counts twice
    expect(again.body!.quests).toEqual(first.body!.quests);
  });

  it("sync receipts go after 30 days", async () => {
    const u = await awakenedUser();
    const today = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
    await call("/v1/sync", { token: u.accessToken, body: { ops: completeOps(today) } });
    const me = (await call("/v1/me", { token: u.accessToken })).body!;
    const receipts = () =>
      env.DB.prepare("SELECT COUNT(*) AS n FROM sync_ops WHERE user_id = ?").bind(me.userId).first<{ n: number }>();
    await dailyCleanup(env, Date.now() + SYNC_RECEIPT_MS - 60_000);
    expect((await receipts())!.n).toBeGreaterThan(0);
    await dailyCleanup(env, Date.now() + SYNC_RECEIPT_MS + 1000);
    expect((await receipts())!.n).toBe(0);
  });

  it("reporting pain before starting turns the day into gentle mobility, with no progression", async () => {
    const u = await awakenedUser();
    const before = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
    expect(before.checkedIn).toBe(false);
    expect(before.checkin).toBeNull();
    const r = await call("/v1/sync", {
      token: u.accessToken,
      body: { ops: [{ opId: opId(), type: "checkin", date: todayUtc(), pain: true, painArea: "knee", energy: 2 }] },
    });
    const today = (r.body!.quests as Quest[]).find((q) => q.date === todayUtc())!;
    expect(today.kind).toBe("mobility");
    expect(today.checkedIn).toBe(true);
    // The saved answers come back, so "Update" on the phone starts from them.
    expect(today.checkin).toEqual({ energy: 2, soreness: null, sleep: null, pain: true, painArea: "knee" });
    expect(today.exercises.map((e) => e.exerciseId)).toEqual(["gentle_mobility"]);
    const done = await call("/v1/sync", { token: u.accessToken, body: { ops: completeOps(today, "easy") } });
    expect(done.body!.status.tracks[0].amounts).toEqual([5, 5]);
    expect(done.body!.status.streak).toBe(1);
  });

  it("a pain check-in saved offline still turns its day into gentle mobility when it arrives days later", async () => {
    const u = await awakenedUser();
    const me = (await call("/v1/me", { token: u.accessToken })).body!;
    const today = todayUtc();
    const setStart = (date: string) =>
      env.DB.prepare("UPDATE player_settings SET start_date = ? WHERE user_id = ?").bind(date, me.userId).run();
    await setStart(addDays(today, -10));
    const day = addDays(today, -3);
    const checkin = (date: string, pain: boolean) => ({ opId: opId(), type: "checkin", date, pain, energy: 3 });
    // The server already holds that day's quest, untouched.
    const first = await call("/v1/sync", { token: u.accessToken, body: { ops: [checkin(day, false)] } });
    expect(first.body!.skipped).toEqual([]);
    expect((first.body!.quests as Quest[]).find((q) => q.date === day)!.kind).not.toBe("mobility");
    // Days later the phone sends what it saved offline: pain, then the gentle movement it showed instead.
    const pain = checkin(day, true);
    const r = await call("/v1/sync", { token: u.accessToken, body: { ops: [pain] } });
    expect(r.body!.applied).toEqual([pain.opId]);
    const quest = (r.body!.quests as Quest[]).find((q) => q.date === day)!;
    expect(quest.kind).toBe("mobility");
    expect(quest.checkin).toMatchObject({ pain: true });
    const done = await call("/v1/sync", { token: u.accessToken, body: { ops: completeOps(quest, "easy") } });
    expect(done.body!.skipped).toEqual([]);
    expect((done.body!.quests as Quest[]).find((q) => q.date === day)!.exercises[0]!.finalized).toBe(true);
    // Older than a week, or before the Awakening: skipped with a reason.
    await setStart(addDays(today, -2));
    const tooOld = checkin(addDays(today, -8), true);
    const beforeStart = checkin(addDays(today, -4), true);
    const skipped = await call("/v1/sync", { token: u.accessToken, body: { ops: [tooOld, beforeStart] } });
    expect(skipped.body!.skipped).toEqual([
      { opId: tooOld.opId, reason: "Check-ins are kept from 7 days ago to tomorrow." },
      { opId: beforeStart.opId, reason: "That day is before your Awakening." },
    ]);
  });

  it("sets go to the quest the phone showed, even when the server would build that day anew", async () => {
    // A day trained offline and synced since moved the push track on: the server would build today anew.
    const moveOn = async (token: string, q: Quest) => {
      const me = (await call("/v1/me", { token })).body!;
      await env.DB.batch([
        env.DB.prepare("UPDATE track_progress SET amounts_json = ? WHERE user_id = ? AND track = 'push'").bind(
          JSON.stringify(q.exercises[0]!.amounts.map((a) => a + 1)),
          me.userId,
        ),
        env.DB.prepare("UPDATE player_stats SET state_version = state_version + 1 WHERE user_id = ?").bind(me.userId),
      ]);
    };
    const firstSet = (q: Quest, questId?: string) => ({
      opId: opId(),
      type: "set_done",
      date: q.date,
      ...(questId ? { questId } : {}),
      position: q.exercises[0]!.position,
      setIndex: 0,
      amount: q.exercises[0]!.amounts[0],
    });
    const todayOf = (body: Record<string, unknown>, date: string) =>
      (body.quests as Quest[]).find((q) => q.date === date)!;

    const u = await awakenedUser();
    const shown = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
    await moveOn(u.accessToken, shown);
    const r = await call("/v1/sync", { token: u.accessToken, body: { ops: [firstSet(shown, shown.id)] } });
    expect(todayOf(r.body!, shown.date).id).toBe(shown.id);
    expect(todayOf(r.body!, shown.date).exercises[0]!.amounts).toEqual(shown.exercises[0]!.amounts);
    // The track counters come with the status, so the phone can move its tracks on offline the same way.
    expect(r.body!.status.tracks[0]).toMatchObject({ track: "push", hits: 0, hardStreak: 0 });

    // Without the id (an older app), an untouched quest is still built anew first.
    const old = await awakenedUser();
    const before = ((await call("/v1/quests", { token: old.accessToken })).body!.quests as Quest[])[0]!;
    await moveOn(old.accessToken, before);
    const o = await call("/v1/sync", { token: old.accessToken, body: { ops: [firstSet(before)] } });
    expect(todayOf(o.body!, before.date).id).not.toBe(before.id);
    expect(todayOf(o.body!, before.date).exercises[0]!.amounts).toEqual(before.exercises[0]!.amounts.map((a) => a + 1));
  });

  it("an action the server can't read is skipped, and the rest of the batch still applies", async () => {
    const u = await awakenedUser();
    const q = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
    const [first, ...rest] = completeOps(q);
    // Out of range (a 2.5-hour set), and a kind of action from a newer app.
    const tooLong = { opId: opId(), type: "set_done", date: q.date, position: 0, setIndex: 0, amount: 9000 };
    const newer = { opId: opId(), type: "photo_added", date: q.date };
    const r = await call("/v1/sync", { token: u.accessToken, body: { ops: [first, tooLong, newer, ...rest] } });
    expect(r.status).toBe(200);
    expect(r.body!.skipped).toEqual([
      { opId: tooLong.opId, reason: "The server can't read this action." },
      { opId: newer.opId, reason: "The server can't read this action." },
    ]);
    expect(r.body!.applied).toEqual([first!, ...rest].map((o) => o.opId));
  });

  it("implausible numbers are capped and flagged (no XP farming)", async () => {
    const u = await awakenedUser();
    const today = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
    const r = await call("/v1/sync", { token: u.accessToken, body: { ops: completeOps(today, "okay", 10) } });
    expect(r.body!.status.xp).toBe(120); // same as an honest full quest
    const flagged = await env.DB.prepare("SELECT COUNT(*) AS n FROM quest_exercises WHERE flagged = 1").first<{
      n: number;
    }>();
    expect(flagged!.n).toBeGreaterThan(0);
  });

  it("titles can only be equipped once unlocked", async () => {
    const u = await awakenedUser();
    expect(
      (await call("/v1/me/title", { method: "PUT", token: u.accessToken, body: { titleId: "first_step" } })).status,
    ).toBe(403);
    const today = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
    await call("/v1/sync", { token: u.accessToken, body: { ops: completeOps(today) } });
    expect(
      (await call("/v1/me/title", { method: "PUT", token: u.accessToken, body: { titleId: "first_step" } })).body,
    ).toEqual({ equippedTitleId: "first_step" });
    const titles = await call("/v1/titles", { token: u.accessToken });
    expect(titles.body!.titles).toContainEqual(
      expect.objectContaining({ id: "first_step", unlocked: true, progress: null }),
    );
    // Locked titles that count up say how far along the Challenger is; one-off moments don't.
    expect(titles.body!.titles).toContainEqual(
      expect.objectContaining({ id: "ten_quests", unlocked: false, progress: { current: 1, target: 10 } }),
    );
    expect(titles.body!.titles).toContainEqual(expect.objectContaining({ id: "midnight_grinder", progress: null }));
  });
});

describe("streak", () => {
  it("rest days with a rest quest keep it, and it runs past a month (the Unbroken title)", async () => {
    const u = await awakenedUser();
    const me = (await call("/v1/me", { token: u.accessToken })).body!;
    const trainingDays = me.settings.trainingDays as number[];
    const today = todayUtc();
    const days = 120;
    // 120 kept days before today: every quest finished, and every rest day has its rest quest
    // (no exercises, so completion 0), as the app and the midnight refresh store them.
    const stmts = [
      env.DB.prepare("UPDATE player_settings SET start_date = ? WHERE user_id = ?").bind(
        addDays(today, -days),
        me.userId,
      ),
    ];
    for (let i = 1; i <= days; i++) {
      const date = addDays(today, -i);
      const type = dayType(gameConfig, date, trainingDays);
      const kind = type === "training" ? "normal" : type;
      stmts.push(
        env.DB.prepare(
          `INSERT INTO daily_quests (id, user_id, local_date, kind, day_type, source, message_key, state_version, completion, created_at, updated_at)
           VALUES (?, ?, ?, ?, ?, 'rules', 'quest_normal', 0, ?, 0, 0)`,
        ).bind(crypto.randomUUID(), me.userId, date, kind, type, kind === "rest" ? 0 : 100),
      );
    }
    await env.DB.batch(stmts);
    expect(stmts.length).toBeGreaterThan(days); // at least one rest quest is in there (3 training days a week)

    const status = (await call("/v1/status", { token: u.accessToken })).body!;
    expect(status.streak).toBe(days); // today (a training day) isn't done yet, so it ends yesterday

    const quest = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
    const r = await call("/v1/sync", { token: u.accessToken, body: { ops: completeOps(quest) } });
    expect(r.body!.status).toMatchObject({ streak: days + 1, bestStreak: days + 1 });
    for (const titleId of ["week_warden", "iron_habit", "unbroken"]) {
      expect(r.body!.events).toContainEqual(expect.objectContaining({ type: "title_unlocked", titleId }));
    }
  });
});

describe("one action, one transaction", () => {
  it("titles count the stage-up and personal best of the exercise that earns them", async () => {
    for (const [stage, amounts, titleId] of [
      [0, [12, 12, 12], "wall_breaker"], // its second hit at the target moves push to stage 1
      [5, [3, 3], "floor_is_mine"], // its first full push-up set is a best at stage 5
    ] as const) {
      const u = await awakenedUser();
      const me = (await call("/v1/me", { token: u.accessToken })).body!;
      await env.DB.batch([
        env.DB.prepare(
          "UPDATE track_progress SET stage = ?, amounts_json = ?, hits = 1 WHERE user_id = ? AND track = 'push'",
        ).bind(stage, JSON.stringify(amounts), me.userId),
        env.DB.prepare("UPDATE player_stats SET state_version = state_version + 1 WHERE user_id = ?").bind(me.userId),
      ]);
      const quest = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
      expect(quest.exercises.find((e) => e.track === "push")!.amounts).toEqual(amounts);
      const r = await call("/v1/sync", { token: u.accessToken, body: { ops: completeOps(quest) } });
      expect(r.body!.events).toContainEqual(expect.objectContaining({ type: "title_unlocked", titleId }));
    }
  });

  it("an action whose writes fail leaves none of them behind", async () => {
    const u = await awakenedUser();
    const other = (await call("/v1/me", { token: (await awakenedUser()).accessToken })).body!;
    const quest = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
    const first = completeOps(quest).filter((o) => o.position === quest.exercises[0]!.position);
    const rated = first.at(-1)!;
    // The rating's receipt can't be stored (another Challenger's op has its id), so its batch fails
    // as a whole, as it would if the request were cancelled before the batch; the rating is skipped.
    await env.DB.prepare(
      "INSERT INTO sync_ops (client_op_id, user_id, op_type, applied_at) VALUES (?, ?, 'exercise_rated', 0)",
    )
      .bind(rated.opId, other.userId)
      .run();
    const xpBefore = (await call("/v1/status", { token: u.accessToken })).body!.xp;
    const r = await call("/v1/sync", { token: u.accessToken, body: { ops: first } });
    expect(r.status).toBe(200);
    expect(r.body!.applied).toEqual(first.slice(0, -1).map((o) => o.opId));
    expect(r.body!.skipped).toEqual([{ opId: rated.opId, reason: "That action id is already used." }]);

    const after = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
    expect(after.exercises[0]).toMatchObject({ finalized: false, done: quest.exercises[0]!.amounts }); // sets kept
    expect((await call("/v1/status", { token: u.accessToken })).body!.xp).toBe(xpBefore);
    const me = (await call("/v1/me", { token: u.accessToken })).body!;
    const xpRows = await env.DB.prepare("SELECT COUNT(*) AS n FROM xp_events WHERE user_id = ?")
      .bind(me.userId)
      .first<{ n: number }>();
    expect(xpRows!.n).toBe(0);

    const again = await call("/v1/sync", { token: u.accessToken, body: { ops: [{ ...rated, opId: opId() }] } });
    expect(again.body!.applied).toHaveLength(1);
    expect(again.body!.status.xp).toBeGreaterThan(xpBefore);
  });
});

describe("rank milestones", () => {
  it("with bad knees, the jog a rank asks for becomes the brisk walk the ladder stops at", async () => {
    const u = await awakenedUser({}, { limitations: ["knees"] });
    const me = (await call("/v1/me", { token: u.accessToken })).body!;
    await env.DB.prepare("UPDATE player_stats SET rank = 'D' WHERE user_id = ?").bind(me.userId).run();
    type Need = { track: string; minStage: number; minAmount: number; met: boolean; stage: number; amount: number };
    const needs = async () =>
      (await call("/v1/status", { token: u.accessToken })).body!.nextRank as { rank: string; bests: Need[] };
    const before = await needs();
    expect(before.rank).toBe("C");
    expect(before.bests).toEqual([
      { track: "push", minStage: 5, minAmount: 10, met: false, stage: 5, amount: 10 }, // Full push-up: 10
      { track: "cardio", minStage: 3, minAmount: 1200, met: false, stage: 1, amount: 1500 }, // Brisk walk 25:00
    ]);
    await env.DB.prepare(
      "INSERT INTO personal_bests (user_id, track, stage, best_amount, updated_at) VALUES (?, 'cardio', 1, 1500, 0)",
    )
      .bind(me.userId)
      .run();
    expect((await needs()).bests[1]).toMatchObject({ met: true, stage: 1, amount: 1500 });
  });
});

describe("time zone", () => {
  it("follows the phone: today moves with the zone, the plan stays, unknown zones are refused", async () => {
    const u = await awakenedUser();
    const me = (await call("/v1/me", { token: u.accessToken })).body!;
    const version = () =>
      env.DB.prepare("SELECT state_version AS v FROM player_stats WHERE user_id = ?")
        .bind(me.userId)
        .first<{ v: number }>();
    const before = await version();
    const put = (timezone: string) =>
      call("/v1/me/timezone", { method: "PUT", token: u.accessToken, body: { timezone } });
    expect((await put("Mars/Olympus")).status).toBe(400);
    expect((await put("")).status).toBe(400);
    expect((await call("/v1/me/timezone", { method: "PUT", body: { timezone: "Asia/Tokyo" } })).status).toBe(401);
    const zone = "Pacific/Kiritimati"; // UTC+14: usually a day ahead of UTC
    const r = await put(zone);
    expect(r.status).toBe(200);
    expect(r.body).toEqual({ timezone: zone, today: localDate(zone) });
    const after = (await call("/v1/me", { token: u.accessToken })).body!;
    expect(after.settings.timezone).toBe(zone);
    expect(after.today).toBe(localDate(zone));
    const quests = (await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[];
    expect(quests[0]!.date).toBe(localDate(zone));
    expect(await version()).toEqual(before); // nothing upcoming was rebuilt
    expect((await put(zone)).status).toBe(200); // same zone again is fine
  });
});

describe("privacy", () => {
  it("every column that points at a Challenger is in their export, or listed with the reason it isn't", async () => {
    // security.md promises the export holds everything stored about the player; a new table must join it.
    const tables = (
      await env.DB.prepare(
        "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE '_cf_%' AND name NOT LIKE 'd1_%'",
      ).all<{ name: string }>()
    ).results.map((t) => t.name);
    const pointing: string[] = [];
    for (const t of tables) {
      const fks = (await env.DB.prepare(`PRAGMA foreign_key_list(${t})`).all<{ table: string; from: string }>())
        .results;
      for (const fk of fks) if (fk.table === "users") pointing.push(`${t}.${fk.from}`);
    }
    expect(pointing.length).toBeGreaterThan(20);
    const exported = new Set<string>(EXPORT_TABLES.map(([t, col]) => `${t}.${col}`));
    const missing = pointing.filter((c) => !exported.has(c) && !(c in NOT_EXPORTED));
    expect(missing).toEqual([]);
    for (const c of Object.keys(NOT_EXPORTED)) expect(pointing).toContain(c); // no stale reasons
  });

  it("the export holds the System's tuning log and the sync receipts", async () => {
    const u = await awakenedUser();
    const me = (await call("/v1/me", { token: u.accessToken })).body!;
    const quest = (await call("/v1/quests", { token: u.accessToken })).body!.quests[0];
    const opId = `export-${crypto.randomUUID()}`;
    const sync = await call("/v1/sync", {
      token: u.accessToken,
      body: { ops: [{ opId, type: "set_done", date: quest.date, position: 0, setIndex: 0, amount: 1 }] },
    });
    expect(sync.status).toBe(200);
    await env.DB.prepare(
      `INSERT INTO ai_generations (id, user_id, local_date, trigger, status, action, reason, model, prompt_version, created_at)
       VALUES (?, ?, ?, 'checkin', 'applied', 'keep', 'ai_reason_steady', 'test-model', 'v1', ?)`,
    )
      .bind(crypto.randomUUID(), me.userId, quest.date, Date.now())
      .run();
    const exp = (await call("/v1/me/export", { token: u.accessToken })).body!;
    expect(exp.ai_generations).toMatchObject([{ status: "applied", action: "keep", reason: "ai_reason_steady" }]);
    expect(exp.sync_ops).toMatchObject([{ client_op_id: opId, op_type: "set_done" }]);
    expect(exp.quest_exercises.length).toBeGreaterThan(0);
  });

  it("exports everything and deletes the account (signed out at once, purged after 30 days)", async () => {
    const u = await awakenedUser();
    const exp = await call("/v1/me/export", { token: u.accessToken });
    expect(exp.status).toBe(200);
    expect(exp.body!.profiles).toHaveLength(1);
    expect(exp.body!.track_progress).toHaveLength(4);
    const me = (await call("/v1/me", { token: u.accessToken })).body!;

    const { reauthWithPasskey } = await import("./helpers");
    const delGrant = await reauthWithPasskey(u.accessToken, u.passkeyDevice, "delete_account");
    expect(
      (await call("/v1/me", { method: "DELETE", token: u.accessToken, headers: { "x-reauth-token": delGrant } }))
        .status,
    ).toBe(204);
    expect((await call("/v1/me", { token: u.accessToken })).status).toBe(401);
    expect((await call("/v1/auth/refresh", { body: { refreshToken: u.refreshToken } })).status).toBe(401);

    await dailyCleanup(env, Date.now() + PURGE_AFTER_MS + 1000);
    const left = await env.DB.prepare(
      "SELECT (SELECT COUNT(*) FROM users WHERE id = ?1) + (SELECT COUNT(*) FROM track_progress WHERE user_id = ?1) AS n",
    )
      .bind(me.userId)
      .first<{ n: number }>();
    expect(left!.n).toBe(0);
  });
});

describe("pre-cached tomorrow", () => {
  it("is not a recovery quest just because today isn't finished yet", async () => {
    const u = await awakenedUser({}, { trainingDays: [1, 2, 3, 4, 5, 6] });
    const r = await call("/v1/quests", { token: u.accessToken });
    const tomorrow = (r.body!.quests as Quest[])[1]!;
    expect(["normal", "rest", "light"]).toContain(tomorrow.kind);
  });

  it("is rebuilt when its day arrives if it was generated earlier and untouched", async () => {
    const u = await awakenedUser();
    const me = (await call("/v1/me", { token: u.accessToken })).body!;
    const today = todayUtc();
    // pretend today's quest was pre-generated yesterday with stale content
    await env.DB.prepare(
      "UPDATE daily_quests SET generated_on = '2000-01-01', message_key = 'stale' WHERE user_id = ? AND local_date = ?",
    )
      .bind(me.userId, today)
      .run();
    const q = (
      (await call("/v1/quests", { token: u.accessToken })).body!.quests as (Quest & { messageKey: string })[]
    )[0]!;
    expect(q.messageKey).not.toBe("stale");
  });
});
