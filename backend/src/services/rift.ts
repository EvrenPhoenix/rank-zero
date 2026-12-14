/**
 * The weekly Rift (ADR-0014): a party's shared boss, server-only rules.
 *
 * - HP = 70 x the members' planned training days that week (min 140), counted from
 *   each member's join date. Someone joining mid-week adds their remaining days.
 * - Each member's daily quest hits once a day for its done share x 100 (best result
 *   counts). Equal for everyone, and extra exercises add nothing.
 * - Cleared when damage >= HP: +150 XP and the Rift title to everyone who hit it.
 * - No penalties. Only the current week counts; an uncleared Rift just ends.
 */
import { addDays, gameConfig as cfg, isoWeekday } from "../domain/game";
import { uuid } from "../lib/auth/crypto";
import { localDate } from "../lib/time";
import { getSettings, getTimezone, readTogether, type Read, type Row } from "./player";

export const HP_PER_DAY = 70;
export const MIN_HP = 140;
export const CLEAR_XP = 150;
const MAX_HIT = 100;

export interface RiftView {
  weekStart: string;
  hp: number;
  damage: number;
  clearedAt: string | null;
  /** Damage this week per member (members with none are left out). */
  hits: { userId: string; damage: number }[];
}

export const weekStartOf = (date: string) => addDays(date, 1 - isoWeekday(date));

/** Training days in the week of `weekStart` on or after `from`. */
function plannedDays(trainingDays: readonly number[], weekStart: string, from: string): number {
  let n = 0;
  for (let i = 0; i < 7; i++) {
    const d = addDays(weekStart, i);
    if (d >= from && trainingDays.includes(isoWeekday(d))) n++;
  }
  return n;
}

/**
 * The party's Rift for this week, created on first use with HP from its current members. Whether it
 * exists and what its HP needs (each member's time zone and training days) are one round trip.
 */
export async function ensureRift(db: D1Database, partyId: string, weekStart: string): Promise<void> {
  const [exists, members] = await readTogether(db, [
    {
      stmt: db.prepare("SELECT 1 AS ok FROM rifts WHERE party_id = ? AND week_start = ?").bind(partyId, weekStart),
      parse: (rows: Row[]) => rows.length > 0,
    },
    {
      stmt: db
        .prepare(
          `SELECT m.joined_at AS joinedAt, u.timezone AS tz, s.training_days_json AS days FROM party_members m
           LEFT JOIN users u ON u.id = m.user_id LEFT JOIN player_settings s ON s.user_id = m.user_id
           WHERE m.party_id = ?`,
        )
        .bind(partyId),
      parse: (rows: Row[]) =>
        rows.map((r) => ({
          joinedAt: Number(r.joinedAt),
          tz: typeof r.tz === "string" ? r.tz : "UTC",
          trainingDays: typeof r.days === "string" ? (JSON.parse(r.days) as number[]) : [],
        })),
    },
  ]);
  if (!exists) await insertRift(db, partyId, weekStart, riftHp(members, weekStart));
}

/** A Rift's HP for the week of [weekStart]: its members' planned training days from when each joined. */
export function riftHp(
  members: readonly { tz: string; joinedAt: number; trainingDays: readonly number[] }[],
  weekStart: string,
): number {
  let days = 0;
  for (const m of members) {
    const joined = localDate(m.tz, m.joinedAt);
    days += plannedDays(m.trainingDays, weekStart, joined > weekStart ? joined : weekStart);
  }
  return Math.max(MIN_HP, HP_PER_DAY * days);
}

/** Creates the week's Rift unless a request just did (with the same HP: the same members' plans). */
export async function insertRift(db: D1Database, partyId: string, weekStart: string, hp: number): Promise<void> {
  await db
    .prepare("INSERT OR IGNORE INTO rifts (party_id, week_start, hp_max, created_at) VALUES (?, ?, ?, ?)")
    .bind(partyId, weekStart, hp, Date.now())
    .run();
}

/** Someone joined: if this week's Rift already exists, it grows by their remaining training days. */
export async function onMemberJoined(db: D1Database, partyId: string, userId: string): Promise<void> {
  const today = localDate(await getTimezone(db, userId));
  const trainingDays = (await getSettings(db, userId))?.trainingDays ?? [];
  const extra = HP_PER_DAY * plannedDays(trainingDays, weekStartOf(today), today);
  if (extra > 0)
    await db
      .prepare("UPDATE rifts SET hp_max = hp_max + ? WHERE party_id = ? AND week_start = ? AND cleared_at IS NULL")
      .bind(extra, partyId, weekStartOf(today))
      .run();
}

/** The most D1 round trips `recordRiftHits` takes (a sync keeps them for its answer, `syncAnswerCalls`). */
export const RIFT_HITS_MAX_CALLS = 7;

/**
 * Records the Rift hits for quests just synced (`dates`; `tz` is the player's time zone), then clears
 * the Rift if its HP is gone. Safe to repeat: a day keeps its best hit, and the clear (with its XP and
 * titles, in the same transaction) happens once, guarded by `cleared_at IS NULL`. However many days,
 * at most `RIFT_HITS_MAX_CALLS` round trips: the membership, the Rift (2), the days' quests, the hits,
 * and a clear (2).
 */
export async function recordRiftHits(
  db: D1Database,
  userId: string,
  dates: readonly string[],
  tz: string,
): Promise<void> {
  if (dates.length === 0) return;
  const m = await db
    .prepare("SELECT party_id AS partyId, joined_at AS joinedAt FROM party_members WHERE user_id = ?")
    .bind(userId)
    .first<{ partyId: string; joinedAt: number }>();
  if (!m) return;
  const today = localDate(tz);
  const joined = localDate(tz, m.joinedAt);
  const week = weekStartOf(today);
  const counted = [...new Set(dates)].filter((d) => d <= today && d >= joined && weekStartOf(d) === week);
  if (counted.length === 0) return;

  await ensureRift(db, m.partyId, week);
  const now = Date.now();
  const stmts: D1PreparedStatement[] = [];
  const { results: quests } = await db
    .prepare(
      `SELECT local_date AS date, kind, completion FROM daily_quests
       WHERE user_id = ? AND local_date IN (${counted.map(() => "?").join(", ")})`,
    )
    .bind(userId, ...counted)
    .all<{ date: string; kind: string; completion: number }>();
  for (const q of quests) {
    const hit = q.kind !== "rest" ? Math.min(MAX_HIT, q.completion) : 0;
    if (hit <= 0) continue;
    stmts.push(
      db
        .prepare(
          `INSERT INTO rift_hits (party_id, week_start, user_id, local_date, damage, updated_at) VALUES (?, ?, ?, ?, ?, ?)
           ON CONFLICT (party_id, user_id, local_date) DO UPDATE SET damage = MAX(damage, excluded.damage), updated_at = excluded.updated_at`,
        )
        .bind(m.partyId, week, userId, q.date, hit, now),
    );
  }
  if (stmts.length === 0) return;
  stmts.push(
    db
      .prepare(
        "UPDATE rifts SET damage = (SELECT COALESCE(SUM(damage), 0) FROM rift_hits WHERE party_id = ?1 AND week_start = ?2) WHERE party_id = ?1 AND week_start = ?2",
      )
      .bind(m.partyId, week),
    // The Rift as these writes leave it, in the same round trip.
    db
      .prepare("SELECT damage, hp_max AS hp, cleared_at AS clearedAt FROM rifts WHERE party_id = ? AND week_start = ?")
      .bind(m.partyId, week),
  );
  const written = await db.batch(stmts);
  await clearIfBeaten(db, m.partyId, week, written.at(-1)!.results[0] as RiftState | undefined);
}

interface RiftState {
  damage: number;
  hp: number;
  clearedAt: number | null;
}

/**
 * Clears a beaten Rift and rewards everyone who hit it, in one batch (one transaction): a request
 * cut off midway clears nothing, and the next sync of that week clears it with its rewards. Each
 * reward checks the claim id (`cleared_by`), so only the request whose claim took adds them.
 */
async function clearIfBeaten(
  db: D1Database,
  partyId: string,
  week: string,
  rift: RiftState | undefined,
): Promise<void> {
  if (!rift || rift.clearedAt !== null || rift.damage < rift.hp) return;
  // Everyone who hit it this week, with the Rifts each has cleared before (this one is not cleared yet).
  const heroes = (
    await db
      .prepare(
        `SELECT h.user_id AS userId,
                (SELECT COUNT(DISTINCT r.party_id || ':' || r.week_start) FROM rifts r
                 JOIN rift_hits x ON x.party_id = r.party_id AND x.week_start = r.week_start
                 WHERE x.user_id = h.user_id AND r.cleared_at IS NOT NULL) AS clearedBefore
         FROM rift_hits h WHERE h.party_id = ? AND h.week_start = ? GROUP BY h.user_id`,
      )
      .bind(partyId, week)
      .all<{ userId: string; clearedBefore: number }>()
  ).results;
  const now = Date.now();
  const claim = uuid();
  const claimed = "EXISTS (SELECT 1 FROM rifts WHERE party_id = ? AND week_start = ? AND cleared_by = ?)";
  const riftTitles = cfg.titles.filter((t) => t.condition.type === "riftCleared");
  const stmts: D1PreparedStatement[] = [
    db
      .prepare(
        "UPDATE rifts SET cleared_at = ?, cleared_by = ? WHERE party_id = ? AND week_start = ? AND cleared_at IS NULL AND damage >= hp_max",
      )
      .bind(now, claim, partyId, week),
  ];
  for (const { userId, clearedBefore } of heroes) {
    stmts.push(
      db
        .prepare(
          `INSERT INTO xp_events (id, user_id, source, source_id, amount, multiplier, created_at)
           SELECT ?, ?, 'rift_clear', ?, ?, 1, ? WHERE ${claimed}`,
        )
        .bind(uuid(), userId, `${partyId}:${week}`, CLEAR_XP, now, partyId, week, claim),
      db
        .prepare(`UPDATE player_stats SET xp = xp + ?, updated_at = ? WHERE user_id = ? AND ${claimed}`)
        .bind(CLEAR_XP, now, userId, partyId, week, claim),
    );
    for (const t of riftTitles)
      if (t.condition.type === "riftCleared" && clearedBefore + 1 >= t.condition.min)
        stmts.push(
          db
            .prepare(
              `INSERT OR IGNORE INTO player_titles (user_id, title_id, unlocked_at) SELECT ?, ?, ? WHERE ${claimed}`,
            )
            .bind(userId, t.id, now, partyId, week, claim),
        );
  }
  await db.batch(stmts);
}

/**
 * The week's Rift as a party's window shows it (null if not created yet), in one read: the Rift and
 * each member's damage, most first.
 */
export function riftViewRead(db: D1Database, partyId: string, week: string): Read<RiftView | null> {
  return {
    stmt: db
      .prepare(
        `SELECT r.hp_max AS hp, r.damage, r.cleared_at AS clearedAt,
                (SELECT json_group_array(json_object('userId', userId, 'damage', damage)) FROM (
                   SELECT user_id AS userId, SUM(damage) AS damage FROM rift_hits
                   WHERE party_id = r.party_id AND week_start = r.week_start GROUP BY user_id)) AS hits
         FROM rifts r WHERE r.party_id = ? AND r.week_start = ?`,
      )
      .bind(partyId, week),
    parse: (rows) => {
      const r = rows[0] as { hp: number; damage: number; clearedAt: number | null; hits: string } | undefined;
      if (!r) return null;
      return {
        weekStart: week,
        hp: r.hp,
        damage: Math.min(r.damage, r.hp),
        clearedAt: r.clearedAt ? new Date(r.clearedAt).toISOString() : null,
        hits: (JSON.parse(r.hits) as { userId: string; damage: number }[]).sort(
          (a, b) => b.damage - a.damage || (a.userId < b.userId ? -1 : a.userId > b.userId ? 1 : 0),
        ),
      };
    },
  };
}
