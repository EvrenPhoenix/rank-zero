import { describe, expect, it } from "vitest";
import { app } from "../src/app";
import { awakenedUser, call, env, newIp } from "./helpers";

/** D1 with every round trip counted (each first/all/run/raw call and each batch). */
function counting(db: D1Database) {
  const n = { trips: 0 };
  const statement = (s: D1PreparedStatement): D1PreparedStatement =>
    new Proxy(s, {
      get(target, key) {
        const value = Reflect.get(target, key, target) as unknown;
        if (typeof value !== "function") return value;
        if (key === "bind") return (...args: unknown[]) => statement(value.apply(target, args) as D1PreparedStatement);
        if (key === "first" || key === "all" || key === "run" || key === "raw")
          return (...args: unknown[]) => {
            n.trips++;
            return value.apply(target, args) as unknown;
          };
        return value.bind(target) as unknown;
      },
    });
  const proxy = new Proxy(db, {
    get(target, key) {
      if (key === "prepare") return (query: string) => statement(target.prepare(query));
      if (key === "batch")
        return (stmts: D1PreparedStatement[]) => {
          n.trips++;
          return target.batch(stmts);
        };
      const value = Reflect.get(target, key, target) as unknown;
      return typeof value === "function" ? (value.bind(target) as unknown) : value;
    },
  });
  return { db: proxy, n };
}

/** A request with D1 round trips counted; returns its status, body and count. */
async function counted(path: string, token: string, body?: unknown) {
  const c = counting(env.DB);
  const res = await app.request(
    path,
    {
      method: body === undefined ? "GET" : "POST",
      headers: { authorization: `Bearer ${token}`, "content-type": "application/json", "cf-connecting-ip": newIp() },
      body: body === undefined ? undefined : JSON.stringify(body),
    },
    { ...env, DB: c.db },
  );
  return { status: res.status, body: (await res.json()) as Record<string, unknown>, trips: c.n.trips };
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
