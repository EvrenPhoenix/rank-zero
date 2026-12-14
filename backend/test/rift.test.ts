import { describe, expect, it } from "vitest";
import { addDays, isoWeekday } from "../src/domain/game";
import { CLEAR_XP, HP_PER_DAY, MIN_HP, weekStartOf } from "../src/services/rift";
import { requestWith, spyD1 } from "./d1-spy";
import { awakenedUser, call, env, todayUtc } from "./helpers";

type Quest = { date: string; exercises: { position: number; amounts: number[] }[] };
type Rift = {
  weekStart: string;
  hp: number;
  damage: number;
  clearedAt: string | null;
  hits: { userId: string; damage: number }[];
};

let n = 0;
const opId = () => `rift-${Date.now()}-${n++}-${crypto.randomUUID().slice(0, 6)}`;

/** Does today's quest in full (every set as prescribed, then rated). */
async function completeToday(token: string) {
  const quests = (await call("/v1/quests", { token })).body!.quests as Quest[];
  const q = quests.find((x) => x.date === todayUtc())!;
  const ops = q.exercises.flatMap((e) => [
    ...e.amounts.map((a, i) => ({
      opId: opId(),
      type: "set_done",
      date: q.date,
      position: e.position,
      setIndex: i,
      amount: a,
    })),
    { opId: opId(), type: "exercise_rated", date: q.date, position: e.position, rating: "okay" },
  ]);
  const r = await call("/v1/sync", { token, body: { ops } });
  expect(r.status).toBe(200);
  return ops;
}

/** Training days left this week from today, as the Rift counts them. */
function daysLeft(trainingDays: number[]) {
  const today = todayUtc();
  let d = 0;
  for (let i = 0; i < 7; i++) {
    const date = addDays(weekStartOf(today), i);
    if (date >= today && trainingDays.includes(isoWeekday(date))) d++;
  }
  return d;
}

async function partyOf(n: number) {
  const users = [];
  for (let i = 0; i < n; i++) users.push(await awakenedUser());
  const created = await call("/v1/party", { method: "POST", token: users[0]!.accessToken });
  for (const u of users.slice(1))
    await call("/v1/party/join", { token: u.accessToken, body: { code: created.body!.party.inviteCode } });
  return { users, partyId: created.body!.party.id as string };
}

const riftOf = async (token: string) => (await call("/v1/party", { token })).body!.party.rift as Rift;

describe("the weekly Rift", () => {
  it("opens with HP from the members' training days left this week", async () => {
    const { users } = await partyOf(1);
    const rift = await riftOf(users[0]!.accessToken);
    expect(rift.weekStart).toBe(weekStartOf(todayUtc()));
    expect(rift.hp).toBe(Math.max(MIN_HP, HP_PER_DAY * daysLeft(users[0]!.trainingDays)));
    expect(rift.damage).toBe(0);
    expect(rift.clearedAt).toBeNull();
  });

  it("grows when someone joins mid-week", async () => {
    const { users } = await partyOf(1);
    const before = (await riftOf(users[0]!.accessToken)).hp;
    const friend = await awakenedUser();
    const code = (await call("/v1/party", { token: users[0]!.accessToken })).body!.party.inviteCode;
    await call("/v1/party/join", { token: friend.accessToken, body: { code } });
    expect((await riftOf(friend.accessToken)).hp).toBe(before + HP_PER_DAY * daysLeft(friend.trainingDays));
  });

  it("takes one hit per member per day, equal for everyone, and repeats count once", async () => {
    const { users } = await partyOf(2);
    const [a, b] = users;
    const ops = await completeToday(a!.accessToken);
    await call("/v1/sync", { token: a!.accessToken, body: { ops } }); // replayed offline batch
    let rift = await riftOf(b!.accessToken);
    expect(rift.damage).toBe(100);
    expect(rift.hits).toHaveLength(1);

    await completeToday(b!.accessToken);
    rift = await riftOf(a!.accessToken);
    expect(rift.damage).toBe(200);
    expect(rift.hits.map((h) => h.damage)).toEqual([100, 100]);
  });

  it("is cleared once, giving +150 XP and the Rift title to everyone who hit it", async () => {
    const { users, partyId } = await partyOf(2);
    const [a, b] = users;
    await completeToday(a!.accessToken);
    // Make the next hit the last one.
    await env.DB.prepare("UPDATE rifts SET hp_max = 200 WHERE party_id = ?").bind(partyId).run();
    await completeToday(b!.accessToken);

    const rift = await riftOf(a!.accessToken);
    expect(rift.damage).toBe(200);
    expect(rift.clearedAt).not.toBeNull();
    for (const u of [a!, b!]) {
      const me = (await call("/v1/me", { token: u.accessToken })).body!;
      const bonus = await env.DB.prepare(
        "SELECT SUM(amount) AS xp FROM xp_events WHERE user_id = ? AND source = 'rift_clear'",
      )
        .bind(me.userId)
        .first<{ xp: number }>();
      expect(bonus!.xp).toBe(CLEAR_XP);
      // Stats XP stays the sum of every XP event (the bonus wasn't lost or doubled).
      const all = await env.DB.prepare("SELECT SUM(amount) AS xp FROM xp_events WHERE user_id = ?")
        .bind(me.userId)
        .first<{ xp: number }>();
      expect(me.status.xp).toBe(all!.xp);
      const titles = (await call("/v1/titles", { token: u.accessToken })).body!.titles as {
        id: string;
        unlocked: boolean;
      }[];
      expect(titles.find((t) => t.id === "rift_sealer")!.unlocked).toBe(true);
    }

    // A later sync can't clear it again.
    await completeToday(b!.accessToken);
    const again = await env.DB.prepare(
      "SELECT COUNT(*) AS n FROM xp_events WHERE source = 'rift_clear' AND source_id LIKE ?",
    )
      .bind(`${partyId}:%`)
      .first<{ n: number }>();
    expect(again!.n).toBe(2);
  });

  it("a sync cut off as the Rift is cleared leaves it to the next one, rewards and all", async () => {
    const { users, partyId } = await partyOf(2);
    const [a, b] = users;
    await completeToday(a!.accessToken);
    await env.DB.prepare("UPDATE rifts SET hp_max = 200 WHERE party_id = ?").bind(partyId).run();
    // b's sync clears it, but the request is cancelled (the phone disconnected) just as the
    // rewards are about to be stored.
    const quests = (await call("/v1/quests", { token: b!.accessToken })).body!.quests as Quest[];
    const q = quests.find((x) => x.date === todayUtc())!;
    const ops = q.exercises.flatMap((e) => [
      ...e.amounts.map((amount, setIndex) => ({
        opId: opId(),
        type: "set_done",
        date: q.date,
        position: e.position,
        setIndex,
        amount,
      })),
      { opId: opId(), type: "exercise_rated", date: q.date, position: e.position, rating: "okay" },
    ]);
    const cut = spyD1(env.DB, async (sql) => {
      if (sql.some((s) => s.includes("rift_clear"))) throw new Error("request cancelled");
    });
    expect((await requestWith(cut.db, "/v1/sync", b!.accessToken, { ops })).status).toBe(500);
    expect((await riftOf(a!.accessToken)).clearedAt).toBeNull(); // nothing half done

    // The phone sends the same ops again: the Rift is cleared, with everyone's rewards.
    expect((await call("/v1/sync", { token: b!.accessToken, body: { ops } })).status).toBe(200);
    expect((await riftOf(a!.accessToken)).clearedAt).not.toBeNull();
    for (const u of [a!, b!]) {
      const me = (await call("/v1/me", { token: u.accessToken })).body!;
      const bonus = await env.DB.prepare(
        "SELECT SUM(amount) AS xp FROM xp_events WHERE user_id = ? AND source = 'rift_clear'",
      )
        .bind(me.userId)
        .first<{ xp: number }>();
      expect(bonus!.xp).toBe(CLEAR_XP);
      const titles = (await call("/v1/titles", { token: u.accessToken })).body!.titles as {
        id: string;
        unlocked: boolean;
      }[];
      expect(titles.find((t) => t.id === "rift_sealer")!.unlocked).toBe(true);
    }
  });

  it("leaves solo Challengers alone", async () => {
    const solo = await awakenedUser();
    await completeToday(solo.accessToken);
    const me = (await call("/v1/me", { token: solo.accessToken })).body!;
    const hits = await env.DB.prepare("SELECT COUNT(*) AS n FROM rift_hits WHERE user_id = ?")
      .bind(me.userId)
      .first<{ n: number }>();
    expect(hits!.n).toBe(0);
  });
});
