import type { Context, MiddlewareHandler } from "hono";
import { errorBody } from "../lib/errors";
import type { AppBindings } from "../lib/types";

type LimiterName = "RL_PUBLIC" | "RL_AI" | "RL_AUTH" | "RL_SOCIAL" | "RL_USERNAME";

/** Best client key we have before auth exists: Cloudflare's connecting IP. */
export function clientIp(c: Context<AppBindings>): string {
  return c.req.header("cf-connecting-ip") ?? c.req.header("x-forwarded-for")?.split(",")[0]?.trim() ?? "unknown";
}

/**
 * Workers Rate Limiting binding as Hono middleware. Limits are per Cloudflare
 * location and approximate (good for abuse/cost protection, not billing).
 */
export function rateLimit(
  limiter: LimiterName,
  keyOf: (c: Context<AppBindings>) => string = clientIp,
): MiddlewareHandler<AppBindings> {
  return async (c, next) => {
    const binding = c.env[limiter];
    const { success } = await binding.limit({ key: `${limiter}:${keyOf(c)}` });
    if (!success) {
      c.header("Retry-After", "60");
      return c.json(errorBody("rate_limited", "Too many requests. Try again in a minute.", c.get("requestId")), 429);
    }
    await next();
  };
}
