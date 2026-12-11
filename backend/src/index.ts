import { app } from "./app";
import { enqueueDailyTuning, handleTuningBatch } from "./jobs/ai";
import { dailyCleanup } from "./jobs/cleanup";

export { PartyRoom } from "./do/party-room";

/** Cron expressions (wrangler.jsonc, per env). */
export const CRON_DAILY_CLEANUP = "17 3 * * *";
export const CRON_HOURLY_AI = "7 * * * *";

export default {
  fetch: app.fetch,
  async scheduled(controller, env, ctx) {
    if (controller.cron === CRON_HOURLY_AI) ctx.waitUntil(enqueueDailyTuning(env));
    else ctx.waitUntil(dailyCleanup(env));
  },
  async queue(batch, env) {
    await handleTuningBatch(batch, env);
  },
} satisfies ExportedHandler<Env>;
