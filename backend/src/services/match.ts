/**
 * Matchmaking (ADR-0014): "Find a party" puts strangers together.
 *
 * - 18+ only and opt in. Matched parties chat in signals only (services/chat.ts).
 * - Same rank band (F–E–D, C–B, A–S; the band id stays "ED") and a UTC offset within 3 hours (on the clock face,
 *   so UTC+14 and UTC−10 count as close).
 * - Never with someone either of you blocked, never with a party that has anyone who
 *   may be under 18.
 * - First an open matched party with a seat; else the longest-waiting Challenger in the
 *   queue (they lead the new party); else you wait (7 days at most).
 */
import { AppError } from "../lib/errors";
import { utcOffsetMinutes } from "../lib/time";
import { ADULT_YEAR_GAP, isAdult } from "./age";
import { addMember, insertParty, loadParty, PARTY_MAX, requireNoParty, requireReady, type PartyView } from "./party";
import { getTimezone } from "./player";

export const MATCH_WAIT_MS = 7 * 24 * 60 * 60 * 1000;
export const OFFSET_RANGE_MIN = 180;
export type Band = "ED" | "CB" | "AS";

export function bandOf(rank: string): Band {
  if (rank === "C" || rank === "B") return "CB";
  if (rank === "A" || rank === "S") return "AS";
  return "ED";
}

export type MatchResult = { status: "matched"; party: PartyView } | { status: "waiting"; since: number };

/** SQL: the two offsets (minutes) are within range on the 24-hour clock face. */
const NEAR = (a: string, b: string) => `MIN(ABS(${a} - ${b}), 1440 - ABS(${a} - ${b})) <= ${OFFSET_RANGE_MIN}`;
/** SQL: no block either way between ?1 (me) and the user column given. */
const UNBLOCKED = (col: string) =>
  `NOT EXISTS (SELECT 1 FROM blocks b WHERE (b.user_id = ?1 AND b.blocked_id = ${col}) OR (b.user_id = ${col} AND b.blocked_id = ?1))`;

export async function findMatch(db: D1Database, userId: string, now = Date.now()): Promise<MatchResult> {
  await requireReady(db, userId);
  await requireNoParty(db, userId);
  if (!(await isAdult(db, userId))) throw new AppError("forbidden", "Finding a party is for Challengers 18 and over.");
  const stats = await db
    .prepare("SELECT rank FROM player_stats WHERE user_id = ?")
    .bind(userId)
    .first<{ rank: string }>();
  const band = bandOf(stats?.rank ?? "F");
  const offset = utcOffsetMinutes(await getTimezone(db, userId), now);
  const year = new Date(now).getUTCFullYear();

  // 1. An open matched party with a seat, oldest first.
  const open = (
    await db
      .prepare(
        `SELECT p.id FROM parties p
         WHERE p.match_band = ?2 AND ${NEAR("p.match_offset", "?3")}
           AND (SELECT COUNT(*) FROM party_members m WHERE m.party_id = p.id) < ?4
           AND NOT EXISTS (
             SELECT 1 FROM party_members m JOIN users u ON u.id = m.user_id
             WHERE m.party_id = p.id AND (u.birth_year IS NULL OR ?5 - u.birth_year < ?6 OR NOT (${UNBLOCKED("m.user_id")}))
           )
         ORDER BY p.created_at LIMIT 5`,
      )
      .bind(userId, band, offset, PARTY_MAX, year, ADULT_YEAR_GAP)
      .all<{ id: string }>()
  ).results;
  for (const p of open) {
    if ((await addMember(db, p.id, userId)) === "added")
      return { status: "matched", party: await loadParty(db, p.id, userId) };
  }

  // 2. Someone already waiting: claim them (deleting their queue row), then make the party.
  for (let attempt = 0; attempt < 3; attempt++) {
    const other = await db
      .prepare(
        `SELECT q.user_id AS userId, q.utc_offset AS offset, q.created_at AS since FROM match_queue q JOIN users u ON u.id = q.user_id
         WHERE q.band = ?2 AND ${NEAR("q.utc_offset", "?3")} AND q.user_id != ?1 AND q.created_at > ?4
           AND u.deleted_at IS NULL AND ${UNBLOCKED("q.user_id")}
           AND NOT EXISTS (SELECT 1 FROM party_members m WHERE m.user_id = q.user_id)
         ORDER BY q.created_at LIMIT 1`,
      )
      .bind(userId, band, offset, now - MATCH_WAIT_MS)
      .first<{ userId: string; offset: number; since: number }>();
    if (!other) break;
    const claimed = await db.prepare("DELETE FROM match_queue WHERE user_id = ?").bind(other.userId).run();
    if (!claimed.meta.changes) continue; // someone else matched them a moment ago
    try {
      const id = await insertParty(db, [other.userId, userId], { band, offset: other.offset });
      return { status: "matched", party: await loadParty(db, id, userId) };
    } catch (e) {
      if (!(e instanceof AppError && e.code === "conflict")) throw e;
      // One of you joined a party meanwhile, so none was made: they get their place in the queue back
      // (unless it was them), and if it was you, you stop here instead of claiming someone else.
      await db
        .prepare(
          `INSERT INTO match_queue (user_id, band, utc_offset, created_at)
           SELECT ?1, ?2, ?3, ?4
           WHERE NOT EXISTS (SELECT 1 FROM party_members WHERE user_id = ?1)
             AND EXISTS (SELECT 1 FROM users WHERE id = ?1 AND deleted_at IS NULL)
           ON CONFLICT(user_id) DO NOTHING`,
        )
        .bind(other.userId, band, other.offset, other.since)
        .run();
      await requireNoParty(db, userId);
    }
  }

  // 3. Wait. Searching again keeps your place in the queue.
  await db
    .prepare(
      `INSERT INTO match_queue (user_id, band, utc_offset, created_at) VALUES (?, ?, ?, ?)
       ON CONFLICT(user_id) DO UPDATE SET band = excluded.band, utc_offset = excluded.utc_offset,
         created_at = CASE WHEN match_queue.created_at > ?5 THEN match_queue.created_at ELSE excluded.created_at END`,
    )
    .bind(userId, band, offset, now, now - MATCH_WAIT_MS)
    .run();
  const since = await db
    .prepare("SELECT created_at AS t FROM match_queue WHERE user_id = ?")
    .bind(userId)
    .first<{ t: number }>();
  return { status: "waiting", since: since!.t };
}

export async function stopMatching(db: D1Database, userId: string): Promise<void> {
  await db.prepare("DELETE FROM match_queue WHERE user_id = ?").bind(userId).run();
}

/** When you started waiting, or null when you aren't (or waited too long). */
export async function matchingSince(db: D1Database, userId: string, now = Date.now()): Promise<number | null> {
  const r = await db
    .prepare("SELECT created_at AS t FROM match_queue WHERE user_id = ? AND created_at > ?")
    .bind(userId, now - MATCH_WAIT_MS)
    .first<{ t: number }>();
  return r?.t ?? null;
}
