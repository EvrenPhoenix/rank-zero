/**
 * Quest life cycle on the server (source of truth):
 *   ensureQuest  -> generate (or regenerate an untouched quest) with the engine
 *   applyOps     -> idempotent client ops: set_done, exercise_rated, checkin
 *   finalize     -> progression, XP, stats, personal bests, streak, titles, rank
 */
import { bundledProgression } from "../config/game-config";
import { levelForTotalXp } from "../domain/leveling";
import {
  addDays,
  applySession,
  currentStreak,
  daysBetween,
  evaluateRank,
  exerciseCompletion,
  exerciseXp,
  gameConfig as cfg,
  generateQuest,
  newTitles,
  questBonusXp,
  questCompletion,
  restDays,
  isoWeekday,
  type DayRecord,
  type PersonalBest,
  type Quest,
  type QuestExercise,
  type Rating,
  type Track,
  type TrackState,
} from "../domain/game";
import { D1_CALLS_PER_REQUEST } from "../lib/d1-count";
import { AppError, isUniqueError } from "../lib/errors";
import { uuid } from "../lib/auth/crypto";
import { localHour } from "../lib/time";
import { RIFT_HITS_MAX_CALLS } from "./rift";
import {
  checkinRead,
  getBests,
  getHistory,
  getOwnedTitles,
  getSettings,
  getStats,
  getTimezone,
  historyRead,
  painDaysRead,
  readAlone,
  readTogether,
  saveTrackStmt,
  settingsRead,
  statsRead,
  streakThrough,
  tracksRead,
  type PlayerSettings,
  type PlayerStats,
  type Read,
} from "./player";

export interface StoredExercise extends QuestExercise {
  position: number;
  done: (number | null)[];
  rating: Rating | null;
  finalized: boolean;
  /** Eased by the AI: never changes progression (ADR-0013). */
  adapted: boolean;
}

export type QuestSource = "rules" | "rules_local" | "ai";

export interface CheckinAnswers {
  energy: number | null;
  soreness: number | null;
  sleep: number | null;
  pain: boolean;
  painArea: string | null;
}

export interface StoredQuest extends Omit<Quest, "exercises"> {
  id: string;
  /** Who wrote it: the rule engine, or the rule engine tuned by the AI (ADR-0013). */
  source: QuestSource;
  completion: number;
  completedAt: number | null;
  /** The daily check-in for this date is saved (it is optional, but shown on Today). */
  checkedIn: boolean;
  /** The saved answers, so "Update" on the phone starts from them instead of the defaults. */
  checkin: CheckinAnswers | null;
  exercises: StoredExercise[];
}

export type GameEvent =
  | { type: "xp"; amount: number; reason: "exercise" | "quest_bonus"; exerciseId?: string }
  | { type: "level_up"; from: number; to: number }
  | { type: "stage_up"; track: Track; fromStage: number; toStage: number; exerciseId: string }
  | { type: "title_unlocked"; titleId: string }
  | {
      type: "rank_up";
      from: string;
      to: string;
      statsBefore: Record<string, number>;
      statsAfter: Record<string, number>;
    }
  | { type: "quest_completed"; date: string; completion: number };

/** The most one set may log, whatever was asked (a set also logs at most 3x what was asked). */
export const MAX_SET = { reps: 200, seconds: 7200 } as const;
const STAT_OF: Record<Track, "strength" | "agility" | "vitality" | "endurance"> = {
  push: "strength",
  legs: "agility",
  core: "vitality",
  cardio: "endurance",
};

async function requireReady(
  db: D1Database,
  userId: string,
): Promise<{ settings: PlayerSettings & { startDate: string }; tracks: TrackState[] }> {
  const [settings, tracks] = await readTogether(db, [settingsRead(db, userId), tracksRead(db, userId)]);
  if (!settings?.startDate || tracks.length !== 4) throw new AppError("conflict", "Complete the Awakening first.");
  return { settings: settings as PlayerSettings & { startDate: string }, tracks };
}

export async function loadQuest(db: D1Database, userId: string, date: string): Promise<StoredQuest | null> {
  return (await loadQuestRow(db, userId, date))?.quest ?? null;
}

/** A stored quest with the state version and day it was built on. */
interface QuestRow {
  quest: StoredQuest;
  stateVersion: number;
  generatedOn: string | null;
}

function loadQuestRow(db: D1Database, userId: string, date: string): Promise<QuestRow | null> {
  return readAlone(questRowRead(db, userId, date));
}

/** The quest for `date` with the state version and day it was built on, in one query (a row per exercise). */
function questRowRead(db: D1Database, userId: string, date: string): Read<QuestRow | null> {
  return {
    stmt: db
      .prepare(
        `SELECT q.*, c.local_date AS c_date, c.energy AS c_energy, c.soreness AS c_soreness, c.sleep AS c_sleep,
              c.pain AS c_pain, c.pain_area AS c_pain_area,
              e.position AS e_position, e.track AS e_track, e.exercise_id AS e_exercise_id, e.stage AS e_stage,
              e.unit AS e_unit, e.per_side AS e_per_side, e.amounts_json AS e_amounts_json, e.rest_s AS e_rest_s,
              e.done_json AS e_done_json, e.rating AS e_rating, e.finalized_at AS e_finalized_at, e.adapted AS e_adapted
       FROM daily_quests q
       LEFT JOIN checkins c ON c.user_id = q.user_id AND c.local_date = q.local_date
       LEFT JOIN quest_exercises e ON e.quest_id = q.id
       WHERE q.user_id = ? AND q.local_date = ?
       ORDER BY e.position`,
      )
      .bind(userId, date),
    parse: (rows) => toQuestRow(rows as Record<string, string | number | null>[]),
  };
}

function toQuestRow(results: Record<string, string | number | null>[]): QuestRow | null {
  const q = results[0];
  if (!q) return null;
  const quest: StoredQuest = {
    id: String(q.id),
    date: String(q.local_date),
    kind: q.kind as Quest["kind"],
    dayType: q.day_type as Quest["dayType"],
    source: q.source as QuestSource,
    messageKey: String(q.message_key),
    completion: Number(q.completion),
    completedAt: (q.completed_at as number | null) ?? null,
    checkedIn: q.c_date !== null,
    checkin:
      q.c_date === null
        ? null
        : {
            energy: (q.c_energy as number | null) ?? null,
            soreness: (q.c_soreness as number | null) ?? null,
            sleep: (q.c_sleep as number | null) ?? null,
            pain: Number(q.c_pain) === 1,
            painArea: (q.c_pain_area as string | null) ?? null,
          },
    exercises: results
      .filter((e) => e.e_position !== null) // a quest without exercises still has its one row
      .map((e) => ({
        position: Number(e.e_position),
        track: e.e_track as QuestExercise["track"],
        exerciseId: String(e.e_exercise_id),
        stage: Number(e.e_stage),
        unit: e.e_unit as QuestExercise["unit"],
        perSide: e.e_per_side === 1,
        amounts: JSON.parse(String(e.e_amounts_json)) as number[],
        restS: Number(e.e_rest_s),
        done: JSON.parse(String(e.e_done_json)) as (number | null)[],
        rating: (e.e_rating as Rating | null) ?? null,
        finalized: e.e_finalized_at !== null,
        adapted: e.e_adapted === 1,
      })),
  };
  return { quest, stateVersion: Number(q.state_version), generatedOn: (q.generated_on as string | null) ?? null };
}

export const touched = (q: StoredQuest) => q.exercises.some((e) => e.finalized || e.done.some((d) => d !== null));

/**
 * Stores a quest, replacing the one for that day if nobody has started it. With
 * `replace`, the old quest is only removed if it is still that exact, untouched quest
 * at that state version. When the old one stays, the insert hits UNIQUE(user_id,
 * local_date), the batch rolls back and this throws (the caller keeps what's there).
 */
async function insertQuest(
  db: D1Database,
  userId: string,
  quest: Quest,
  stateVersion: number,
  generatedOn: string,
  source: "rules" | "ai" = "rules",
  replace?: { id: string },
): Promise<string> {
  const id = uuid();
  const now = Date.now();
  const remove = replace
    ? db
        .prepare(
          `DELETE FROM daily_quests WHERE id = ? AND state_version = ? AND completed_at IS NULL
             AND NOT EXISTS (SELECT 1 FROM quest_exercises WHERE quest_id = ? AND (finalized_at IS NOT NULL OR done_json GLOB '*[0-9]*'))`,
        )
        .bind(replace.id, stateVersion, replace.id)
    : // Only a quest nobody has started: a set stored meanwhile (the phone's sync) keeps its quest.
      db
        .prepare(
          `DELETE FROM daily_quests WHERE user_id = ?1 AND local_date = ?2 AND completed_at IS NULL
             AND NOT EXISTS (
               SELECT 1 FROM quest_exercises x JOIN daily_quests q ON q.id = x.quest_id
               WHERE q.user_id = ?1 AND q.local_date = ?2 AND (x.finalized_at IS NOT NULL OR x.done_json GLOB '*[0-9]*')
             )`,
        )
        .bind(userId, quest.date);
  await db.batch([
    remove,
    db
      .prepare(
        `INSERT INTO daily_quests (id, user_id, local_date, kind, day_type, source, message_key, state_version, generated_on, created_at, updated_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      )
      .bind(
        id,
        userId,
        quest.date,
        quest.kind,
        quest.dayType,
        source,
        quest.messageKey,
        stateVersion,
        generatedOn,
        now,
        now,
      ),
    ...quest.exercises.map((e, i) =>
      db
        .prepare(
          `INSERT INTO quest_exercises (quest_id, position, track, exercise_id, stage, unit, per_side, amounts_json, done_json, rest_s, adapted)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
        )
        .bind(
          id,
          i,
          e.track,
          e.exerciseId,
          e.stage,
          e.unit,
          e.perSide ? 1 : 0,
          JSON.stringify(e.amounts),
          JSON.stringify(e.amounts.map(() => null)),
          e.restS,
          e.adapted ? 1 : 0,
        ),
    ),
  ]);
  return id;
}

/**
 * Swaps an untouched rule quest for its AI-tuned version (ADR-0013). Returns
 * false, changing nothing, if the quest was started, completed or regenerated
 * (or the player's state moved on) since it was read.
 */
export async function replaceWithTuned(
  db: D1Database,
  userId: string,
  ruleQuestId: string,
  tuned: Quest,
  stateVersion: number,
  today: string,
): Promise<boolean> {
  try {
    await insertQuest(db, userId, tuned, stateVersion, today, "ai", { id: ruleQuestId });
    return true;
  } catch (e) {
    if (String((e as Error).message).includes("UNIQUE")) return false;
    throw e;
  }
}

/**
 * The quest for `date`, generating it if needed. An untouched quest for today
 * or tomorrow is regenerated when the player's state changed since, or when it
 * was pre-generated on an earlier day (so it reflects how yesterday really went),
 * unless it is `keepId`: the quest the phone acted on, so its sets stay on it.
 */
export async function ensureQuest(
  db: D1Database,
  userId: string,
  date: string,
  today: string,
  keepId?: string,
  pre?: QuestReads,
): Promise<StoredQuest> {
  const off = daysBetween(today, date);
  if (off > 1 || off < -7) throw new AppError("bad_request", "Quests are available from 7 days ago to tomorrow.");
  // Reads only what the answer needs: a stored quest that is kept as it is needs no stats or tracks.
  const settings = pre ? pre.settings : await getSettings(db, userId);
  const startDate = settings?.startDate;
  if (!settings || !startDate) throw new AppError("conflict", "Complete the Awakening first.");
  if (daysBetween(startDate, date) < 0) throw new AppError("bad_request", "That day is before your Awakening.");
  const existing = pre?.rows.has(date) ? pre.rows.get(date)! : await loadQuestRow(db, userId, date);
  let stats: PlayerStats | null = pre?.stats ?? null;
  if (existing) {
    const q = existing.quest;
    if (q.id === keepId || off < 0 || touched(q)) return q;
    stats ??= (await getStats(db, userId))!;
    const stale =
      existing.stateVersion !== stats.stateVersion || (off === 0 && (existing.generatedOn ?? today) < today);
    if (!stale) return q;
  }
  // What building the day needs, in one round trip (and the stats if not read yet).
  const [tracks, checkin, history, painDays, readStats] = await readTogether(db, [
    tracksRead(db, userId),
    checkinRead(db, userId, date),
    historyRead(db, userId, date),
    painDaysRead(db, userId, date),
    ...(stats ? [] : [statsRead(db, userId)]),
  ]);
  if (tracks.length !== 4) throw new AppError("conflict", "Complete the Awakening first.");
  stats ??= readStats!;
  const quest = generateQuest({
    date,
    startDate,
    trainingDays: settings.trainingDays,
    limitations: settings.limitations,
    tracks,
    history,
    painToday: checkin?.pain === 1,
    painDaysLast7: painDays,
    asOf: today,
  });
  let id: string;
  try {
    id = await insertQuest(db, userId, quest, stats.stateVersion, today);
  } catch (e) {
    // Another request started this day's quest (a set from the phone's sync) or built it meanwhile:
    // keep that one.
    if (!isUniqueError(e, "daily_quests")) throw e;
    const kept = await loadQuestRow(db, userId, date);
    if (!kept) throw e;
    return kept.quest;
  }
  // Exactly as stored (nothing done yet, with the day's check-in read above): no need to read it back.
  return {
    id,
    date: quest.date,
    kind: quest.kind,
    dayType: quest.dayType,
    source: "rules",
    messageKey: quest.messageKey,
    completion: 0,
    completedAt: null,
    checkedIn: checkin !== null,
    checkin: checkin && {
      energy: checkin.energy,
      soreness: checkin.soreness,
      sleep: checkin.sleep,
      pain: checkin.pain === 1,
      painArea: checkin.pain_area,
    },
    exercises: quest.exercises.map((e, position) => ({
      position,
      track: e.track,
      exerciseId: e.exerciseId,
      stage: e.stage,
      unit: e.unit,
      perSide: e.perSide,
      amounts: e.amounts,
      restS: e.restS,
      done: e.amounts.map(() => null),
      rating: null,
      finalized: false,
      adapted: e.adapted === true,
    })),
  };
}

/** What `ensureQuest` reads first, for several days at once (`ensureQuests`). */
interface QuestReads {
  settings: PlayerSettings | null;
  stats: PlayerStats | null;
  rows: Map<string, QuestRow | null>;
}

/**
 * `ensureQuest` for each of [dates], with what every day needs first read in one round trip
 * (settings, stats and each day's stored quest): a day kept as it is reads nothing more. With
 * [skipUnavailable] a day that can't have a quest (outside the window, before the Awakening) is
 * left out; otherwise it throws as `ensureQuest` does.
 */
export async function ensureQuests(
  db: D1Database,
  userId: string,
  dates: readonly string[],
  today: string,
  skipUnavailable = false,
): Promise<StoredQuest[]> {
  const window = dates.filter((d) => daysBetween(today, d) <= 1 && daysBetween(today, d) >= -7);
  const [settings, stats, ...rows] = await readTogether(db, [
    settingsRead(db, userId),
    statsRead(db, userId),
    ...window.map((d) => questRowRead(db, userId, d)),
  ]);
  const pre: QuestReads = { settings, stats, rows: new Map(window.map((d, i) => [d, rows[i] ?? null])) };
  const quests: StoredQuest[] = [];
  for (const d of dates) {
    try {
      quests.push(await ensureQuest(db, userId, d, today, undefined, pre));
    } catch (e) {
      if (!skipUnavailable || !(e instanceof AppError)) throw e;
    }
  }
  return quests;
}

// ------------------------------------------------------------------ ops

export type SyncOp =
  | {
      opId: string;
      type: "set_done";
      date: string;
      questId?: string;
      position: number;
      setIndex: number;
      amount: number;
    }
  | {
      opId: string;
      type: "exercise_rated";
      date: string;
      questId?: string;
      position: number;
      rating: Rating;
      at?: number;
    }
  | {
      opId: string;
      type: "checkin";
      date: string;
      energy?: number;
      soreness?: number;
      sleep?: number;
      pain: boolean;
      painArea?: string;
    };

/**
 * What finishing an exercise reads about the player that a sync never changes (settings, time zone)
 * or keeps in step as its ops are built (tracks, personal bests, titles): read once per sync, not per op.
 * If an op's writes then fail, the request fails with them, and this goes with it.
 */
interface PlayerCache {
  ready?: { settings: PlayerSettings & { startDate: string }; tracks: TrackState[] };
  bests?: PersonalBest[];
  titles?: string[];
  tz?: string;
}

/** What an op changes, written by the caller together with the op's receipt, and the events it brings. */
interface OpResult {
  writes: D1PreparedStatement[];
  events: GameEvent[];
}

/**
 * The most D1 round trips [op] can take, its day's quest being loaded already ([dayLoaded]) or not and
 * the player's reads cached ([cache]) or not. `applyOps` warns when an op takes more.
 */
function opCallsAtMost(op: SyncOp, dayLoaded: boolean, cache: PlayerCache): number {
  const ready = cache.ready ? 0 : 1; // settings and tracks
  if (op.type === "checkin") return ready + 1 + 1; // the day's stored quest, then the writes
  // ensureQuest: settings, the stored quest, stats, then (to build the day) what building reads, the insert
  const day = dayLoaded ? 0 : 5;
  if (op.type === "set_done") return day + 1;
  // finalizeExercise: stats, history and a streak past it each time, the rest once; then the writes
  const once = ready + (cache.bests ? 0 : 1) + (cache.tz ? 0 : 1) + (cache.titles ? 0 : 1);
  return day + once + 3 + 1;
}

/**
 * The most D1 round trips a sync's answer takes after its ops, [days] being the days it may build
 * (today, tomorrow and each day a check-in sent back to be built again): the Rift, the status (its
 * reads, and a streak past them) and the quests (one read, and two for each day built).
 */
export const syncAnswerCalls = (days: number) => RIFT_HITS_MAX_CALLS + 2 + 1 + 2 * days;

/**
 * Applies a sync's ops in order; [tz] is the player's time zone when the caller has it (one read
 * fewer). Given [calls] (the request's D1 round trips so far), an op starts only while what it may
 * take (`opCallsAtMost`) and the answer (`syncAnswerCalls`) still fit in D1's limit per request, with
 * the sign-in check before it (the first op always starts): the ops left are neither applied nor
 * skipped, so the phone sends them again in its next request, and `waiting` counts them. A long
 * offline stretch arrives over several requests instead of failing every one of them for good.
 * `answerDays` is what the answer may build, and `settings` the player's (once an op has read them).
 */
export async function applyOps(
  db: D1Database,
  userId: string,
  ops: SyncOp[],
  today: string,
  tz?: string,
  calls?: () => number,
) {
  const applied: string[] = [];
  const skipped: { opId: string; reason: string }[] = [];
  const events: GameEvent[] = [];
  const dates = new Set<string>();
  const receipts = await receiptsOf(db, userId, ops);
  // The quest each day's ops act on, kept in step with what they wrote: once an op is stored its quest
  // is touched, and ensureQuest would load it again exactly as it is.
  const quests = new Map<string, StoredQuest>();
  const player: PlayerCache = { tz };
  const answerDays = new Set([today, addDays(today, 1)]);
  let waiting = 0;
  let held = false; // a new op waited: every new op after it does too, so they arrive again in order
  for (const op of ops) {
    const seen = receipts.get(op.opId);
    const cost = seen !== undefined ? 0 : opCallsAtMost(op, quests.has(op.date), player);
    // A check-in may send its day back to be built (even one applied before, if its answer was cut off).
    const days = op.type === "checkin" ? new Set([...answerDays, op.date]).size : answerDays.size;
    const answered = applied.length + skipped.length > 0; // the first op always goes ahead
    if (
      calls &&
      answered &&
      ((seen === undefined && held) || 1 + calls() + cost + syncAnswerCalls(days) > D1_CALLS_PER_REQUEST)
    ) {
      waiting++;
      if (seen === undefined) held = true;
      continue;
    }
    if (op.type === "checkin") answerDays.add(op.date);
    if (seen !== undefined) {
      // Already applied: an idempotent replay. The phone sends an op again only when it never got
      // the reply, so the reply says the same again: its day and its celebrations.
      applied.push(op.opId);
      dates.add(op.date);
      if (seen) events.push(...(JSON.parse(seen) as GameEvent[]));
      continue;
    }
    const before = calls?.();
    try {
      dates.add(op.date);
      let result: OpResult;
      let quest: StoredQuest | undefined;
      if (op.type === "checkin") result = { writes: await checkinWrites(db, userId, op, today, player), events: [] };
      else {
        quest = quests.get(op.date) ?? (await ensureQuest(db, userId, op.date, today, op.questId));
        const ex = quest.exercises.find((e) => e.position === op.position);
        if (!ex) throw new AppError("bad_request", "No such exercise");
        result =
          op.type === "set_done"
            ? { writes: setDoneWrites(db, quest, ex, op.setIndex, op.amount), events: [] }
            : await finalizeExercise(db, userId, quest, ex, op.rating, today, op.at, player);
      }
      // The op and its receipt are one batch, so one transaction: a sync cut off midway (the phone
      // disconnected, which cancels the request) leaves every op applied in full or not at all.
      const eventsJson = result.events.length > 0 ? JSON.stringify(result.events) : null;
      await db.batch([
        ...result.writes,
        db
          .prepare(
            "INSERT INTO sync_ops (client_op_id, user_id, op_type, applied_at, events_json) VALUES (?, ?, ?, ?, ?)",
          )
          .bind(op.opId, userId, op.type, Date.now(), eventsJson),
      ]);
      receipts.set(op.opId, null); // the same op twice in one batch: the second changes nothing, and this reply has its events
      if (quest) quests.set(op.date, quest);
      else quests.delete(op.date); // a check-in may rebuild its day
      events.push(...result.events);
      applied.push(op.opId);
    } catch (e) {
      if (isUniqueError(e, "sync_ops.client_op_id")) {
        // Another request stored this op meanwhile (the phone sent it again while the first request
        // was still running); this one's batch wrote nothing. Answer as a replay. What this request
        // read before is out of date now, so its day is read again and new ops wait for the next request.
        const r = await db
          .prepare("SELECT events_json AS eventsJson FROM sync_ops WHERE client_op_id = ? AND user_id = ?")
          .bind(op.opId, userId)
          .first<{ eventsJson: string | null }>();
        quests.delete(op.date);
        held = true;
        if (!r) {
          skipped.push({ opId: op.opId, reason: "That action id is already used." });
          continue;
        }
        receipts.set(op.opId, r.eventsJson);
        applied.push(op.opId);
        dates.add(op.date);
        if (r.eventsJson) events.push(...(JSON.parse(r.eventsJson) as GameEvent[]));
        continue;
      }
      if (!(e instanceof AppError)) throw e;
      skipped.push({ opId: op.opId, reason: e.message });
    }
    if (calls && before !== undefined && calls() - before > cost)
      console.warn("a sync op took more D1 round trips than allowed for", {
        type: op.type,
        calls: calls() - before,
        cost,
      });
  }
  return {
    applied,
    skipped,
    events,
    dates: [...dates],
    waiting,
    answerDays: answerDays.size,
    settings: player.ready?.settings ?? null,
  };
}

/**
 * The receipts of the ops already applied (their events, or null): 90 ids per statement (D1 binds 100
 * at most), all statements in one round trip.
 */
async function receiptsOf(db: D1Database, userId: string, ops: SyncOp[]): Promise<Map<string, string | null>> {
  const found = new Map<string, string | null>();
  const ids = [...new Set(ops.map((o) => o.opId))];
  const reads: Read<{ opId: string; eventsJson: string | null }[]>[] = [];
  for (let i = 0; i < ids.length; i += 90) {
    const chunk = ids.slice(i, i + 90);
    reads.push({
      stmt: db
        .prepare(
          `SELECT client_op_id AS opId, events_json AS eventsJson FROM sync_ops
           WHERE user_id = ? AND client_op_id IN (${chunk.map(() => "?").join(", ")})`,
        )
        .bind(userId, ...chunk),
      parse: (rows) => rows as { opId: string; eventsJson: string | null }[],
    });
  }
  for (const rows of await readTogether(db, reads)) for (const r of rows) found.set(r.opId, r.eventsJson);
  return found;
}

async function checkinWrites(
  db: D1Database,
  userId: string,
  op: Extract<SyncOp, { type: "checkin" }>,
  today: string,
  cache: PlayerCache,
): Promise<D1PreparedStatement[]> {
  // The same days as quests: a check-in saved offline arrives with the training it came with,
  // days later, and its day must still turn into the same quest the phone showed.
  const off = daysBetween(today, op.date);
  if (off > 1 || off < -7) throw new AppError("bad_request", "Check-ins are kept from 7 days ago to tomorrow.");
  const { settings } = (cache.ready ??= await requireReady(db, userId));
  if (daysBetween(settings.startDate, op.date) < 0)
    throw new AppError("bad_request", "That day is before your Awakening.");
  const writes = [
    db
      .prepare(
        `INSERT INTO checkins (user_id, local_date, energy, soreness, sleep, pain, pain_area, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
       ON CONFLICT (user_id, local_date) DO UPDATE SET energy = excluded.energy, soreness = excluded.soreness, sleep = excluded.sleep,
         pain = excluded.pain, pain_area = excluded.pain_area`,
      )
      .bind(
        userId,
        op.date,
        op.energy ?? null,
        op.soreness ?? null,
        op.sleep ?? null,
        op.pain ? 1 : 0,
        op.pain ? (op.painArea ?? null) : null,
        Date.now(),
      ),
  ];
  // Pain changes the day: an untouched quest is regenerated (pain -> gentle mobility only).
  const quest = await loadQuest(db, userId, op.date);
  if (quest && !touched(quest)) writes.push(db.prepare("DELETE FROM daily_quests WHERE id = ?").bind(quest.id));
  return writes;
}

function setDoneWrites(
  db: D1Database,
  quest: StoredQuest,
  ex: StoredExercise,
  setIndex: number,
  amount: number,
): D1PreparedStatement[] {
  if (ex.finalized) throw new AppError("conflict", "Exercise already finished");
  if (setIndex < 0 || setIndex >= ex.amounts.length) throw new AppError("bad_request", "No such set");
  const done = [...ex.done];
  done[setIndex] = amount;
  ex.done = done;
  return [
    db
      .prepare("UPDATE quest_exercises SET done_json = ? WHERE quest_id = ? AND position = ?")
      .bind(JSON.stringify(done), quest.id, ex.position),
  ];
}

/** Plausibility: a set can't exceed 3x its prescription or the absolute maximum; clamp and flag. */
function plausible(ex: StoredExercise): { done: number[]; flagged: boolean } {
  let flagged = false;
  const done = ex.amounts.map((a, i) => {
    const d = Math.max(0, Math.floor(ex.done[i] ?? 0));
    const cap = Math.min(a * 3, MAX_SET[ex.unit]);
    if (d > cap) flagged = true;
    return Math.min(d, cap);
  });
  return { done, flagged };
}

async function finalizeExercise(
  db: D1Database,
  userId: string,
  quest: StoredQuest,
  ex: StoredExercise,
  rating: Rating,
  today: string,
  at?: number,
  cache: PlayerCache = {},
): Promise<OpResult> {
  if (ex.finalized) return { writes: [], events: [] };
  const events: GameEvent[] = [];
  const { settings, tracks } = (cache.ready ??= await requireReady(db, userId));
  const stats = (await getStats(db, userId))!;
  const before = { ...stats };
  const { done, flagged } = plausible(ex);
  const pct = exerciseCompletion(ex.amounts, done);
  const history = await getHistory(db, userId, quest.date);
  const ctx = { trainingDays: settings.trainingDays, limitations: settings.limitations, startDate: settings.startDate };
  const streakBefore = currentStreak(ctx, history, addDays(quest.date, -1));
  const stmts: D1PreparedStatement[] = [];
  let best = 0; // this exercise's best set, for personal bests

  // progression (normal quests only; the engine enforces that)
  if (ex.track !== "mobility") {
    const st = tracks.find((t) => t.track === ex.track)!;
    const r = applySession(
      st,
      { kind: quest.kind, exerciseStage: ex.stage, prescribed: ex.amounts, done, rating, adapted: ex.adapted },
      settings.limitations,
    );
    if (r.state !== st) {
      stmts.push(saveTrackStmt(db, userId, r.state));
      stats.stateVersion++;
      tracks[tracks.indexOf(st)] = r.state; // as stored once the writes are
    }
    if (r.stageUp) {
      events.push({
        type: "stage_up",
        track: ex.track,
        fromStage: st.stage,
        toStage: r.state.stage,
        exerciseId: cfg.ladders.tracks[ex.track][r.state.stage]!.id,
      });
    }
    best = Math.max(0, ...done);
    if (best > 0) {
      stmts.push(
        db
          .prepare(
            `INSERT INTO personal_bests (user_id, track, stage, best_amount, updated_at) VALUES (?, ?, ?, ?, ?)
             ON CONFLICT (user_id, track, stage) DO UPDATE SET best_amount = MAX(best_amount, excluded.best_amount), updated_at = excluded.updated_at`,
          )
          .bind(userId, ex.track, ex.stage, best, Date.now()),
      );
    }
    if (pct === 100) stats[STAT_OF[ex.track]]++;
  }
  if (rating === "hard") stats.hardRatings++;

  // XP for this exercise
  const xp = exerciseXp(ex.stage, pct, streakBefore);
  if (xp > 0) {
    events.push({ type: "xp", amount: xp, reason: "exercise", exerciseId: ex.exerciseId });
    stats.xp += xp;
    stmts.push(
      db
        .prepare(
          "INSERT INTO xp_events (id, user_id, source, source_id, amount, multiplier, created_at) VALUES (?, ?, 'exercise', ?, ?, ?, ?)",
        )
        .bind(uuid(), userId, `${quest.id}:${ex.position}`, xp, 1 + Math.min(streakBefore, 10) * 0.05, Date.now()),
    );
  }

  stmts.push(
    db
      .prepare(
        "UPDATE quest_exercises SET done_json = ?, rating = ?, finalized_at = ?, flagged = ? WHERE quest_id = ? AND position = ?",
      )
      .bind(JSON.stringify(done), rating, Date.now(), flagged ? 1 : 0, quest.id, ex.position),
  );
  ex.done = done;
  ex.finalized = true;
  ex.rating = rating;

  // quest completion + volume
  const allDone = quest.exercises.map((e) => (e.finalized ? (e.done as number[]) : e.done.map((d) => d ?? 0)));
  const completion = questCompletion(quest.exercises, allDone);
  const volume: DayRecord["volume"] = {};
  for (const e of quest.exercises) {
    if (e.track === "mobility") continue;
    const sumDone = (e.done as (number | null)[]).reduce<number>((a, b) => a + (b ?? 0), 0);
    volume[e.track] = (volume[e.track] ?? 0) + sumDone * (cfg.rules.progression.stageWeightQuarters + e.stage);
  }
  const finished = quest.exercises.every((e) => e.finalized);
  const nowMs = at ?? Date.now();
  stmts.push(
    db
      .prepare("UPDATE daily_quests SET completion = ?, volume_json = ?, completed_at = ?, updated_at = ? WHERE id = ?")
      .bind(completion, JSON.stringify(volume), finished ? nowMs : null, Date.now(), quest.id),
  );

  if (finished) {
    events.push({ type: "quest_completed", date: quest.date, completion });
    const bonus = questBonusXp(quest.kind, completion, streakBefore);
    if (bonus > 0) {
      events.push({ type: "xp", amount: bonus, reason: "quest_bonus" });
      stats.xp += bonus;
      stmts.push(
        db
          .prepare(
            "INSERT INTO xp_events (id, user_id, source, source_id, amount, multiplier, created_at) VALUES (?, ?, 'quest_bonus', ?, ?, ?, ?)",
          )
          .bind(uuid(), userId, quest.id, bonus, 1 + Math.min(streakBefore, 10) * 0.05, Date.now()),
      );
    }
    if (completion >= cfg.streakMinPercent) stats.questsCompleted++;
    if (quest.kind === "slipping" && completion >= cfg.streakMinPercent) stats.slippingCompleted++;
  }

  // streak (including this quest), level, titles, rank
  const historyNow = [...history, { date: quest.date, kind: quest.kind, completion, volume }];
  stats.streak = await streakThrough(db, userId, ctx, historyNow, today);
  stats.bestStreak = Math.max(stats.bestStreak, stats.streak);
  const level = levelForTotalXp(stats.xp, bundledProgression.levelCurve).level;
  if (level > stats.level) events.push({ type: "level_up", from: stats.level, to: level });
  stats.level = level;

  // Titles and rank count this exercise: personal bests and stages as they are once the writes are stored.
  const bests = (cache.bests ??= await getBests(db, userId));
  if (ex.track !== "mobility" && best > 0) {
    const pb = bests.find((b) => b.track === ex.track && b.stage === ex.stage);
    if (pb) pb.amount = Math.max(pb.amount, best);
    else bests.push({ track: ex.track, stage: ex.stage, amount: best });
  }
  const trackStages = Object.fromEntries(tracks.map((t) => [t.track, t.stage])) as Record<Track, number>;
  const tz = (cache.tz ??= await getTimezone(db, userId));
  const rank = evaluateRank({
    level: stats.level,
    bests,
    bestStreak: stats.bestStreak,
    currentRank: stats.rank,
    limitations: settings.limitations,
  });
  const owned = (cache.titles ??= await getOwnedTitles(db, userId));
  const titles = newTitles(
    {
      questsCompleted: stats.questsCompleted,
      bestStreak: stats.bestStreak,
      trackStages,
      bests,
      slippingCompleted: stats.slippingCompleted,
      hardRatings: stats.hardRatings,
      level: stats.level,
      rank,
      dungeonsCleared: stats.dungeonsCleared,
      stats: {
        strength: stats.strength,
        endurance: stats.endurance,
        agility: stats.agility,
        vitality: stats.vitality,
      },
      lastCompletionHour: finished && completion >= cfg.streakMinPercent ? localHour(tz, nowMs) : undefined,
      limitations: settings.limitations,
    },
    owned,
  );
  owned.push(...titles);
  const after: D1PreparedStatement[] = titles.map((t) =>
    db
      .prepare("INSERT OR IGNORE INTO player_titles (user_id, title_id, unlocked_at) VALUES (?, ?, ?)")
      .bind(userId, t, Date.now()),
  );
  titles.forEach((t) => events.push({ type: "title_unlocked", titleId: t }));
  const statsOf = (s: typeof stats) => ({
    strength: s.strength,
    endurance: s.endurance,
    agility: s.agility,
    vitality: s.vitality,
    level: s.level,
  });
  if (rank !== stats.rank) {
    events.push({
      type: "rank_up",
      from: stats.rank,
      to: rank,
      statsBefore: statsOf(before),
      statsAfter: statsOf(stats),
    });
    after.push(
      db
        .prepare(
          "INSERT INTO rank_history (id, user_id, from_rank, to_rank, stats_snapshot, created_at) VALUES (?, ?, ?, ?, ?, ?)",
        )
        .bind(
          uuid(),
          userId,
          stats.rank,
          rank,
          JSON.stringify({ before: statsOf(before), after: statsOf(stats) }),
          Date.now(),
        ),
    );
    stats.rank = rank;
  }
  after.push(
    db
      .prepare(
        // xp and state_version are added, not overwritten, so what other requests write meanwhile is kept:
        // a Rift bonus (services/rift.ts), or a settings change that must rebuild upcoming quests (routes/me.ts).
        `UPDATE player_stats SET level = ?, xp = xp + ?, strength = ?, endurance = ?, agility = ?, vitality = ?, rank = ?, streak = ?, best_streak = ?,
           state_version = state_version + ?, quests_completed = ?, slipping_completed = ?, hard_ratings = ?, updated_at = ? WHERE user_id = ?`,
      )
      .bind(
        stats.level,
        stats.xp - before.xp,
        stats.strength,
        stats.endurance,
        stats.agility,
        stats.vitality,
        stats.rank,
        stats.streak,
        stats.bestStreak,
        stats.stateVersion - before.stateVersion,
        stats.questsCompleted,
        stats.slippingCompleted,
        stats.hardRatings,
        Date.now(),
        userId,
      ),
  );
  return { writes: [...stmts, ...after], events };
}

/** Scheduled rest days left in the current ISO week, counting today. */
export function restDaysLeftThisWeek(trainingDays: number[], today: string): number {
  const wd = isoWeekday(today);
  return restDays(cfg, trainingDays).filter((d) => d >= wd).length;
}
