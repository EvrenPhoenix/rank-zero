import { describe, expect, it } from "vitest";
import { addMember, newInviteCode, normalizeCode, PARTY_MAX } from "../src/services/party";
import { awakenedUser, call, env, signIn } from "./helpers";

type Party = {
  id: string;
  inviteCode: string | null;
  inviteExpiresAt: string | null;
  maxMembers: number;
  members: { userId: string; username: string; role: string; today: string }[];
};

const getParty = async (token: string) => (await call("/v1/party", { token })).body!.party as Party | null;

async function newParty() {
  const leader = await awakenedUser();
  const r = await call("/v1/party", { method: "POST", token: leader.accessToken });
  expect(r.status).toBe(201);
  return { leader, party: r.body!.party as Party };
}

describe("invite codes", () => {
  it("are 8 symbols without look-alikes", () => {
    for (let i = 0; i < 200; i++) expect(newInviteCode()).toMatch(/^[ABCDEFGHJKMNPQRSTUVWXYZ23456789]{8}$/);
  });

  it("accept any case, spaces and dashes", () => {
    expect(normalizeCode(" abcd-efgh ")).toBe("ABCDEFGH");
  });
});

describe("parties", () => {
  it("need sign-in and a finished Awakening", async () => {
    expect((await call("/v1/party")).status).toBe(401);
    const fresh = await signIn();
    const r = await call("/v1/party", { method: "POST", token: fresh.accessToken });
    expect(r.status).toBe(409);
  });

  it("are created with the creator as leader and a live invite code", async () => {
    const { leader, party } = await newParty();
    expect(party.members).toHaveLength(1);
    expect(party.members[0]!.role).toBe("leader");
    expect(party.maxMembers).toBe(PARTY_MAX);
    expect(party.inviteCode).toMatch(/^[A-Z2-9]{8}$/);
    expect(Date.parse(party.inviteExpiresAt!)).toBeGreaterThan(Date.now() + 6 * 24 * 3600 * 1000);
    expect((await getParty(leader.accessToken))!.id).toBe(party.id);
    // One party per Challenger.
    expect((await call("/v1/party", { method: "POST", token: leader.accessToken })).status).toBe(409);
  });

  it("are joined with the code (typed loosely) and show only the game card", async () => {
    const { leader, party } = await newParty();
    const friend = await awakenedUser();
    const typed = `${party.inviteCode!.slice(0, 4).toLowerCase()}-${party.inviteCode!.slice(4)}`;
    const r = await call("/v1/party/join", { token: friend.accessToken, body: { code: typed } });
    expect(r.status).toBe(200);
    const seen = await getParty(leader.accessToken);
    expect(seen!.members.map((m) => m.role)).toEqual(["leader", "member"]);
    for (const m of seen!.members) {
      expect(Object.keys(m).sort()).toEqual(
        ["avatarId", "level", "rank", "role", "streak", "titleId", "today", "userId", "username"].sort(),
      );
      // awakenedUser makes today a training day and nothing is done yet.
      expect(m.today).toBe("open");
    }
    // Already in a party: can't join another.
    const other = await newParty();
    expect(
      (await call("/v1/party/join", { token: friend.accessToken, body: { code: other.party.inviteCode } })).status,
    ).toBe(409);
  });

  it("reject unknown codes and stop at five members", async () => {
    const stranger = await awakenedUser();
    expect((await call("/v1/party/join", { token: stranger.accessToken, body: { code: "ZZZZ2222" } })).status).toBe(
      404,
    );

    const { party } = await newParty();
    for (let i = 1; i < PARTY_MAX; i++) {
      const u = await awakenedUser();
      expect((await call("/v1/party/join", { token: u.accessToken, body: { code: party.inviteCode } })).status).toBe(
        200,
      );
    }
    const sixth = await awakenedUser();
    const full = await call("/v1/party/join", { token: sixth.accessToken, body: { code: party.inviteCode } });
    expect(full.status).toBe(409);
    expect(full.body!.error.message).toContain("full");
  });

  it("let only the leader renew the code, and the old code stops working", async () => {
    const { leader, party } = await newParty();
    const member = await awakenedUser();
    await call("/v1/party/join", { token: member.accessToken, body: { code: party.inviteCode } });
    expect((await call("/v1/party/invite", { method: "POST", token: member.accessToken })).status).toBe(403);
    const renewed = await call("/v1/party/invite", { method: "POST", token: leader.accessToken });
    expect(renewed.status).toBe(200);
    expect(renewed.body!.party.inviteCode).not.toBe(party.inviteCode);
    const late = await awakenedUser();
    expect((await call("/v1/party/join", { token: late.accessToken, body: { code: party.inviteCode } })).status).toBe(
      404,
    );
  });

  it("hide an expired code and refuse it", async () => {
    const { leader, party } = await newParty();
    await env.DB.prepare("UPDATE parties SET invite_expires_at = ? WHERE id = ?")
      .bind(Date.now() - 1, party.id)
      .run();
    expect((await getParty(leader.accessToken))!.inviteCode).toBeNull();
    const late = await awakenedUser();
    expect((await call("/v1/party/join", { token: late.accessToken, body: { code: party.inviteCode } })).status).toBe(
      404,
    );
  });

  it("let the leader remove a member, but not by a member", async () => {
    const { leader, party } = await newParty();
    const a = await awakenedUser();
    const b = await awakenedUser();
    for (const u of [a, b]) await call("/v1/party/join", { token: u.accessToken, body: { code: party.inviteCode } });
    const ids = (await getParty(leader.accessToken))!.members.map((m) => m.userId);
    expect((await call(`/v1/party/members/${ids[0]}`, { method: "DELETE", token: a.accessToken })).status).toBe(403);
    const r = await call(`/v1/party/members/${ids[2]}`, { method: "DELETE", token: leader.accessToken });
    expect(r.status).toBe(200);
    expect(r.body!.party.members).toHaveLength(2);
    expect(await getParty(b.accessToken)).toBeNull();
  });

  it("hand over to the longest-standing member when the leader leaves; the last one out ends it", async () => {
    const { leader, party } = await newParty();
    const first = await awakenedUser();
    const second = await awakenedUser();
    for (const u of [first, second])
      await call("/v1/party/join", { token: u.accessToken, body: { code: party.inviteCode } });
    const firstId = (await getParty(first.accessToken))!.members[1]!.userId;

    expect((await call("/v1/party/leave", { method: "POST", token: leader.accessToken })).status).toBe(204);
    expect(await getParty(leader.accessToken)).toBeNull();
    const after = await getParty(first.accessToken);
    expect(after!.members.find((m) => m.role === "leader")!.userId).toBe(firstId);

    await call("/v1/party/leave", { method: "POST", token: first.accessToken });
    await call("/v1/party/leave", { method: "POST", token: second.accessToken });
    const left = await env.DB.prepare("SELECT COUNT(*) AS n FROM parties WHERE id = ?")
      .bind(party.id)
      .first<{ n: number }>();
    expect(left!.n).toBe(0);
  });

  it("let nobody into a party its last member just left (no error, no stray member)", async () => {
    // A join reads the code, then the last member leaves and the party is deleted, then the join inserts.
    const { leader, party } = await newParty();
    const joiner = await awakenedUser();
    const joinerId = (await call("/v1/me", { token: joiner.accessToken })).body!.userId as string;
    expect((await call("/v1/party/leave", { method: "POST", token: leader.accessToken })).status).toBe(204);

    expect(await addMember(env.DB, party.id, joinerId)).toBe("gone");
    const stray = await env.DB.prepare("SELECT COUNT(*) AS n FROM party_members WHERE user_id = ?")
      .bind(joinerId)
      .first<{ n: number }>();
    expect(stray!.n).toBe(0);
    expect(await getParty(joiner.accessToken)).toBeNull();
  });

  it("drop a deleted account at once and include membership in the export", async () => {
    const { leader, party } = await newParty();
    const member = await awakenedUser();
    await call("/v1/party/join", { token: member.accessToken, body: { code: party.inviteCode } });
    const exported = await call("/v1/me/export", { token: member.accessToken });
    expect(exported.body!.party_members).toHaveLength(1);

    const { reauthWithPasskey } = await import("./helpers");
    const delGrant = await reauthWithPasskey(leader.accessToken, leader.passkeyDevice, "delete_account");
    expect(
      (await call("/v1/me", { method: "DELETE", token: leader.accessToken, headers: { "x-reauth-token": delGrant } }))
        .status,
    ).toBe(204);
    const seen = await getParty(member.accessToken);
    expect(seen!.members).toHaveLength(1);
    expect(seen!.members[0]!.role).toBe("leader");
  });
});
