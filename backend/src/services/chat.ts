/**
 * Party chat (ADR-0014): the rules the Worker applies before anything reaches a party's
 * PartyRoom Durable Object, plus blocks and reports (D1).
 *
 * - Free text only when every member is surely 18+; otherwise preset signals only.
 * - Text: 1–300 characters, no links. Pace (1 per 2 s, 200 a day) is kept by the room.
 * - Blocked Challengers' messages are left out for the blocker, in history and live.
 */
import type { ChatMessage, PartyRoom } from "../do/party-room";
import { uuid } from "../lib/auth/crypto";
import { AppError } from "../lib/errors";
import { ADULT_YEAR_GAP } from "./age";
import { getMembership } from "./party";
import { type Read, readAlone, readTogether } from "./player";

export const SIGNALS = ["lets_go", "done_today", "you_got_this", "rest_day"] as const;
export type Signal = (typeof SIGNALS)[number];
export type ChatMode = "text" | "signals";
export const TEXT_MAX = 300;
export const PAGE_MAX = 50;
export { ADULT_YEAR_GAP } from "./age";

export function room(env: Env, partyId: string): DurableObjectStub<PartyRoom> {
  return env.PARTY_ROOM.get(env.PARTY_ROOM.idFromName(partyId));
}

export function chatModeRead(db: D1Database, partyId: string, year = new Date().getUTCFullYear()): Read<ChatMode> {
  return {
    stmt: db
      .prepare(
        `SELECT
           (SELECT match_band FROM parties WHERE id = ?1) AS band,
           (SELECT COUNT(*) FROM party_members m JOIN users u ON u.id = m.user_id
            WHERE m.party_id = ?1 AND (u.birth_year IS NULL OR ?2 - u.birth_year < ?3)) AS n`,
      )
      .bind(partyId, year, ADULT_YEAR_GAP),
    parse: (rows) => {
      const r = rows[0] as { band: string | null; n: number } | undefined;
      // Matched parties (strangers) stay on signals even when everyone is 18+.
      return r && r.band === null && r.n === 0 ? "text" : "signals";
    },
  };
}

/**
 * "text" only for an invite-code party whose members are all surely 18+; a missing
 * birth year counts as not.
 */
export function chatMode(db: D1Database, partyId: string, year = new Date().getUTCFullYear()): Promise<ChatMode> {
  return readAlone(chatModeRead(db, partyId, year));
}

// Web addresses in any common form: a scheme, "www.", a name ending in a well-known
// top-level domain, or a name with a dot followed by a path.
const LINK =
  /(\b[a-z][a-z0-9+.-]*:\/\/|\bwww\.|\b[a-z0-9-]+\.(com|net|org|io|app|gg|me|co|ly|xyz|link|ru|tk|info|biz|tv|to|de|uk|us|ca|eu|site|online|shop|live|club|page|dev)\b|\b[a-z0-9-]+\.[a-z]{2,}\/\S)/i;

/** Trims, drops control characters (keeps line breaks) and enforces length and no links. */
export function cleanText(raw: string): string {
  const text = raw
    .replace(/\r\n?/g, "\n")
    // eslint-disable-next-line no-control-regex
    .replace(/[\u0000-\u0009\u000b-\u001f\u007f]/g, "")
    .replace(/\n{3,}/g, "\n\n")
    .trim();
  if (!text) throw new AppError("bad_request", "Write something first.");
  if ([...text].length > TEXT_MAX) throw new AppError("bad_request", `Keep it to ${TEXT_MAX} characters.`);
  if (LINK.test(text)) throw new AppError("bad_request", "Links can't be shared in party chat.");
  return text;
}

export function blockedByRead(db: D1Database, userId: string): Read<string[]> {
  return {
    stmt: db.prepare("SELECT blocked_id AS id FROM blocks WHERE user_id = ?").bind(userId),
    parse: (rows) => (rows as { id: string }[]).map((r) => r.id),
  };
}

export function blockedBy(db: D1Database, userId: string): Promise<string[]> {
  return readAlone(blockedByRead(db, userId));
}

/** Pushes the blocker's latest block list into their party's live room, if they are in a party. */
export async function syncBlockedInRoom(env: Env, userId: string): Promise<void> {
  const m = await getMembership(env.DB, userId);
  if (!m) return;
  const blocked = await blockedBy(env.DB, userId);
  await room(env, m.partyId).setBlocked(userId, blocked);
}

async function requireParty(db: D1Database, userId: string): Promise<string> {
  const m = await getMembership(db, userId);
  if (!m) throw new AppError("not_found", "You're not in a party.");
  return m.partyId;
}

export interface ChatPage {
  mode: ChatMode;
  signals: Signal[];
  messages: ChatMessage[];
  /** Pass as `before` for older messages; null when there are none. */
  nextBefore: number | null;
}

export async function chatPage(env: Env, userId: string, before: number | null, limit: number): Promise<ChatPage> {
  const partyId = await requireParty(env.DB, userId);
  const [mode, exclude] = await readTogether(env.DB, [chatModeRead(env.DB, partyId), blockedByRead(env.DB, userId)]);
  const messages = await room(env, partyId).list({
    before,
    limit,
    exclude,
    signalsOnly: mode !== "text",
  });
  return {
    mode,
    signals: [...SIGNALS],
    messages,
    nextBefore: messages.length === limit ? messages[messages.length - 1]!.createdAt : null,
  };
}

export async function postMessage(
  env: Env,
  userId: string,
  input: { clientId: string; text?: string; signal?: Signal },
): Promise<ChatMessage> {
  const partyId = await requireParty(env.DB, userId);
  let kind: "text" | "signal";
  let body: string;
  if (input.signal !== undefined && input.text === undefined) {
    kind = "signal";
    body = input.signal;
  } else if (input.text !== undefined && input.signal === undefined) {
    if ((await chatMode(env.DB, partyId)) !== "text") throw new AppError("forbidden", "This party uses signals only.");
    kind = "text";
    body = cleanText(input.text);
  } else {
    throw new AppError("bad_request", "Send either text or a signal.");
  }
  const r = await room(env, partyId).post({ clientId: `${userId}:${input.clientId}`, userId, kind, body });
  if (!r.ok)
    throw new AppError(
      "rate_limited",
      r.reason === "too_fast" ? "One message every 2 seconds." : "That's today's 200 messages. Back tomorrow.",
    );
  await env.DB.prepare("INSERT OR IGNORE INTO chat_authors (party_id, user_id) VALUES (?, ?)")
    .bind(partyId, userId)
    .run();
  return r.message;
}

export const REPORT_REASONS = ["harassment", "spam", "inappropriate", "other"] as const;

/** A copy of the message goes to `reports` (messages expire); reviewed by hand until Phase 3. */
export async function reportMessage(
  env: Env,
  userId: string,
  messageId: string,
  reason: (typeof REPORT_REASONS)[number] | undefined,
): Promise<void> {
  const partyId = await requireParty(env.DB, userId);
  const m = await room(env, partyId).get(messageId);
  if (!m) throw new AppError("not_found", "That message is gone.");
  if (m.userId === userId) throw new AppError("bad_request", "You can't report your own message.");
  await env.DB.prepare(
    `INSERT OR IGNORE INTO reports (id, reporter_id, reported_id, party_id, message_id, body, reason, created_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
  )
    .bind(uuid(), userId, m.userId, partyId, m.id, m.body, reason ?? null, Date.now())
    .run();
}

export async function block(db: D1Database, userId: string, blockedId: string): Promise<void> {
  if (blockedId === userId) throw new AppError("bad_request", "You can't block yourself.");
  const r = await db
    .prepare("INSERT OR IGNORE INTO blocks (user_id, blocked_id, created_at) SELECT ?, id, ? FROM users WHERE id = ?")
    .bind(userId, Date.now(), blockedId)
    .run();
  if (!r.meta.changes) {
    const exists = await db.prepare("SELECT 1 FROM users WHERE id = ?").bind(blockedId).first();
    if (!exists) throw new AppError("not_found", "No such Challenger.");
  }
}

export async function unblock(db: D1Database, userId: string, blockedId: string): Promise<void> {
  await db.prepare("DELETE FROM blocks WHERE user_id = ? AND blocked_id = ?").bind(userId, blockedId).run();
}

/** Blocked Challengers with the name you knew them by (no other details). */
export async function listBlocks(db: D1Database, userId: string) {
  return (
    await db
      .prepare(
        `SELECT b.blocked_id AS userId, COALESCE(p.username, '') AS username, b.created_at AS createdAt
         FROM blocks b LEFT JOIN profiles p ON p.user_id = b.blocked_id
         WHERE b.user_id = ? ORDER BY b.created_at DESC`,
      )
      .bind(userId)
      .all<{ userId: string; username: string; createdAt: number }>()
  ).results;
}

/** After someone joined, left or was removed: the mode may have changed, and the leaver stops receiving. */
export async function afterMembersChanged(env: Env, partyId: string, left?: string): Promise<void> {
  const stub = room(env, partyId);
  if (left) await stub.kick(left);
  await stub.setMode(await chatMode(env.DB, partyId));
}

/** The party ended (last one out): erase its room. */
export async function partyEnded(env: Env, partyId: string): Promise<void> {
  await room(env, partyId).destroy();
}

/** Account deletion: their messages go from every party chat they wrote in. */
export async function deleteChatOf(env: Env, userId: string): Promise<void> {
  const rows = (
    await env.DB.prepare("SELECT party_id AS partyId FROM chat_authors WHERE user_id = ?")
      .bind(userId)
      .all<{ partyId: string }>()
  ).results;
  for (const r of rows) await room(env, r.partyId).deleteUser(userId);
  await env.DB.prepare("DELETE FROM chat_authors WHERE user_id = ?").bind(userId).run();
}

/** Data export: their own messages, per party chat. */
export async function exportChatOf(env: Env, userId: string) {
  const rows = (
    await env.DB.prepare("SELECT party_id AS partyId FROM chat_authors WHERE user_id = ?")
      .bind(userId)
      .all<{ partyId: string }>()
  ).results;
  const out: (ChatMessage & { partyId: string })[] = [];
  for (const r of rows)
    for (const m of await room(env, r.partyId).messagesOf(userId)) out.push({ ...m, partyId: r.partyId });
  return out;
}
