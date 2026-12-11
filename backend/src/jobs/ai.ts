/** AI quest tuning jobs (ADR-0013): hourly cron enqueues, the queue consumer tunes. */
import { openAiCompatibleChat, type ChatFn } from "../ai/client";
import { isAiEnabled } from "../ai/guard";
import { tuneQuest, type TuneJob } from "../ai/tune";
import { addDays } from "../domain/game";
import { localDate, localHour } from "../lib/time";

/** Only opted-in Challengers who had a quest in the last week (others get rules + the slipping path). */
const ACTIVE_DAYS = 7;

/**
 * Hourly: queue today's tuning for every active Challenger whose local day just
 * started (local hour 0). Nothing is read or queued while AI is off.
 */
export async function enqueueDailyTuning(env: Env, nowMs = Date.now()): Promise<{ enqueued: number }> {
  if (!isAiEnabled(env) || !env.AI_QUEUE) return { enqueued: 0 };
  const since = addDays(new Date(nowMs).toISOString().slice(0, 10), -ACTIVE_DAYS - 1);
  const { results } = await env.DB.prepare(
    `SELECT u.id, u.timezone FROM users u JOIN player_settings s ON s.user_id = u.id
     WHERE u.deleted_at IS NULL AND s.start_date IS NOT NULL AND s.ai_tuning_at IS NOT NULL
       AND EXISTS (SELECT 1 FROM daily_quests q WHERE q.user_id = u.id AND q.local_date >= ?)`,
  )
    .bind(since)
    .all<{ id: string; timezone: string }>();
  const jobs: TuneJob[] = results
    .filter((u) => localHour(u.timezone, nowMs) === 0)
    .map((u) => ({ userId: u.id, date: localDate(u.timezone, nowMs), trigger: "cron" }));
  for (let i = 0; i < jobs.length; i += 100) {
    await env.AI_QUEUE.sendBatch(jobs.slice(i, i + 100).map((body) => ({ body })));
  }
  console.info("ai tuning enqueued", { enqueued: jobs.length });
  return { enqueued: jobs.length };
}

const isJob = (b: unknown): b is TuneJob => {
  const j = b as Partial<TuneJob>;
  return (
    typeof j?.userId === "string" && typeof j.date === "string" && (j.trigger === "cron" || j.trigger === "checkin")
  );
};

/** Queue consumer. Provider failures are recorded and fall back to rules; only unexpected errors retry. */
export async function handleTuningBatch(batch: MessageBatch<unknown>, env: Env, chat?: ChatFn): Promise<void> {
  const call = chat ?? openAiCompatibleChat(env);
  for (const msg of batch.messages) {
    if (!isJob(msg.body)) {
      msg.ack();
      continue;
    }
    try {
      const outcome = await tuneQuest(env, msg.body, call);
      console.info("ai tuning", { trigger: msg.body.trigger, ...outcome });
      msg.ack();
    } catch (e) {
      console.error("ai tuning failed", { error: (e as Error).message });
      msg.retry();
    }
  }
}
