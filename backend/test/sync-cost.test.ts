import { describe, expect, it } from "vitest";
import { addDays } from "../src/domain/game";
import { loadQuest, type StoredQuest } from "../src/services/game";
import { requestWith, spyD1 } from "./d1-spy";
import { awakenedUser, call, env, todayUtc } from "./helpers";

/** A request with D1 round trips counted; returns its status, body and count. */
async function counted(path: string, token: string, body?: unknown) {
  const spy = spyD1(env.DB);
  return { ...(await requestWith(spy.db, path, token, body)), trips: spy.n.trips };
}

type Quest = { date: string; exercises: { position: number; amounts: number[] }[] };
let n = 0;
const dayOps = (q: Quest) =>
  q.exercises.flatMap((e) => [
    ...e.amounts.map((amount, setIndex) => ({
      opId: `cost-${n++}-${crypto.randomUUID()}`,
      type: "set_done",
      date: q.date,
      position: e.position,
      setIndex,
      amount,
    })),
    {
      opId: `cost-${n++}-${crypto.randomUUID()}`,
      type: "exercise_rated",
      date: q.date,
      position: e.position,
      rating: "okay",
    },
  ]);

describe("sync cost", () => {
  it("a day of training syncs in few database round trips", async () => {
    // Each round trip is a few ms to D1 and more from far away; a sync used to take about 11 per action
    // (143 for this day), and syncs that slow get cut off when the phone moves on.
    const u = await awakenedUser();
    const quest = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
    const ops = dayOps(quest);
    expect(ops.length).toBeGreaterThanOrEqual(10);
    const first = await counted("/v1/sync", u.accessToken, { ops });
    expect(first.status).toBe(200);
    expect(first.body.applied).toHaveLength(ops.length);
    expect(first.trips).toBeLessThanOrEqual(34); // 48 before the reads went together (#129)
    const replay = await counted("/v1/sync", u.accessToken, { ops });
    expect(replay.trips).toBeLessThanOrEqual(5);
    const empty = await counted("/v1/sync", u.accessToken, { ops: [] });
    expect(empty.trips).toBeLessThanOrEqual(3);
  });

  it("reads take few round trips", async () => {
    // Sign-in reads the time zone; each answer's independent reads go to D1 together (readTogether).
    const u = await awakenedUser();
    const firstQuests = await counted("/v1/quests", u.accessToken); // builds today and tomorrow
    expect(firstQuests.status).toBe(200);
    const quests = await counted("/v1/quests", u.accessToken);
    const status = await counted("/v1/status", u.accessToken);
    const me = await counted("/v1/me", u.accessToken);
    const empty = await counted("/v1/sync", u.accessToken, { ops: [] });
    // Before (#129): 20, 8, 8, 12 and 15.
    expect(firstQuests.trips).toBeLessThanOrEqual(6); // per day: what building needs, then the insert
    expect(quests.trips).toBeLessThanOrEqual(2);
    expect(status.trips).toBeLessThanOrEqual(2);
    expect(me.trips).toBeLessThanOrEqual(3);
    expect(empty.trips).toBeLessThanOrEqual(3);
  });

  it("a quest built in a request answers exactly as it was stored", async () => {
    const u = await awakenedUser();
    const userId = (await call("/v1/me", { token: u.accessToken })).body!.userId as string;
    const today = todayUtc();
    const tomorrow = addDays(today, 1);
    // The sync's answer builds both days: tomorrow with the check-in sent (pain: gentle mobility).
    const checkin = { energy: 2, soreness: 4, sleep: 3, pain: true, painArea: "knee" };
    const r = await call("/v1/sync", {
      token: u.accessToken,
      body: { ops: [{ opId: crypto.randomUUID(), type: "checkin", date: tomorrow, ...checkin }] },
    });
    expect(r.status).toBe(200);
    const quests = r.body!.quests as StoredQuest[];
    expect(quests.map((q) => q.date)).toEqual([today, tomorrow]);
    expect(quests[1]!.kind).toBe("mobility");
    expect(quests[1]!.checkin).toEqual(checkin);
    expect(quests).toEqual([await loadQuest(env.DB, userId, today), await loadQuest(env.DB, userId, tomorrow)]);
  });

  it("the same op twice in one batch counts once", async () => {
    const u = await awakenedUser();
    const quest = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
    const ops = dayOps(quest);
    const r = await call("/v1/sync", { token: u.accessToken, body: { ops: [...ops, ...ops] } });
    expect(r.status).toBe(200);
    expect(r.body!.applied).toHaveLength(ops.length * 2);
    expect(r.body!.status.xp).toBe(120); // one day's worth
    const titles = (r.body!.events as { type: string; titleId?: string }[])
      .filter((e) => e.type === "title_unlocked")
      .map((e) => e.titleId);
    expect(titles).toContain("first_step");
    expect(new Set(titles).size).toBe(titles.length); // each announced once
  });
});
