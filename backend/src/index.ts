import { app } from "./app";
import { dailyCleanup } from "./jobs/cleanup";

export default {
  fetch: app.fetch,
  async scheduled(_controller, env, ctx) {
    ctx.waitUntil(dailyCleanup(env));
  },
} satisfies ExportedHandler<Env>;
