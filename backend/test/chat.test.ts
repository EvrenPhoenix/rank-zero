import { runDurableObjectAlarm, runInDurableObject } from "cloudflare:test";
import { exports } from "cloudflare:workers";
import { describe, expect, it } from "vitest";
import { type PartyRoom, RETAIN_MS } from "../src/do/party-room";
import { ADULT_YEAR_GAP, cleanText, TEXT_MAX } from "../src/services/chat";
import { awakenedUser, BASE, call, env, newIp } from "./helpers";

type Msg = { id: string; userId: string; kind: "text" | "signal"; body: string; createdAt: number };
type Page = { mode: "text" | "signals"; signals: string[]; messages: Msg[]; nextBefore: number | null };
type User = Awaited<ReturnType<typeof awakenedUser>>;

const userIdOf = async (u: User) => (await call("/v1/me", { token: u.accessToken })).body!.userId as string;
const page = async (u: User, q = "") => (await call(`/v1/party/chat${q}`, { token: u.accessToken })).body as Page;
const send = (u: User, body: { text?: string; signal?: string }, clientId = crypto.randomUUID()) =>
  call("/v1/party/chat", { token: u.accessToken, body: { clientId, ...body } });

/** A party of `size` awakened adults; returns them leader first, with their ids. */
async function party(size: number) {
  const users: (User & { id: string })[] = [];
  const leader = await awakenedUser();
  const r = await call("/v1/party", { method: "POST", token: leader.accessToken });
  const code = r.body!.party.inviteCode as string;
  users.push({ ...leader, id: await userIdOf(leader) });
  for (let i = 1; i < size; i++) {
    const u = await awakenedUser();
    expect((await call("/v1/party/join", { token: u.accessToken, body: { code } })).status).toBe(200);
    users.push({ ...u, id: await userIdOf(u) });
  }
  return { users, partyId: r.body!.party.id as string, code };
}

const setBirthYear = (userId: string, year: number) =>
  env.DB.prepare("UPDATE users SET birth_year = ? WHERE id = ?").bind(year, userId).run();

/** Opens the live chat socket and collects what arrives. */
async function socket(u: User) {
  const res = await exports.default.fetch(`${BASE}/v1/party/chat/ws`, {
    headers: { upgrade: "websocket", authorization: `Bearer ${u.accessToken}`, "cf-connecting-ip": newIp() },
  });
  expect(res.status).toBe(101);
  const ws = res.webSocket!;
  ws.accept();
  const frames: { type: string; message?: Msg; mode?: string }[] = [];
  let wake: () => void = () => {};
  ws.addEventListener("message", (e) => {
    if (e.data === "pong") return;
    frames.push(JSON.parse(e.data as string));
    wake();
  });
  const closed = new Promise<number>((resolve) => ws.addEventListener("close", (e) => resolve(e.code)));
  /** Waits until `n` frames have arrived. */
  const next = async (n: number) => {
    const until = Date.now() + 3000;
    while (frames.length < n && Date.now() < until) await new Promise<void>((r) => ((wake = r), setTimeout(r, 50)));
    expect(frames.length).toBeGreaterThanOrEqual(n);
    return frames[n - 1]!;
  };
  return { ws, frames, next, closed };
}

describe("chat text rules", () => {
  it("trims, keeps line breaks and refuses links, blanks and long text", () => {
    expect(cleanText("  hi\r\nthere\n\n\n\nok \u0007")).toBe("hi\nthere\n\nok");
    expect(cleanText("done.Now let's go")).toBe("done.Now let's go");
    for (const bad of ["see https://x.y", "www.example.com", "go to evil.com now", "my site abc.xyz/path", "t.me/abc"])
      expect(() => cleanText(bad), bad).toThrow(/Links/);
    expect(() => cleanText("   ")).toThrow();
    expect(() => cleanText("a".repeat(TEXT_MAX + 1))).toThrow(/300/);
    expect(cleanText("💪".repeat(TEXT_MAX))).toHaveLength(TEXT_MAX * 2);
  });
});

describe("party chat", () => {
  it("needs sign-in and a party", async () => {
    expect((await call("/v1/party/chat")).status).toBe(401);
    expect((await call("/v1/blocks")).status).toBe(401);
    const loner = await awakenedUser();
    expect((await call("/v1/party/chat", { token: loner.accessToken })).status).toBe(404);
    expect((await send(loner, { signal: "lets_go" })).status).toBe(404);
  });

  it("lets adults write text and signals; retries with the same clientId are stored once", async () => {
    const { users } = await party(2);
    const [a, b] = users as [User & { id: string }, User & { id: string }];
    const first = await send(a, { text: "  Ready for today? " }, "client-0001");
    expect(first.status).toBe(201);
    expect(first.body!.message).toMatchObject({ userId: a.id, kind: "text", body: "Ready for today?" });
    const again = await send(a, { text: "Ready for today?" }, "client-0001");
    expect(again.body!.message.id).toBe(first.body!.message.id);
    // A second message straight away is too fast.
    expect((await send(a, { signal: "lets_go" })).status).toBe(429);
    expect((await send(b, { signal: "you_got_this" })).status).toBe(201);
    expect((await send(b, { text: "x", signal: "lets_go" })).status).toBe(400);
    expect((await send(b, { signal: "hello" })).status).toBe(400);

    const p = await page(b);
    expect(p.mode).toBe("text");
    expect(p.signals).toEqual(["lets_go", "done_today", "you_got_this", "rest_day"]);
    expect(p.messages.map((m) => m.body)).toEqual(["you_got_this", "Ready for today?"]);
    expect(p.nextBefore).toBeNull();
    const older = await page(b, `?limit=1`);
    expect(older.messages).toHaveLength(1);
    expect((await page(b, `?before=${older.nextBefore}`)).messages.map((m) => m.body)).toEqual(["Ready for today?"]);
  });

  it("is signals only when any member may be under 18, and hides earlier text", async () => {
    const { users } = await party(2);
    const [a, b] = users as [User & { id: string }, User & { id: string }];
    expect((await send(a, { text: "adults only so far" })).status).toBe(201);
    const year = new Date().getUTCFullYear();
    await setBirthYear(b.id, year - ADULT_YEAR_GAP + 1); // could still be 17
    const p = await page(a);
    expect(p.mode).toBe("signals");
    expect(p.messages).toEqual([]);
    expect((await send(b, { text: "hi" })).status).toBe(403);
    expect((await send(b, { signal: "done_today" })).status).toBe(201);
    expect((await page(a)).messages.map((m) => m.body)).toEqual(["done_today"]);
    await setBirthYear(b.id, year - ADULT_YEAR_GAP); // surely 18
    expect((await page(a)).mode).toBe("text");
  });

  it("refuses more than 200 messages a day per person", async () => {
    const { users, partyId } = await party(2);
    const a = users[0]!;
    const stub = env.PARTY_ROOM.get(env.PARTY_ROOM.idFromName(partyId));
    await runInDurableObject(stub, async (_room: PartyRoom, state) => {
      const t = Date.now() - 3600_000;
      for (let i = 0; i < 200; i++)
        state.storage.sql.exec(
          "INSERT INTO messages (id, client_id, user_id, kind, body, created_at) VALUES (?, ?, ?, 'signal', 'lets_go', ?)",
          `m${i}`,
          `c${i}`,
          a.id,
          t + i,
        );
    });
    const r = await send(a, { signal: "lets_go" });
    expect(r.status).toBe(429);
    expect(r.body!.error.message).toMatch(/200/);
  });

  it("hides blocked Challengers in history and live, and keeps reports", async () => {
    const { users } = await party(3);
    const [a, b, c] = users as [User & { id: string }, User & { id: string }, User & { id: string }];
    expect((await call(`/v1/blocks/${b.id}`, { method: "PUT", token: a.accessToken })).status).toBe(204);
    expect((await call(`/v1/blocks/${a.id}`, { method: "PUT", token: a.accessToken })).status).toBe(400);
    expect((await call(`/v1/blocks/nobody`, { method: "PUT", token: a.accessToken })).status).toBe(404);
    const blocks = (await call("/v1/blocks", { token: a.accessToken })).body!.blocks;
    expect(blocks).toEqual([{ userId: b.id, username: expect.any(String), createdAt: expect.any(Number) }]);

    const sa = await socket(a);
    const sc = await socket(c);
    const fromB = (await send(b, { text: "hello all" })).body!.message as Msg;
    expect((await sc.next(1)).message!.id).toBe(fromB.id);
    const fromC = (await send(c, { signal: "lets_go" })).body!.message as Msg;
    expect((await sa.next(1)).message!.id).toBe(fromC.id); // b's message never reached a
    expect((await page(a)).messages.map((m) => m.userId)).toEqual([c.id]);
    expect((await page(c)).messages.map((m) => m.userId)).toEqual([c.id, b.id]);

    // Report: a copy is kept, once per reporter; not your own message.
    const report = (id: string, by: User) =>
      call(`/v1/party/chat/${id}/report`, { token: by.accessToken, body: { reason: "harassment" } });
    expect((await report(fromB.id, c)).status).toBe(204);
    expect((await report(fromB.id, c)).status).toBe(204);
    expect((await report(fromC.id, c)).status).toBe(400);
    expect((await report("missing", c)).status).toBe(404);
    const rows = (
      await env.DB.prepare("SELECT reported_id, body, reason, status FROM reports WHERE reporter_id = ?")
        .bind(c.id)
        .all()
    ).results;
    expect(rows).toEqual([{ reported_id: b.id, body: "hello all", reason: "harassment", status: "open" }]);

    expect((await call(`/v1/blocks/${b.id}`, { method: "DELETE", token: a.accessToken })).status).toBe(204);
    expect((await page(a)).messages).toHaveLength(2);
    sa.ws.close();
    sc.ws.close();
  });

  it("tells open sockets when the mode changes, closes a leaver's socket, and ends with the party", async () => {
    const { users, code } = await party(2);
    const [a, b] = users as [User & { id: string }, User & { id: string }];
    const sa = await socket(a);
    const sb = await socket(b);
    const minor = await awakenedUser();
    await setBirthYear(await userIdOf(minor), new Date().getUTCFullYear() - 15);
    await call("/v1/party/join", { token: minor.accessToken, body: { code } });
    expect(await sa.next(1)).toEqual({ type: "mode", mode: "signals" });
    // Keep-alive.
    const pong = new Promise<string>((resolve) =>
      sa.ws.addEventListener("message", (e) => e.data === "pong" && resolve(e.data)),
    );
    sa.ws.send("ping");
    expect(await pong).toBe("pong");
    // Live text no longer reaches anyone once the party is on signals.
    expect((await send(a, { text: "hi" })).status).toBe(403);

    await call("/v1/party/leave", { method: "POST", token: minor.accessToken });
    expect(await sa.next(2)).toEqual({ type: "mode", mode: "text" });
    await call("/v1/party/leave", { method: "POST", token: b.accessToken });
    expect(await sb.closed).toBe(4001);
    await call("/v1/party/leave", { method: "POST", token: a.accessToken });
    expect(await sa.closed).toBe(4002);
  });

  it("enforces block and unblock immediately on open WebSockets", async () => {
    const { users } = await party(2);
    const [a, b] = users as [User & { id: string }, User & { id: string }];
    const sa = await socket(a);
    // Mixed-case Upgrade header works too (RFC 6455).
    const sbRes = await exports.default.fetch(`${BASE}/v1/party/chat/ws`, {
      headers: { Upgrade: "WebSocket", authorization: `Bearer ${b.accessToken}`, "cf-connecting-ip": newIp() },
    });
    expect(sbRes.status).toBe(101);
    sbRes.webSocket!.accept();

    expect((await call(`/v1/blocks/${b.id}`, { method: "PUT", token: a.accessToken })).status).toBe(204);
    expect((await send(b, { signal: "lets_go" })).status).toBe(201);
    const c = (await send(a, { signal: "done_today" })).body!.message as Msg;
    expect((await sa.next(1)).message!.id).toBe(c.id); // b's signal never reached open socket

    expect((await call(`/v1/blocks/${b.id}`, { method: "DELETE", token: a.accessToken })).status).toBe(204);
    await new Promise((r) => setTimeout(r, 2100)); // chat allows one message every 2 seconds per Challenger
    const resumedRes = await send(b, { signal: "you_got_this" });
    expect(resumedRes.status).toBe(201);
    const resumed = resumedRes.body!.message as Msg;
    expect((await sa.next(2)).message!.id).toBe(resumed.id); // unblocked resumes live delivery
    sa.ws.close();
    sbRes.webSocket!.close();
  });

  it("refuses a socket without sign-in, party or upgrade", async () => {
    const loner = await awakenedUser();
    const r = await exports.default.fetch(`${BASE}/v1/party/chat/ws`, {
      headers: { upgrade: "websocket", authorization: `Bearer ${loner.accessToken}`, "cf-connecting-ip": newIp() },
    });
    expect(r.status).toBe(404);
    const { users } = await party(2);
    expect((await call("/v1/party/chat/ws", { token: users[0]!.accessToken })).status).toBe(400);
    const anon = await exports.default.fetch(`${BASE}/v1/party/chat/ws`, {
      headers: { upgrade: "websocket", "cf-connecting-ip": newIp() },
    });
    expect(anon.status).toBe(401);
  });

  it("exports your messages and deletes them with your account", async () => {
    const { users } = await party(2);
    const [a, b] = users as [User & { id: string }, User & { id: string }];
    await send(a, { text: "mine" });
    await send(b, { text: "theirs" });
    await call(`/v1/blocks/${b.id}`, { method: "PUT", token: a.accessToken });
    const exp = (await call("/v1/me/export", { token: a.accessToken })).body!;
    expect(exp.chat_messages.map((m: Msg) => m.body)).toEqual(["mine"]);
    expect(exp.blocks).toHaveLength(1);

    const { reauthWithPasskey } = await import("./helpers");
    const delGrant = await reauthWithPasskey(a.accessToken, a.passkeyDevice, "delete_account");
    expect(
      (await call("/v1/me", { method: "DELETE", token: a.accessToken, headers: { "x-reauth-token": delGrant } }))
        .status,
    ).toBe(204);
    expect((await page(b)).messages.map((m) => m.body)).toEqual(["theirs"]);
  });

  it("keeps messages 30 days even in a quiet party", async () => {
    const { users, partyId } = await party(2);
    const [a, b] = users as [User & { id: string }, User & { id: string }];
    const fresh = (await send(a, { text: "fresh" })).body!.message as Msg;
    const stub = env.PARTY_ROOM.get(env.PARTY_ROOM.idFromName(partyId));
    const addOld = (id: string) =>
      runInDurableObject(stub, async (_room: PartyRoom, state) => {
        state.storage.sql.exec(
          "INSERT INTO messages (id, client_id, user_id, kind, body, created_at) VALUES (?, ?, ?, 'text', 'old', ?)",
          id,
          `c-${id}`,
          a.id,
          Date.now() - RETAIN_MS - 1000,
        );
      });
    const stored = () =>
      runInDurableObject(stub, async (_room: PartyRoom, state) => ({
        bodies: state.storage.sql
          .exec<{ body: string }>("SELECT body FROM messages")
          .toArray()
          .map((r) => r.body),
        alarm: await state.storage.getAlarm(),
      }));

    // The first message set the alarm for its own 30th day.
    expect((await stored()).alarm).toBe(fresh.createdAt + RETAIN_MS);

    // Nobody posts or reads: the alarm deletes what is past 30 days and waits for the next one.
    await addOld("old1");
    expect(await runDurableObjectAlarm(stub)).toBe(true);
    expect(await stored()).toEqual({ bodies: ["fresh"], alarm: fresh.createdAt + RETAIN_MS });

    // A read never shows an old message, and deletes it.
    await addOld("old2");
    expect((await page(b)).messages.map((m) => m.body)).toEqual(["fresh"]);
    expect((await stored()).bodies).toEqual(["fresh"]);
  });
});
