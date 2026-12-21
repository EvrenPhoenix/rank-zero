import { describe, expect, it } from "vitest";
import { requestWith, spyD1 } from "./d1-spy";
import { awakenedUser, call, env, signIn } from "./helpers";

type Quest = { date: string; exercises: { position: number; amounts: number[] }[] };

describe("requests at the same time", () => {
  it("a settings change saved while an exercise is being finished still rebuilds upcoming quests", async () => {
    const u = await awakenedUser();
    const me = (await call("/v1/me", { token: u.accessToken })).body!;
    const version = async () =>
      (await env.DB.prepare("SELECT state_version AS v FROM player_stats WHERE user_id = ?")
        .bind(me.userId)
        .first<{ v: number }>())!.v;
    const quest = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
    const e = quest.exercises[0]!;
    const ops = [
      ...e.amounts.map((amount, setIndex) => ({
        opId: crypto.randomUUID(),
        type: "set_done",
        date: quest.date,
        position: e.position,
        setIndex,
        amount,
      })),
      { opId: crypto.randomUUID(), type: "exercise_rated", date: quest.date, position: e.position, rating: "okay" },
    ];
    const before = await version();
    let saved = false;
    // Just before the exercise's writes are stored, the settings route saves new limitations
    // (it adds one to the state version, so untouched upcoming quests are built again).
    const spy = spyD1(env.DB, async (sql) => {
      if (saved || !sql.some((q) => q.includes("UPDATE player_stats SET level"))) return;
      saved = true;
      await env.DB.prepare("UPDATE player_stats SET state_version = state_version + 1 WHERE user_id = ?")
        .bind(me.userId)
        .run();
    });
    const r = await requestWith(spy.db, "/v1/sync", u.accessToken, { ops });
    expect(r.status).toBe(200);
    expect(saved).toBe(true);
    // The exercise moved its track on (+1) and the settings change is kept (+1).
    expect(await version()).toBe(before + 2);
  });

  it("two Challengers changing to the same username at once: the second gets 409 conflict, not a server error", async () => {
    const { reauthWithPasskey } = await import("./helpers");
    const first = await signIn();
    const second = await signIn();
    const name = `Dup${crypto.randomUUID().replace(/-/g, "").slice(0, 8)}`;
    const g1 = await reauthWithPasskey(first.accessToken, first.passkeyDevice, "change_username");
    const g2 = await reauthWithPasskey(second.accessToken, second.passkeyDevice, "change_username");
    let taken = false;
    // Both passed the "is it taken" check; the first one's write lands just before the second's.
    const spy = spyD1(env.DB, async (sql) => {
      if (taken || !sql.some((q) => q.includes("UPDATE accounts SET username"))) return;
      taken = true;
      expect(
        (
          await call("/v1/me/username", {
            method: "PUT",
            token: first.accessToken,
            body: { username: name, reauthToken: g1 },
          })
        ).status,
      ).toBe(200);
    });
    const r = await requestWith(
      spy.db,
      "/v1/me/username",
      second.accessToken,
      { username: name.toUpperCase(), reauthToken: g2 },
      "PUT",
    );
    expect(taken).toBe(true);
    expect(r.status).toBe(409);
    expect((r.body.error as { message: string }).message).toBe("Username already taken");
  });

  it("two Challengers taking the same username during passkey registration: the second gets 409 conflict, not 500", async () => {
    const { createRegistrationAttestation } = await import("./helpers");
    const name = `Race${crypto.randomUUID().replace(/-/g, "").slice(0, 8)}`;
    const s1 = await call("/v1/auth/register/start", { body: { username: name } });
    const s2 = await call("/v1/auth/register/start", { body: { username: name.toUpperCase() } });
    expect(s1.status).toBe(200);
    expect(s2.status).toBe(200);
    const a1 = await createRegistrationAttestation(
      s1.body!.options.challenge as string,
      s1.body!.options.rp.id as string,
    );
    const a2 = await createRegistrationAttestation(
      s2.body!.options.challenge as string,
      s2.body!.options.rp.id as string,
    );
    let firstStatus = 0;
    const spy = spyD1(env.DB, async (sql) => {
      if (firstStatus || !sql.some((q) => q.includes("INSERT INTO accounts"))) return;
      const r1 = await call("/v1/auth/register/finish", {
        body: { challengeId: s1.body!.challengeId, response: a1.response },
      });
      firstStatus = r1.status;
    });
    const r2 = await requestWith(spy.db, "/v1/auth/register/finish", "", {
      challengeId: s2.body!.challengeId,
      response: a2.response,
    });
    expect(firstStatus).toBe(201);
    expect(r2.status).toBe(409);
    expect((r2.body.error as { message: string }).message).toBe("Username already taken");
    const rows = await env.DB.prepare("SELECT COUNT(*) AS n FROM accounts WHERE username_lower = ?")
      .bind(name.toLowerCase())
      .first<{ n: number }>();
    expect(rows!.n).toBe(1);
  });

  it("the phone sending a sync again while the first is still running applies each action once", async () => {
    const u = await awakenedUser();
    const me = (await call("/v1/me", { token: u.accessToken })).body!;
    const quest = ((await call("/v1/quests", { token: u.accessToken })).body!.quests as Quest[])[0]!;
    const e = quest.exercises[0]!;
    const ops = [
      ...e.amounts.map((amount, setIndex) => ({
        opId: crypto.randomUUID(),
        type: "set_done",
        date: quest.date,
        position: e.position,
        setIndex,
        amount,
      })),
      { opId: crypto.randomUUID(), type: "exercise_rated", date: quest.date, position: e.position, rating: "okay" },
    ];
    let first: { status: number; body: Record<string, unknown> | null } | undefined;
    // Both requests found none of the ops applied; the other one stores them all just before this one's first.
    const spy = spyD1(env.DB, async (sql) => {
      if (first || !sql.some((q) => q.includes("INSERT INTO sync_ops"))) return;
      first = await call("/v1/sync", { token: u.accessToken, body: { ops } });
    });
    const r = await requestWith(spy.db, "/v1/sync", u.accessToken, { ops });
    expect(first!.status).toBe(200);
    expect(first!.body!.applied).toEqual(ops.map((o) => o.opId));
    expect(r.status).toBe(200);
    // Its first op answers as a replay; the rest wait for the phone's next request, which replays them.
    expect(r.body.applied).toEqual([ops[0]!.opId]);
    expect(r.body.skipped).toEqual([]);
    const again = await call("/v1/sync", { token: u.accessToken, body: { ops } });
    expect(again.body!.applied).toEqual(ops.map((o) => o.opId));
    const xp = await env.DB.prepare("SELECT COUNT(*) AS n FROM xp_events WHERE user_id = ? AND source = 'exercise'")
      .bind(me.userId)
      .first<{ n: number }>();
    expect(xp!.n).toBe(1);
  });

  it("a set stored while the day's quest is being rebuilt keeps its quest", async () => {
    const u = await awakenedUser();
    const me = (await call("/v1/me", { token: u.accessToken })).body!;
    type Stored = Quest & { id: string; exercises: { position: number; amounts: number[]; done: (number | null)[] }[] };
    const today = async (token: string) => ((await call("/v1/quests", { token })).body!.quests as Stored[])[0]!;
    const quest = await today(u.accessToken);
    // The quest is out of date (a settings change moved the state on), so the next read rebuilds it.
    await env.DB.prepare("UPDATE player_stats SET state_version = state_version + 1 WHERE user_id = ?")
      .bind(me.userId)
      .run();
    const e = quest.exercises[0]!;
    const set = {
      opId: crypto.randomUUID(),
      type: "set_done",
      date: quest.date,
      questId: quest.id,
      position: e.position,
      setIndex: 0,
      amount: e.amounts[0]!,
    };
    let synced = false;
    // The read decided to rebuild; the phone's set lands on the old quest just before the new one is stored.
    const spy = spyD1(env.DB, async (sql) => {
      if (synced || !sql.some((q) => q.includes("INSERT INTO daily_quests"))) return;
      synced = true;
      const r = await call("/v1/sync", { token: u.accessToken, body: { ops: [set] } });
      expect(r.body!.applied).toEqual([set.opId]);
    });
    const r = await requestWith(spy.db, "/v1/quests", u.accessToken);
    expect(synced).toBe(true);
    expect(r.status).toBe(200);
    const answered = (r.body.quests as Stored[])[0]!;
    expect(answered.id).toBe(quest.id);
    expect(answered.exercises[0]!.done[0]).toBe(e.amounts[0]);
    expect((await today(u.accessToken)).exercises[0]!.done[0]).toBe(e.amounts[0]);
  });
});
