import { app } from "./app";
import { enqueueDailyTuning, handleTuningBatch } from "./jobs/ai";
import { dailyCleanup } from "./jobs/cleanup";

import { CRON_HOURLY_AI } from "./jobs/crons";

// Every named export of this file is an entrypoint to the Workers runtime (a handler or a
// Durable Object class); `wrangler dev` refuses to start on anything else, so constants live
// in their own modules.
export { PartyRoom } from "./do/party-room";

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
