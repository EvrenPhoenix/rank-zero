/**
 * AI tuning of today's quest (ADR-0013). Runs in the queue consumer, never in
 * a request: the app always gets the rule quest at once, and an untouched
 * quest may be swapped for its tuned version a moment later.
 */
import { addDays, currentStreak, type Quest, type Rating } from "../domain/game";
import { AppError } from "../lib/errors";
import { localDate } from "../lib/time";
import { uuid } from "../lib/auth/crypto";
import { ensureQuest, replaceWithTuned, touched, type StoredQuest } from "../services/game";
import { getStats, historyRead, readTogether, settingsRead } from "../services/player";
import { AiCallError, type ChatFn } from "./client";
import { applyDecision, parseDecision } from "./decision";
import { isAiEnabled } from "./guard";
import { buildMessages, PROMPT_VERSION, type AiContext } from "./prompt";

export type TuneTrigger = "cron" | "checkin";
export interface TuneJob {
  userId: string;
  date: string;
  trigger: TuneTrigger;
}
export type TuneStatus = "applied" | "kept_rules" | "rejected" | "error" | "skipped";
export interface TuneOutcome {
  status: TuneStatus;
  reason?: string;
  action?: string;
}

/** AI attempts per Challenger per local day (cron + one check-in). */
export const MAX_AI_PER_USER_DAY = 2;
export const DEFAULT_AI_DAILY_CAP = 200;

type TuneEnv = Pick<Env, "DB" | "AI_ENABLED" | "NVIDIA_API_KEY" | "AI_MODEL"> & { AI_DAILY_CAP?: string };

const dailyCap = (env: TuneEnv) => {
  const n = Number(env.AI_DAILY_CAP);
  return Number.isInteger(n) && n >= 0 ? n : DEFAULT_AI_DAILY_CAP;
};

export async function tuneQuest(env: TuneEnv, job: TuneJob, chat: ChatFn, nowMs = Date.now()): Promise<TuneOutcome> {
  const skip = (reason: string): TuneOutcome => ({ status: "skipped", reason });
  if (!isAiEnabled(env)) return skip("ai_off");
  const db = env.DB;

  const user = await db
    .prepare(
      `SELECT u.timezone, s.ai_tuning_at FROM users u LEFT JOIN player_settings s ON s.user_id = u.id
       WHERE u.id = ? AND u.deleted_at IS NULL`,
    )
    .bind(job.userId)
    .first<{ timezone: string; ai_tuning_at: number | null }>();
  if (!user) return skip("no_user");
  // Opt-in only (owner decision 2026-12-11): nothing about a Challenger is sent without it.
  if (user.ai_tuning_at === null) return skip("not_opted_in");
  const today = localDate(user.timezone, nowMs);
  if (job.date !== today) return skip("not_today");

  const utcMidnight = Math.floor(nowMs / 86_400_000) * 86_400_000;
  const [mine, all] = await readTogether(db, [
    {
      stmt: db
        .prepare("SELECT COUNT(*) AS n FROM ai_generations WHERE user_id = ? AND local_date = ?")
        .bind(job.userId, today),
      parse: (rows) => Number((rows[0] as { n: number } | undefined)?.n ?? 0),
    },
    {
      stmt: db.prepare("SELECT COUNT(*) AS n FROM ai_generations WHERE created_at >= ?").bind(utcMidnight),
      parse: (rows) => Number((rows[0] as { n: number } | undefined)?.n ?? 0),
    },
  ]);
  if (mine >= MAX_AI_PER_USER_DAY) return skip("user_cap");
  if (all >= dailyCap(env)) return skip("global_cap");

  let quest: StoredQuest;
  try {
    quest = await ensureQuest(db, job.userId, today, today);
  } catch (e) {
    if (e instanceof AppError) return skip("not_ready");
    throw e;
  }
  if (quest.source === "ai") return skip("already_tuned");
  if (quest.kind !== "normal") return skip("not_normal");
  if (touched(quest)) return skip("touched");
  const stateVersion = (await getStats(db, job.userId))!.stateVersion;

  const record = async (
    o: TuneOutcome,
    call?: { latencyMs: number; tokensIn: number | null; tokensOut: number | null; model?: string },
  ) => {
    await db
      .prepare(
        `INSERT INTO ai_generations (id, user_id, local_date, trigger, status, action, reason, model, prompt_version, latency_ms, tokens_in, tokens_out, created_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      )
      .bind(
        uuid(),
        job.userId,
        today,
        job.trigger,
        o.status,
        o.action ?? null,
        o.reason ?? null,
        call?.model ?? env.AI_MODEL,
        PROMPT_VERSION,
        call?.latencyMs ?? null,
        call?.tokensIn ?? null,
        call?.tokensOut ?? null,
        nowMs,
      )
      .run();
    return o;
  };

  const ctx = await buildContext(db, job.userId, quest, today);
  let res;
  try {
    res = await chat(buildMessages(ctx));
  } catch (e) {
    return record({ status: "error", reason: e instanceof AiCallError ? e.code : "unexpected" });
  }
  const decision = parseDecision(res.text);
  if (!decision.ok) return record({ status: "rejected", reason: decision.reason }, res);
  const tuned = applyDecision(ctx.quest, decision.value);
  if (!tuned.ok) return record({ status: "rejected", reason: tuned.reason, action: decision.value.action }, res);
  const stored = await replaceWithTuned(db, job.userId, quest.id, tuned.value, stateVersion, today);
  return record(
    stored
      ? { status: "applied", action: decision.value.action, reason: decision.value.reasonKey }
      : { status: "kept_rules", action: decision.value.action, reason: "changed_meanwhile" },
    res,
  );
}

const asRuleQuest = (q: StoredQuest): Quest => ({
  date: q.date,
  kind: q.kind,
  dayType: q.dayType,
  messageKey: q.messageKey,
  exercises: q.exercises.map((e) => ({
    track: e.track,
    exerciseId: e.exerciseId,
    stage: e.stage,
    unit: e.unit,
    perSide: e.perSide,
    amounts: e.amounts,
    restS: e.restS,
  })),
});

export async function buildContext(
  db: D1Database,
  userId: string,
  quest: StoredQuest,
  today: string,
): Promise<AiContext> {
  const from = addDays(today, -7);
  const [readSettings, days, checkins, history] = await readTogether(db, [
    settingsRead(db, userId),
    {
      stmt: db
        .prepare(
          `SELECT q.local_date, q.kind, q.completion, e.rating FROM daily_quests q
             LEFT JOIN quest_exercises e ON e.quest_id = q.id
           WHERE q.user_id = ? AND q.local_date >= ? AND q.local_date < ? ORDER BY q.local_date, e.position`,
        )
        .bind(userId, from, today),
      parse: (rows) => rows as { local_date: string; kind: Quest["kind"]; completion: number; rating: Rating | null }[],
    },
    {
      stmt: db
        .prepare(
          `SELECT local_date, energy, soreness, sleep, pain, pain_area FROM checkins
           WHERE user_id = ? AND local_date > ? AND local_date <= ? ORDER BY local_date`,
        )
        .bind(userId, addDays(today, -3), today),
      parse: (rows) =>
        rows as {
          local_date: string;
          energy: number | null;
          soreness: number | null;
          sleep: number | null;
          pain: number;
          pain_area: string | null;
        }[],
    },
    historyRead(db, userId, today),
  ]);
  const settings = readSettings!;
  const startDate = settings.startDate ?? today;
  const byDate = new Map<string, AiContext["recentDays"][number]>();
  for (const r of days) {
    const d = byDate.get(r.local_date) ?? { date: r.local_date, kind: r.kind, completion: r.completion, ratings: [] };
    if (r.rating) d.ratings.push(r.rating);
    byDate.set(r.local_date, d);
  }
  const recentDays: AiContext["recentDays"] = [];
  for (let i = 7; i >= 1; i--) {
    const d = addDays(today, -i);
    if (d < startDate) continue;
    recentDays.push(byDate.get(d) ?? { date: d, kind: "none", completion: 0, ratings: [] });
  }
  const ctx = { trainingDays: settings.trainingDays, limitations: settings.limitations, startDate };
  // Goals, limitations and the note go to the model only with Personalisation (owner decision 2026-12-12).
  const personal = settings.aiPersonalAt !== null;
  return {
    goals: personal ? settings.goals : [],
    limitations: personal ? settings.limitations : [],
    limitationsNote: personal ? settings.limitationsNote : null,
    trainingDays: settings.trainingDays,
    streak: currentStreak(ctx, history, addDays(today, -1)),
    quest: asRuleQuest(quest),
    recentDays,
    checkins: checkins.map((c) => ({
      date: c.local_date,
      energy: c.energy,
      soreness: c.soreness,
      sleep: c.sleep,
      pain: c.pain === 1,
      painArea: c.pain_area,
    })),
  };
}
