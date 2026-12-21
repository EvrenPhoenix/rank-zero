import { beforeEach, describe, expect, it } from "vitest";
import { utcOffsetMinutes } from "../src/lib/time";
import { bandOf, MATCH_WAIT_MS } from "../src/services/match";
import { requestWith, spyD1 } from "./d1-spy";
import { awakenedUser, call, env, signIn } from "./helpers";

type User = { accessToken: string };
type Party = { id: string; matched: boolean; members: { userId: string; role: string }[]; inviteCode: string };

const idOf = async (u: User) => (await call("/v1/me", { token: u.accessToken })).body!.userId as string;
const find = (u: User) => call("/v1/party/match", { method: "POST", token: u.accessToken });
const party = async (u: User) => (await call("/v1/party", { token: u.accessToken })).body!;
const sql = (q: string, ...args: unknown[]) =>
  env.DB.prepare(q)
    .bind(...args)
    .run();

// Matchmaking looks at everyone waiting, so each test starts with an empty queue and no open matched parties.
beforeEach(async () => {
  await env.DB.batch([
    env.DB.prepare("DELETE FROM match_queue"),
    env.DB.prepare("UPDATE parties SET match_band = NULL"),
  ]);
});

describe("matchmaking rules", () => {
  it("bands ranks: F–E–D, C–B, A–S", () => {
    expect(["F", "E", "D", "C", "B", "A", "S"].map(bandOf)).toEqual(["ED", "ED", "ED", "CB", "CB", "AS", "AS"]);
  });

  it("reads UTC offsets with daylight saving", () => {
    expect(utcOffsetMinutes("Europe/Berlin", Date.UTC(2026, 6, 1, 12))).toBe(120);
    expect(utcOffsetMinutes("America/New_York", Date.UTC(2026, 0, 15, 12))).toBe(-300);
    expect(utcOffsetMinutes("Asia/Kolkata", Date.UTC(2026, 0, 15, 23, 50))).toBe(330);
    expect(utcOffsetMinutes("UTC")).toBe(0);
  });
});

describe("find a party", () => {
  it("is for awakened Challengers who are surely 18+ and not in a party", async () => {
    expect((await call("/v1/party/match", { method: "POST" })).status).toBe(401);
    expect((await find(await signIn())).status).toBe(409);
    const young = await awakenedUser();
    await sql("UPDATE users SET birth_year = ? WHERE id = ?", new Date().getUTCFullYear() - 18, await idOf(young));
    expect((await find(young)).status).toBe(403);
    const inParty = await awakenedUser();
    await call("/v1/party", { method: "POST", token: inParty.accessToken });
    expect((await find(inParty)).status).toBe(409);
  });

  it("waits, then matches the next Challenger nearby; the first one leads; chat is signals only", async () => {
    const a = await awakenedUser();
    const b = await awakenedUser();
    const first = await find(a);
    expect(first.body).toMatchObject({ status: "waiting", party: null });
    const waiting = await party(a);
    expect(waiting.party).toBeNull();
    expect(Date.parse(waiting.matchingSince)).toBeGreaterThan(Date.now() - 60_000);
    // Searching again keeps your place.
    expect((await find(a)).body!.waitingSince).toBe(first.body!.waitingSince);

    const second = await find(b);
    expect(second.status).toBe(200);
    expect(second.body!.status).toBe("matched");
    const p = second.body!.party as Party;
    expect(p.matched).toBe(true);
    expect(p.members.map((m) => m.userId)).toEqual([await idOf(a), await idOf(b)]);
    expect(p.members[0]!.role).toBe("leader");
    const seen = await party(a);
    expect(seen.party.id).toBe(p.id);
    expect(seen.matchingSince).toBeNull();
    expect((await env.DB.prepare("SELECT COUNT(*) AS n FROM match_queue").first<{ n: number }>())!.n).toBe(0);

    // Strangers: signals only, even though both are adults.
    const chat = await call("/v1/party/chat", { token: a.accessToken });
    expect(chat.body!.mode).toBe("signals");
    const text = await call("/v1/party/chat", { token: a.accessToken, body: { clientId: "c-000001", text: "hi" } });
    expect(text.status).toBe(403);
  });

  it("fills an open matched party before making a new one, up to five", async () => {
    const users = await Promise.all([1, 2, 3, 4, 5, 6].map(() => awakenedUser()));
    await find(users[0]!);
    const made = (await find(users[1]!)).body!.party as Party;
    for (const u of users.slice(2, 5)) expect((await find(u)).body!.party.id).toBe(made.id);
    // Full: the sixth waits.
    expect((await find(users[5]!)).body!.status).toBe("waiting");
  });

  it("keeps rank bands, far time zones and blocks apart", async () => {
    const a = await awakenedUser();
    await find(a);
    const stronger = await awakenedUser();
    await sql("UPDATE player_stats SET rank = 'C' WHERE user_id = ?", await idOf(stronger));
    expect((await find(stronger)).body!.status).toBe("waiting");
    const far = await awakenedUser();
    await sql("UPDATE users SET timezone = 'Asia/Tokyo' WHERE id = ?", await idOf(far));
    expect((await find(far)).body!.status).toBe("waiting");
    const blocked = await awakenedUser();
    await call(`/v1/blocks/${await idOf(blocked)}`, { method: "PUT", token: a.accessToken });
    expect((await find(blocked)).body!.status).toBe("waiting");
    // Someone close by and unblocked gets a.
    const near = await awakenedUser();
    await sql("UPDATE users SET timezone = 'Europe/London' WHERE id = ?", await idOf(near));
    const r = await find(near);
    expect(r.body!.status).toBe("matched");
    expect(r.body!.party.members.map((m: { userId: string }) => m.userId)).toContain(await idOf(a));
  });

  it("gives a claimed Challenger their place back when the party can't be made", async () => {
    // The searcher claims B from the queue; before the party is written, someone joins another party.
    const raceWith = async (searcher: User, joiner: () => Promise<string>) => {
      let staged = false;
      const { db } = spyD1(env.DB, async (stmts) => {
        if (staged || !stmts.some((q) => q.includes("INSERT INTO parties"))) return;
        staged = true;
        const host = await awakenedUser();
        const p = (await call("/v1/party", { method: "POST", token: host.accessToken })).body!.party as Party;
        await sql(
          "INSERT INTO party_members (party_id, user_id, role, joined_at) VALUES (?, ?, 'member', ?)",
          p.id,
          await joiner(),
          Date.now(),
        );
      });
      return requestWith(db, "/v1/party/match", searcher.accessToken, {});
    };

    // The searcher joined a party meanwhile: B keeps their place (and wait), the searcher is told.
    const a = await awakenedUser();
    const b = await awakenedUser();
    await find(b);
    const since = (await party(b)).matchingSince;
    const mine = await raceWith(a, () => idOf(a));
    expect(mine.status).toBe(409);
    expect((await party(b)).matchingSince).toBe(since);
    await sql("DELETE FROM match_queue");

    // The claimed Challenger joined a party meanwhile: they aren't queued again, the searcher waits.
    const c = await awakenedUser();
    const d = await awakenedUser();
    await find(d);
    const theirs = await raceWith(c, () => idOf(d));
    expect(theirs.status).toBe(200);
    expect(theirs.body.status).toBe("waiting");
    expect((await party(d)).matchingSince).toBeNull();
    expect((await party(c)).matchingSince).not.toBeNull();
  });

  it("forgets waits older than a week and lets you stop looking", async () => {
    const a = await awakenedUser();
    await find(a);
    await sql(
      "UPDATE match_queue SET created_at = ? WHERE user_id = ?",
      Date.now() - MATCH_WAIT_MS - 1000,
      await idOf(a),
    );
    expect((await party(a)).matchingSince).toBeNull();
    expect((await find(await awakenedUser())).body!.status).toBe("waiting");

    const b = await awakenedUser();
    await call("/v1/party/match", { method: "DELETE", token: b.accessToken });
    await find(b);
    expect((await call("/v1/party/match", { method: "DELETE", token: b.accessToken })).status).toBe(204);
    expect((await party(b)).matchingSince).toBeNull();
  });

  it("keeps minors out of matched parties, even with the invite code", async () => {
    const a = await awakenedUser();
    await find(a);
    const p = (await find(await awakenedUser())).body!.party as Party;
    const young = await awakenedUser();
    await sql("UPDATE users SET birth_year = ? WHERE id = ?", new Date().getUTCFullYear() - 15, await idOf(young));
    const r = await call("/v1/party/join", { token: young.accessToken, body: { code: p.inviteCode } });
    expect(r.status).toBe(403);
  });

  it("drops a deleted account from the queue and includes the wait in the export", async () => {
    const a = await awakenedUser();
    await find(a);
    const exp = (await call("/v1/me/export", { token: a.accessToken })).body!;
    expect(exp.match_queue).toHaveLength(1);
    const { reauthWithPasskey } = await import("./helpers");
    const delGrant = await reauthWithPasskey(a.accessToken, a.passkeyDevice, "delete_account");
    await call("/v1/me", { method: "DELETE", token: a.accessToken, headers: { "x-reauth-token": delGrant } });
    expect((await env.DB.prepare("SELECT COUNT(*) AS n FROM match_queue").first<{ n: number }>())!.n).toBe(0);
  });
});
