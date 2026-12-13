/** D1 access for a player's game state. */
import {
  addDays,
  currentStreak,
  type DayRecord,
  type Limitation,
  type PersonalBest,
  type PlayerContext,
  type Rank,
  type Track,
  type TrackState,
} from "../domain/game";

export interface PlayerSettings {
  trainingDays: number[];
  limitations: Limitation[];
  limitationsNote: string | null;
  goals: string[];
  reminderTime: string | null;
  healthConsentAt: number | null;
  startDate: string | null;
  /** When "System tuning (AI)" was switched on; null = off (opt-in, ADR-0013). */
  aiTuningAt: number | null;
  /** Personalisation (needs System tuning): the AI also sees goals, limitations and the note. */
  aiPersonalAt: number | null;
}

export interface PlayerStats {
  level: number;
  xp: number;
  strength: number;
  endurance: number;
  agility: number;
  vitality: number;
  rank: Rank;
  streak: number;
  bestStreak: number;
  dungeonsCleared: number;
  stateVersion: number;
  questsCompleted: number;
  slippingCompleted: number;
  hardRatings: number;
}

export async function getTimezone(db: D1Database, userId: string): Promise<string> {
  const r = await db.prepare("SELECT timezone FROM users WHERE id = ?").bind(userId).first<{ timezone: string }>();
  return r?.timezone ?? "UTC";
}

export async function getSettings(db: D1Database, userId: string): Promise<PlayerSettings | null> {
  const r = await db
    .prepare(
      "SELECT goals_json, limitations_json, limitations_note, training_days_json, reminder_time, health_consent_at, start_date, ai_tuning_at, ai_personal_at FROM player_settings WHERE user_id = ?",
    )
    .bind(userId)
    .first<Record<string, string | number | null>>();
  if (!r) return null;
  const lim = JSON.parse(String(r.limitations_json)) as unknown;
  return {
    goals: JSON.parse(String(r.goals_json)) as string[],
    limitations: (Array.isArray(lim) ? lim : []) as Limitation[],
    limitationsNote: (r.limitations_note as string | null) ?? null,
    trainingDays: JSON.parse(String(r.training_days_json)) as number[],
    reminderTime: (r.reminder_time as string | null) ?? null,
    healthConsentAt: (r.health_consent_at as number | null) ?? null,
    startDate: (r.start_date as string | null) ?? null,
    aiTuningAt: (r.ai_tuning_at as number | null) ?? null,
    aiPersonalAt: (r.ai_personal_at as number | null) ?? null,
  };
}

export async function getTracks(db: D1Database, userId: string): Promise<TrackState[]> {
  const { results } = await db
    .prepare("SELECT track, stage, amounts_json, hits, hard_streak FROM track_progress WHERE user_id = ?")
    .bind(userId)
    .all<{ track: Track; stage: number; amounts_json: string; hits: number; hard_streak: number }>();
  const order: Track[] = ["push", "legs", "core", "cardio"];
  return results
    .map((r) => ({
      track: r.track,
      stage: r.stage,
      amounts: JSON.parse(r.amounts_json) as number[],
      hits: r.hits,
      hardStreak: r.hard_streak,
    }))
    .sort((a, b) => order.indexOf(a.track) - order.indexOf(b.track));
}

export function saveTrackStmt(db: D1Database, userId: string, t: TrackState): D1PreparedStatement {
  return db
    .prepare(
      `INSERT INTO track_progress (user_id, track, stage, amounts_json, hits, hard_streak, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)
       ON CONFLICT (user_id, track) DO UPDATE SET stage = excluded.stage, amounts_json = excluded.amounts_json,
         hits = excluded.hits, hard_streak = excluded.hard_streak, updated_at = excluded.updated_at`,
    )
    .bind(userId, t.track, t.stage, JSON.stringify(t.amounts), t.hits, t.hardStreak, Date.now());
}

export async function getStats(db: D1Database, userId: string): Promise<PlayerStats | null> {
  const r = await db
    .prepare("SELECT * FROM player_stats WHERE user_id = ?")
    .bind(userId)
    .first<Record<string, number | string>>();
  if (!r) return null;
  return {
    level: Number(r.level),
    xp: Number(r.xp),
    strength: Number(r.strength),
    endurance: Number(r.endurance),
    agility: Number(r.agility),
    vitality: Number(r.vitality),
    rank: r.rank as Rank,
    streak: Number(r.streak),
    bestStreak: Number(r.best_streak),
    dungeonsCleared: Number(r.dungeons_cleared),
    stateVersion: Number(r.state_version),
    questsCompleted: Number(r.quests_completed),
    slippingCompleted: Number(r.slipping_completed),
    hardRatings: Number(r.hard_ratings),
  };
}

/** Days of history read for a quest or the status (the engine looks back a week or two). */
export const HISTORY_DAYS = 30;

/**
 * How far back a long streak is followed: as far as `currentStreak` counts. Days before the Awakening
 * have no rows, so this reads at most the player's own history, and only while a streak is 30+ days.
 */
export const STREAK_DAYS = 2000;

/** Finished/started days strictly before `beforeDate` (the last [days]), as engine records. */
export async function getHistory(
  db: D1Database,
  userId: string,
  beforeDate: string,
  days = HISTORY_DAYS,
): Promise<DayRecord[]> {
  const { results } = await db
    .prepare(
      "SELECT local_date, kind, completion, volume_json FROM daily_quests WHERE user_id = ? AND local_date < ? AND local_date >= ? ORDER BY local_date",
    )
    .bind(userId, beforeDate, addDays(beforeDate, -days))
    .all<{ local_date: string; kind: DayRecord["kind"]; completion: number; volume_json: string }>();
  return results.map((r) => ({
    date: r.local_date,
    kind: r.kind,
    completion: r.completion,
    volume: JSON.parse(r.volume_json) as DayRecord["volume"],
  }));
}

/**
 * The streak through `today`, counted on `history` (the usual 30 days). A streak that reaches back to
 * the start of those days is counted again on older days too, so streaks grow past a month (rank S
 * asks for a best streak of 60 days, the Unbroken title for 100). Only such streaks read more.
 */
export async function streakThrough(
  db: D1Database,
  userId: string,
  ctx: PlayerContext,
  history: DayRecord[],
  today: string,
): Promise<number> {
  const n = currentStreak(ctx, history, today);
  if (n < HISTORY_DAYS) return n;
  const oldest = history.reduce((min, h) => (h.date < min ? h.date : min), today);
  const older = await getHistory(db, userId, oldest, STREAK_DAYS);
  return currentStreak(ctx, [...older, ...history], today);
}

export async function getCheckin(db: D1Database, userId: string, date: string) {
  return db
    .prepare("SELECT energy, soreness, sleep, pain, pain_area FROM checkins WHERE user_id = ? AND local_date = ?")
    .bind(userId, date)
    .first<{
      energy: number | null;
      soreness: number | null;
      sleep: number | null;
      pain: number;
      pain_area: string | null;
    }>();
}

export async function painDaysLast7(db: D1Database, userId: string, date: string): Promise<number> {
  const r = await db
    .prepare("SELECT COUNT(*) AS n FROM checkins WHERE user_id = ? AND pain = 1 AND local_date > ? AND local_date <= ?")
    .bind(userId, addDays(date, -7), date)
    .first<{ n: number }>();
  return r?.n ?? 0;
}

export async function getBests(db: D1Database, userId: string): Promise<PersonalBest[]> {
  const { results } = await db
    .prepare("SELECT track, stage, best_amount FROM personal_bests WHERE user_id = ?")
    .bind(userId)
    .all<{ track: Track; stage: number; best_amount: number }>();
  return results.map((r) => ({ track: r.track, stage: r.stage, amount: r.best_amount }));
}

export async function getOwnedTitles(db: D1Database, userId: string): Promise<string[]> {
  const { results } = await db
    .prepare("SELECT title_id FROM player_titles WHERE user_id = ? ORDER BY unlocked_at")
    .bind(userId)
    .all<{ title_id: string }>();
  return results.map((r) => r.title_id);
}
