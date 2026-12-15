/**
 * Parties (ADR-0014): 2–5 Challengers, one party each, joined with an invite code.
 * Members see each other's game card only: username, sigil, rank, level, streak,
 * equipped title and whether today's quest is done. Never check-ins, pain,
 * exercises, birth year or email.
 */
import { bundledProgression } from "../config/game-config";
import { addDays, gameConfig as cfg, isoWeekday, type DayRecord, type Limitation } from "../domain/game";
import { levelForTotalXp } from "../domain/leveling";
import { uuid } from "../lib/auth/crypto";
import { AppError } from "../lib/errors";
import { localDate } from "../lib/time";
import { isAdult } from "./age";
import {
  getSettings,
  getTimezone,
  HISTORY_DAYS,
  historyRead,
  readAlone,
  readTogether,
  streakThrough,
  type Read,
} from "./player";
import { insertRift, onMemberJoined, riftHp, riftViewRead, weekStartOf, type RiftView } from "./rift";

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
  const seat = await addMember(db, party.id, userId);
  // Its last member left after the code was read: the party is gone, so the code is too.
  if (seat === "gone") throw new AppError("not_found", "That invite code isn't valid. Ask for a new one.");
  if (seat === "full") throw new AppError("conflict", "That party is full.");
  return loadParty(db, party.id, userId);
}

/**
 * Adds a member if the party still exists and has a seat; they leave the match queue.
 * "gone" when its last member left meanwhile (the party is deleted), "full" when there's no seat.
 */
export async function addMember(db: D1Database, partyId: string, userId: string): Promise<"added" | "full" | "gone"> {
  const now = Date.now();
  let added: D1Result;
  try {
    // Conditional insert: D1 runs writes one at a time, so two joins can't both take the last seat,
    // and a party its last member just left (deleted) gets no new member instead of a foreign-key error.
    added = await db
      .prepare(
        `INSERT INTO party_members (party_id, user_id, role, joined_at)
         SELECT ?1, ?2, 'member', ?3
         WHERE EXISTS (SELECT 1 FROM parties WHERE id = ?1)
           AND (SELECT COUNT(*) FROM party_members WHERE party_id = ?1) < ?4`,
      )
      .bind(partyId, userId, now, PARTY_MAX)
      .run();
  } catch (e) {
    if (isUniqueError(e, "party_members.user_id"))
      throw new AppError("conflict", "You're already in a party. Leave it first.");
    throw e;
  }
  if (!added.meta.changes) {
    const party = await db.prepare("SELECT 1 FROM parties WHERE id = ?").bind(partyId).first();
    return party ? "full" : "gone";
  }
  await db.prepare("DELETE FROM match_queue WHERE user_id = ?").bind(userId).run();
  await onMemberJoined(db, partyId, userId);
  return "added";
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

/** A member as their card needs them, with what their streak and today are worked out from. */
interface MemberRow {
  userId: string;
  role: "leader" | "member";
  joinedAt: number;
  username: string | null;
  avatarId: string | null;
  titleId: string | null;
  tz: string;
  stats: { xp: number; rank: string } | null;
  plan: { trainingDays: number[]; limitations: Limitation[]; startDate: string | null } | null;
}

function membersRead(db: D1Database, partyId: string): Read<MemberRow[]> {
  return {
    stmt: db
      .prepare(
        `SELECT m.user_id AS userId, m.role, m.joined_at AS joinedAt,
                p.username, p.avatar_id AS avatarId, p.equipped_title_id AS titleId, u.timezone AS tz,
                s.user_id AS statsOf, s.xp, s.rank,
                st.user_id AS planOf, st.training_days_json AS days, st.limitations_json AS limitations, st.start_date AS startDate
         FROM party_members m
         LEFT JOIN profiles p ON p.user_id = m.user_id
         LEFT JOIN users u ON u.id = m.user_id
         LEFT JOIN player_stats s ON s.user_id = m.user_id
         LEFT JOIN player_settings st ON st.user_id = m.user_id
         WHERE m.party_id = ? ORDER BY m.joined_at, m.user_id`,
      )
      .bind(partyId),
    parse: (rows) =>
      rows.map((r) => {
        const lim = r.planOf ? (JSON.parse(String(r.limitations)) as unknown) : [];
        return {
          userId: String(r.userId),
          role: r.role as "leader" | "member",
          joinedAt: Number(r.joinedAt),
          username: (r.username as string | null) ?? null,
          avatarId: (r.avatarId as string | null) ?? null,
          titleId: (r.titleId as string | null) ?? null,
          tz: typeof r.tz === "string" ? r.tz : "UTC",
          stats: r.statsOf ? { xp: Number(r.xp), rank: String(r.rank) } : null,
          plan: r.planOf
            ? {
                trainingDays: JSON.parse(String(r.days)) as number[],
                limitations: (Array.isArray(lim) ? lim : []) as Limitation[],
                startDate: (r.startDate as string | null) ?? null,
              }
            : null,
        };
      }),
  };
}

/**
 * A member's card: rank, level and streak as their Status shows them, and whether their quest for
 * their own local today is done, still open, or a rest day. [days] are their last 30 days and today.
 */
async function memberCard(db: D1Database, m: MemberRow, days: DayRecord[]): Promise<PartyMemberView> {
  const today = localDate(m.tz);
  const quest = days.find((d) => d.date === today);
  let card = { rank: "F", level: 1, streak: 0 };
  if (m.stats && m.plan?.startDate) {
    // As buildStatus counts it.
    const history = days.filter((d) => d.date < today);
    if (quest) history.push({ ...quest, volume: {} });
    const ctx = { trainingDays: m.plan.trainingDays, limitations: m.plan.limitations, startDate: m.plan.startDate };
    card = {
      rank: m.stats.rank,
      level: levelForTotalXp(m.stats.xp, bundledProgression.levelCurve).level,
      streak: await streakThrough(db, m.userId, ctx, history, today),
    };
  }
  const rest = quest?.kind === "rest" || (!quest && !m.plan?.trainingDays.includes(isoWeekday(today)));
  return {
    userId: m.userId,
    username: m.username ?? "",
    avatarId: m.avatarId ?? "a01",
    role: m.role,
    ...card,
    titleId: m.titleId,
    today: rest ? "rest" : quest && quest.completion >= cfg.streakMinPercent ? "done" : "open",
  };
}

/**
 * The party as [viewerId] sees it, in two round trips however many members: the party with every
 * member's card details, then the Rift with each member's recent days. The week's first look also
 * creates its Rift (two more), and a streak past 30 days reads further back (one more for its member).
 */
export async function loadParty(db: D1Database, partyId: string, viewerId: string): Promise<PartyView> {
  const [party, members] = await readTogether(db, [
    {
      stmt: db
        .prepare(
          "SELECT id, invite_code AS inviteCode, invite_expires_at AS expires, match_band AS band FROM parties WHERE id = ?",
        )
        .bind(partyId),
      parse: (rows) =>
        rows[0] as { id: string; inviteCode: string | null; expires: number | null; band: string | null } | undefined,
    },
    membersRead(db, partyId),
  ]);
  if (!party) throw new AppError("not_found", "You're not in a party.");
  // The Rift of the viewer's own local week.
  const week = weekStartOf(
    localDate(members.find((m) => m.userId === viewerId)?.tz ?? (await getTimezone(db, viewerId))),
  );
  const [stored, ...recent] = await readTogether(db, [
    riftViewRead(db, partyId, week),
    ...members.map((m) => historyRead(db, m.userId, addDays(localDate(m.tz), 1), HISTORY_DAYS + 1)),
  ]);
  let rift = stored;
  if (!rift) {
    await insertRift(
      db,
      partyId,
      week,
      riftHp(
        members.map((m) => ({ ...m, trainingDays: m.plan?.trainingDays ?? [] })),
        week,
      ),
    );
    rift = (await readAlone(riftViewRead(db, partyId, week)))!;
  }
  const live = party.expires !== null && party.expires > Date.now();
  return {
    id: party.id,
    inviteCode: live ? party.inviteCode : null,
    inviteExpiresAt: live ? new Date(party.expires!).toISOString() : null,
    maxMembers: PARTY_MAX,
    members: await Promise.all(members.map((m, i) => memberCard(db, m, recent[i]!))),
    rift,
    matched: party.band !== null,
  };
}

export async function myParty(db: D1Database, userId: string): Promise<PartyView | null> {
  const m = await getMembership(db, userId);
  return m ? loadParty(db, m.partyId, userId) : null;
}
