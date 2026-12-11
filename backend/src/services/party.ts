/**
 * Parties (ADR-0014): 2–5 Challengers, one party each, joined with an invite code.
 * Members see each other's game card only: username, sigil, rank, level, streak,
 * equipped title and whether today's quest is done. Never check-ins, pain,
 * exercises, birth year or email.
 */
import { gameConfig as cfg, isoWeekday } from "../domain/game";
import { uuid } from "../lib/auth/crypto";
import { AppError } from "../lib/errors";
import { localDate } from "../lib/time";
import { isAdult } from "./age";
import { getSettings, getTimezone } from "./player";
import { onMemberJoined, riftView, type RiftView } from "./rift";
import { buildStatus } from "./status";

export const PARTY_MAX = 5;
export const INVITE_TTL_MS = 7 * 24 * 60 * 60 * 1000;
/** No look-alikes (I, L, O, 0, 1): codes get read out and typed by hand. */
const CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
const CODE_LENGTH = 8;

export type MemberToday = "done" | "open" | "rest";

export interface PartyMemberView {
  userId: string;
  username: string;
  avatarId: string;
  role: "leader" | "member";
  rank: string;
  level: number;
  streak: number;
  titleId: string | null;
  today: MemberToday;
}

export interface PartyView {
  id: string;
  inviteCode: string | null;
  inviteExpiresAt: string | null;
  maxMembers: number;
  members: PartyMemberView[];
  rift: RiftView;
  /** Made by matchmaking (strangers): signals-only chat. */
  matched: boolean;
}

/** A random invite code; rejection sampling keeps every symbol equally likely. */
export function newInviteCode(): string {
  const limit = 256 - (256 % CODE_ALPHABET.length);
  let code = "";
  while (code.length < CODE_LENGTH) {
    for (const b of crypto.getRandomValues(new Uint8Array(CODE_LENGTH * 2))) {
      if (b < limit && code.length < CODE_LENGTH) code += CODE_ALPHABET[b % CODE_ALPHABET.length];
    }
  }
  return code;
}

/** What people type: any case, spaces or dashes ("abcd-efgh"). */
export function normalizeCode(input: string): string {
  return input.toUpperCase().replace(/[\s-]/g, "");
}

export async function getMembership(db: D1Database, userId: string) {
  return db
    .prepare("SELECT party_id AS partyId, role FROM party_members WHERE user_id = ?")
    .bind(userId)
    .first<{ partyId: string; role: "leader" | "member" }>();
}

export async function requireReady(db: D1Database, userId: string) {
  const profile = await db.prepare("SELECT 1 AS ok FROM profiles WHERE user_id = ?").bind(userId).first();
  const settings = await getSettings(db, userId);
  if (!profile || !settings?.startDate) throw new AppError("conflict", "Finish your Awakening first.");
}

export async function requireNoParty(db: D1Database, userId: string) {
  if (await getMembership(db, userId)) throw new AppError("conflict", "You're already in a party. Leave it first.");
}

const isUniqueError = (e: unknown, what: string) => String(e).includes("UNIQUE") && String(e).includes(what);

/** Writes a fresh invite code for the party, retrying on the (rare) clash with another party's code. */
async function writeInvite(
  db: D1Database,
  partyId: string,
  now: number,
  insert?: (code: string) => D1PreparedStatement[],
) {
  for (let attempt = 0; ; attempt++) {
    const code = newInviteCode();
    try {
      if (insert) await db.batch(insert(code));
      else
        await db
          .prepare("UPDATE parties SET invite_code = ?, invite_expires_at = ?, updated_at = ? WHERE id = ?")
          .bind(code, now + INVITE_TTL_MS, now, partyId)
          .run();
      return;
    } catch (e) {
      if (attempt < 3 && isUniqueError(e, "invite_code")) continue;
      if (isUniqueError(e, "party_members.user_id"))
        throw new AppError("conflict", "You're already in a party. Leave it first.");
      throw e;
    }
  }
}

export async function createParty(db: D1Database, userId: string): Promise<PartyView> {
  await requireReady(db, userId);
  await requireNoParty(db, userId);
  const id = await insertParty(db, [userId]);
  return loadParty(db, id, userId);
}

/**
 * A new party with its first members (the first leads) and a fresh invite code.
 * Matchmaking passes the band and UTC offset it matched on. Members leave the match queue.
 */
export async function insertParty(
  db: D1Database,
  userIds: string[],
  match?: { band: string; offset: number },
): Promise<string> {
  const id = uuid();
  const now = Date.now();
  await writeInvite(db, id, now, (code) => [
    db
      .prepare(
        `INSERT INTO parties (id, invite_code, invite_expires_at, created_at, updated_at, match_band, match_offset)
         VALUES (?, ?, ?, ?, ?, ?, ?)`,
      )
      .bind(id, code, now + INVITE_TTL_MS, now, now, match?.band ?? null, match?.offset ?? null),
    ...userIds.map((u, i) =>
      db
        .prepare("INSERT INTO party_members (party_id, user_id, role, joined_at) VALUES (?, ?, ?, ?)")
        .bind(id, u, i === 0 ? "leader" : "member", now + i),
    ),
    ...userIds.map((u) => db.prepare("DELETE FROM match_queue WHERE user_id = ?").bind(u)),
  ]);
  return id;
}

export async function joinParty(db: D1Database, userId: string, rawCode: string): Promise<PartyView> {
  await requireReady(db, userId);
  await requireNoParty(db, userId);
  const now = Date.now();
  const party = await db
    .prepare(
      "SELECT id, match_band IS NOT NULL AS matched FROM parties WHERE invite_code = ? AND invite_expires_at > ?",
    )
    .bind(normalizeCode(rawCode), now)
    .first<{ id: string; matched: number }>();
  // Same answer for unknown and expired codes: nothing to learn by guessing.
  if (!party) throw new AppError("not_found", "That invite code isn't valid. Ask for a new one.");
  // A matched party is strangers: 18+ only, however you got its code.
  if (party.matched && !(await isAdult(db, userId)))
    throw new AppError("forbidden", "This party was matched with strangers, so it's for Challengers 18 and over.");
  if (!(await addMember(db, party.id, userId))) throw new AppError("conflict", "That party is full.");
  return loadParty(db, party.id, userId);
}

/** Adds a member if there's a seat (false when full); they leave the match queue. */
export async function addMember(db: D1Database, partyId: string, userId: string): Promise<boolean> {
  const now = Date.now();
  let added: D1Result;
  try {
    // Conditional insert: D1 runs writes one at a time, so two joins can't both take the last seat.
    added = await db
      .prepare(
        `INSERT INTO party_members (party_id, user_id, role, joined_at)
         SELECT ?1, ?2, 'member', ?3 WHERE (SELECT COUNT(*) FROM party_members WHERE party_id = ?1) < ?4`,
      )
      .bind(partyId, userId, now, PARTY_MAX)
      .run();
  } catch (e) {
    if (isUniqueError(e, "party_members.user_id"))
      throw new AppError("conflict", "You're already in a party. Leave it first.");
    throw e;
  }
  if (!added.meta.changes) return false;
  await db.prepare("DELETE FROM match_queue WHERE user_id = ?").bind(userId).run();
  await onMemberJoined(db, partyId, userId);
  return true;
}

/**
 * Leaves the party. A leader who leaves hands over to the longest-standing member;
 * the last one out deletes the party. One batch, so the party is never left without a leader.
 */
export async function leaveParty(db: D1Database, userId: string): Promise<{ partyId: string; ended: boolean } | null> {
  const m = await getMembership(db, userId);
  if (!m) return null;
  const [, , gone] = await db.batch([
    db.prepare("DELETE FROM party_members WHERE user_id = ?").bind(userId),
    db
      .prepare(
        `UPDATE party_members SET role = 'leader'
         WHERE party_id = ?1
           AND user_id = (SELECT user_id FROM party_members WHERE party_id = ?1 ORDER BY joined_at, user_id LIMIT 1)
           AND NOT EXISTS (SELECT 1 FROM party_members WHERE party_id = ?1 AND role = 'leader')`,
      )
      .bind(m.partyId),
    db
      .prepare("DELETE FROM parties WHERE id = ?1 AND NOT EXISTS (SELECT 1 FROM party_members WHERE party_id = ?1)")
      .bind(m.partyId),
  ]);
  return { partyId: m.partyId, ended: gone!.meta.changes > 0 };
}

async function requireLeader(db: D1Database, userId: string) {
  const m = await getMembership(db, userId);
  if (!m) throw new AppError("not_found", "You're not in a party.");
  if (m.role !== "leader") throw new AppError("forbidden", "Only the party leader can do that.");
  return m.partyId;
}

/** New invite code; the old one stops working at once. */
export async function renewInvite(db: D1Database, userId: string): Promise<PartyView> {
  const partyId = await requireLeader(db, userId);
  await writeInvite(db, partyId, Date.now());
  return loadParty(db, partyId, userId);
}

export async function removeMember(db: D1Database, leaderId: string, memberId: string): Promise<PartyView> {
  const partyId = await requireLeader(db, leaderId);
  if (memberId === leaderId) throw new AppError("bad_request", "Use leave to leave your own party.");
  const r = await db
    .prepare("DELETE FROM party_members WHERE party_id = ? AND user_id = ?")
    .bind(partyId, memberId)
    .run();
  if (!r.meta.changes) throw new AppError("not_found", "That Challenger isn't in your party.");
  return loadParty(db, partyId, leaderId);
}

/** Whether a member's quest for their own local today is done, still open, or a rest day. */
async function memberToday(db: D1Database, userId: string): Promise<MemberToday> {
  const today = localDate(await getTimezone(db, userId));
  const settings = await getSettings(db, userId);
  const quest = await db
    .prepare("SELECT kind, completion FROM daily_quests WHERE user_id = ? AND local_date = ?")
    .bind(userId, today)
    .first<{ kind: string; completion: number }>();
  if (quest?.kind === "rest" || (!quest && !settings?.trainingDays.includes(isoWeekday(today)))) return "rest";
  return quest && quest.completion >= cfg.streakMinPercent ? "done" : "open";
}

async function memberView(
  db: D1Database,
  row: { userId: string; role: "leader" | "member" },
): Promise<PartyMemberView> {
  const p = await db
    .prepare("SELECT username, avatar_id AS avatarId, equipped_title_id AS titleId FROM profiles WHERE user_id = ?")
    .bind(row.userId)
    .first<{ username: string; avatarId: string; titleId: string | null }>();
  const status = await buildStatus(db, row.userId, localDate(await getTimezone(db, row.userId)));
  return {
    userId: row.userId,
    username: p?.username ?? "",
    avatarId: p?.avatarId ?? "a01",
    role: row.role,
    rank: status?.rank ?? "E",
    level: status?.level ?? 1,
    streak: status?.streak ?? 0,
    titleId: p?.titleId ?? null,
    today: await memberToday(db, row.userId),
  };
}

export async function loadParty(db: D1Database, partyId: string, viewerId: string): Promise<PartyView> {
  const party = await db
    .prepare(
      "SELECT id, invite_code AS inviteCode, invite_expires_at AS expires, match_band AS band FROM parties WHERE id = ?",
    )
    .bind(partyId)
    .first<{ id: string; inviteCode: string | null; expires: number | null; band: string | null }>();
  if (!party) throw new AppError("not_found", "You're not in a party.");
  const rows = (
    await db
      .prepare("SELECT user_id AS userId, role FROM party_members WHERE party_id = ? ORDER BY joined_at, user_id")
      .bind(partyId)
      .all<{ userId: string; role: "leader" | "member" }>()
  ).results;
  const live = party.expires !== null && party.expires > Date.now();
  return {
    id: party.id,
    inviteCode: live ? party.inviteCode : null,
    inviteExpiresAt: live ? new Date(party.expires!).toISOString() : null,
    maxMembers: PARTY_MAX,
    members: await Promise.all(rows.map((r) => memberView(db, r))),
    rift: await riftView(db, partyId, viewerId),
    matched: party.band !== null,
  };
}

export async function myParty(db: D1Database, userId: string): Promise<PartyView | null> {
  const m = await getMembership(db, userId);
  return m ? loadParty(db, m.partyId, userId) : null;
}
