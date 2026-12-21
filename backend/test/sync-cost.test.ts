import { afterEach, beforeEach, describe, expect, it, vi, type MockInstance } from "vitest";
import { addDays, dayType, gameConfig } from "../src/domain/game";
import { D1_CALLS_PER_REQUEST } from "../src/lib/d1-count";
import { loadQuest, type StoredQuest } from "../src/services/game";
import { requestWith, spyD1 } from "./d1-spy";
import { awakenedUser, call, env, partyOf, todayUtc } from "./helpers";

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
    const titles = await counted("/v1/titles", u.accessToken);
    const titlesSteady = await counted("/v1/titles", u.accessToken);
    const exported = await counted("/v1/me/export", u.accessToken);
    expect(exported.status).toBe(200);
    expect(exported.trips).toBeLessThanOrEqual(3); // sign-in, every table in one batch, chat authors (was 21)
    expect(titles.status).toBe(200);
    expect(titles.trips).toBeLessThanOrEqual(3); // sign-in, titles+stats+tracks+bests+settings batch, optional retrospective award
    expect(titlesSteady.trips).toBeLessThanOrEqual(2); // sign-in, single readTogether batch when nothing new earned
    // Before (#129): 20, 8, 8, 12 and 15.
    expect(firstQuests.trips).toBeLessThanOrEqual(6); // per day: what building needs, then the insert
    expect(quests.trips).toBeLessThanOrEqual(2);
    expect(status.trips).toBeLessThanOrEqual(2);
    expect(me.trips).toBeLessThanOrEqual(3);
    expect(empty.trips).toBeLessThanOrEqual(3);
    expect((await call("/v1/party", { method: "POST", token: u.accessToken })).status).toBe(201);
    const chat = await counted("/v1/party/chat", u.accessToken);
    expect(chat.status).toBe(200);
    expect(chat.trips).toBeLessThanOrEqual(3); // sign-in, membership, mode+blocks in one batch
  });

  it("a party's window takes the same few round trips however many members, each card as their Status", async () => {
    // Each card used to read its member's whole Status, time zone twice and plan: 26 for three members,
    // 39 for five, and the fifth joining took 47 of D1's 50.
    const { users: four, partyId } = await partyOf(4);
    const fifth = await awakenedUser();
    const code = (await call("/v1/party", { token: four[0]!.accessToken })).body!.party.inviteCode as string;
    const join = await counted("/v1/party/join", fifth.accessToken, { code });
    expect(join.status).toBe(200);
    expect(join.trips).toBeLessThanOrEqual(14);
    const users = [...four, fifth];
    const ids = await Promise.all(
      users.map(async (u) => (await call("/v1/me", { token: u.accessToken })).body!.userId as string),
    );
    // One member trained today; another kept every day for 40 days (a streak read further back).
    const trained = users[1]!;
    const quest = ((await call("/v1/quests", { token: trained.accessToken })).body!.quests as Quest[])[0]!;
    expect((await call("/v1/sync", { token: trained.accessToken, body: { ops: dayOps(quest) } })).status).toBe(200);
    const keptId = ids[2]!;
    const trainingDays = (await call("/v1/me", { token: users[2]!.accessToken })).body!.settings
      .trainingDays as number[];
    const today = todayUtc();
    const kept = [
      env.DB.prepare("UPDATE player_settings SET start_date = ? WHERE user_id = ?").bind(addDays(today, -40), keptId),
    ];
    for (let i = 1; i <= 40; i++) {
      const date = addDays(today, -i);
      const type = dayType(gameConfig, date, trainingDays);
      const kind = type === "training" ? "normal" : type;
      kept.push(
        env.DB.prepare(
          `INSERT INTO daily_quests (id, user_id, local_date, kind, day_type, source, message_key, state_version, completion, created_at, updated_at)
           VALUES (?, ?, ?, ?, ?, 'rules', 'quest_normal', 0, ?, 0, 0)`,
        ).bind(crypto.randomUUID(), keptId, date, kind, type, kind === "rest" ? 0 : 100),
      );
    }
    await env.DB.batch(kept);
    await env.DB.prepare("DELETE FROM rifts WHERE party_id = ?").bind(partyId).run();

    const first = await counted("/v1/party", users[0]!.accessToken); // the week's first look creates its Rift
    const again = await counted("/v1/party", users[0]!.accessToken);
    expect(first.status).toBe(200);
    expect(again.body).toEqual(first.body);
    // Sign-in, membership, the party with its cards, the Rift with recent days; + the long streak.
    expect(again.trips).toBeLessThanOrEqual(5);
    expect(first.trips).toBeLessThanOrEqual(7); // + creating the Rift and reading it back
    type Card = { userId: string; rank: string; level: number; streak: number; today: string };
    const cards = (again.body.party as { members: Card[] }).members;
    for (const [i, u] of users.entries()) {
      const card = cards.find((c) => c.userId === ids[i])!;
      const status = (await call("/v1/status", { token: u.accessToken })).body!;
      expect([card.rank, card.level, card.streak]).toEqual([status.rank, status.level, status.streak]);
    }
    expect(cards.find((c) => c.userId === ids[1])!.today).toBe("done");
    expect(cards.find((c) => c.userId === keptId)!.streak).toBeGreaterThan(30);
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

type Op = { opId: string } & Record<string, unknown>;

/** A week offline in the outbox: each day's check-in (pain on one), sets and ratings, and tomorrow's check-in. */
function weekOffline(): Op[] {
  const today = todayUtc();
  const prefix = crypto.randomUUID().slice(0, 8);
  let i = 0;
  const id = () => `${prefix}-${i++}`;
  const ops: Op[] = [];
  for (let d = -7; d <= 0; d++) {
    const date = addDays(today, d);
    const pain = d === -5;
    ops.push({ opId: id(), type: "checkin", date, energy: 3, sleep: 4, pain, ...(pain ? { painArea: "knee" } : {}) });
    // Positions and sets a day doesn't have are skipped, as any the server can't place are.
    for (let position = 0; position < 3; position++) {
      for (let setIndex = 0; setIndex < 2; setIndex++)
        ops.push({ opId: id(), type: "set_done", date, position, setIndex, amount: 6 });
      ops.push({
        opId: id(),
        type: "exercise_rated",
        date,
        position,
        rating: "okay",
        at: Date.parse(`${date}T12:00:00Z`),
      });
    }
  }
  ops.push({ opId: id(), type: "checkin", date: addDays(today, 1), energy: 4, pain: false });
  return ops;
}

/** A Challenger who started ten days ago, so a week of offline days can still arrive. */
async function startedTenDaysAgo(token: string) {
  const userId = (await call("/v1/me", { token })).body!.userId as string;
  await env.DB.prepare("UPDATE player_settings SET start_date = ? WHERE user_id = ?")
    .bind(addDays(todayUtc(), -10), userId)
    .run();
  return userId;
}

/** Sends an outbox as the phone does: all of it (200 at most) until it's empty. */
async function sendAsPhone(token: string, outbox: Op[]) {
  let pending = [...outbox];
  const requests: { trips: number; answered: number }[] = [];
  const answered = new Map<string, boolean>(); // opId -> applied
  let last: Record<string, unknown> = {};
  while (pending.length > 0 && requests.length < 40) {
    const spy = spyD1(env.DB);
    const r = await requestWith(spy.db, "/v1/sync", token, { ops: pending.slice(0, 200) });
    expect(r.status).toBe(200);
    for (const id of r.body.applied as string[]) answered.set(id, true);
    for (const s of r.body.skipped as { opId: string }[]) answered.set(s.opId, false);
    const done = (r.body.applied as string[]).length + (r.body.skipped as unknown[]).length;
    requests.push({ trips: spy.n.trips, answered: done });
    pending = pending.filter((o) => !answered.has(o.opId));
    last = r.body;
  }
  return { requests, answered, pending, last };
}

/** A day's quest as stored, without its id. */
async function storedDay(userId: string, date: string) {
  const q = await loadQuest(env.DB, userId, date);
  return q && { ...q, id: undefined };
}

describe("a long offline stretch", () => {
  // applyOps and the sync route warn when an op or the answer takes more than they allowed for.
  let warn: MockInstance<typeof console.warn>;
  beforeEach(() => {
    warn = vi.spyOn(console, "warn");
  });
  afterEach(() => {
    expect(warn.mock.calls.filter(([m]) => String(m).includes("D1 round trips"))).toEqual([]);
    warn.mockRestore();
  });

  it("arrives over several requests, each within D1's limit, as if each action had been sent alone", async () => {
    // D1 fails a request at its 51st round trip; two offline days in one request used to take 54,
    // and the phone sent the same outbox again for good.
    const [a, b] = [await awakenedUser(), await awakenedUser()];
    const [aId, bId] = [await startedTenDaysAgo(a.accessToken), await startedTenDaysAgo(b.accessToken)];
    const [aOps, bOps] = [weekOffline(), weekOffline()];
    expect(aOps.length).toBeGreaterThan(70);

    // One Challenger's actions one request at a time, as a phone that is never offline sends them.
    const alone: boolean[] = [];
    for (const op of aOps) {
      const r = await call("/v1/sync", { token: a.accessToken, body: { ops: [op] } });
      expect(r.status).toBe(200);
      alone.push((r.body!.applied as string[]).includes(op.opId));
    }
    // The same actions from the other's outbox after a week offline.
    const phone = await sendAsPhone(b.accessToken, bOps);
    expect(phone.pending).toEqual([]);
    expect(phone.requests.length).toBeGreaterThan(1);
    for (const r of phone.requests) {
      expect(r.trips).toBeLessThanOrEqual(D1_CALLS_PER_REQUEST);
      expect(r.answered).toBeGreaterThan(0); // every request moves the outbox on
    }
    expect(bOps.map((o) => phone.answered.get(o.opId))).toEqual(alone);
    expect(alone.filter(Boolean).length).toBeGreaterThan(30); // most of the week trained, not skipped

    const status = async (token: string) => (await call("/v1/status", { token })).body!;
    expect(await status(b.accessToken)).toEqual(await status(a.accessToken));
    for (let d = -7; d <= 1; d++) {
      const date = addDays(todayUtc(), d);
      expect(await storedDay(bId, date)).toEqual(await storedDay(aId, date));
    }
  });

  it("stays within D1's limit for a party member whose Rift starts this week", async () => {
    // The Rift's first hits of the week also build it, from every member's time zone and plan.
    const { users, partyId } = await partyOf(5);
    const u = users[1]!;
    const userId = await startedTenDaysAgo(u.accessToken);
    await env.DB.batch([
      env.DB.prepare("DELETE FROM rifts WHERE party_id = ?").bind(partyId),
      env.DB.prepare("UPDATE party_members SET joined_at = ? WHERE party_id = ?").bind(
        Date.parse(`${addDays(todayUtc(), -8)}T00:00:00Z`),
        partyId,
      ),
    ]);
    const phone = await sendAsPhone(u.accessToken, weekOffline());
    expect(phone.pending).toEqual([]);
    for (const r of phone.requests) expect(r.trips).toBeLessThanOrEqual(D1_CALLS_PER_REQUEST);
    const hits = await env.DB.prepare("SELECT COUNT(*) AS n FROM rift_hits WHERE party_id = ? AND user_id = ?")
      .bind(partyId, userId)
      .first<{ n: number }>();
    expect(hits!.n).toBeGreaterThan(0);
  });
});
