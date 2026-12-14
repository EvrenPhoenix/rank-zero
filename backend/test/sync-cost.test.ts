import { describe, expect, it } from "vitest";
import { requestWith, spyD1 } from "./d1-spy";
import { awakenedUser, call, env } from "./helpers";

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
    expect(first.trips).toBeLessThanOrEqual(55);
    const replay = await counted("/v1/sync", u.accessToken, { ops });
    expect(replay.trips).toBeLessThanOrEqual(18);
    const empty = await counted("/v1/sync", u.accessToken, { ops: [] });
    expect(empty.trips).toBeLessThanOrEqual(16);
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
