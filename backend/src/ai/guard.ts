import type { MiddlewareHandler } from "hono";
import { errorBody } from "../lib/errors";
import type { AppBindings } from "../lib/types";
import { rateLimit } from "../middleware/rate-limit";

/**
 * AI is OFF unless BOTH the AI_ENABLED var is "true" AND the provider key is
 * present. Staging/production ship with AI_ENABLED="false" and no key, so no
 * request can reach the NVIDIA API until Phase 1.5 turns it on deliberately.
 */
export function isAiEnabled(env: Pick<Env, "AI_ENABLED" | "NVIDIA_API_KEY">): boolean {
  return env.AI_ENABLED === "true" && typeof env.NVIDIA_API_KEY === "string" && env.NVIDIA_API_KEY.length > 0;
}

/**
 * Every route that can call the AI provider MUST be mounted behind this:
 *   1. AI switched on (else 503 ai_disabled)
 *   2. an authenticated user (c.get("userId"), set by auth middleware in Phase 1; else 401)
 *   3. a per-user AI rate limit (RL_AI, 10/min)
 */
export const requireAi: MiddlewareHandler<AppBindings> = async (c, next) => {
  if (!isAiEnabled(c.env)) {
    return c.json(errorBody("forbidden", "AI features are switched off on this server.", c.get("requestId")), 503);
  }
  const userId = (c.var as Record<string, unknown>)["userId"];
  if (typeof userId !== "string" || userId.length === 0) {
    return c.json(errorBody("unauthorized", "Sign in required.", c.get("requestId")), 401);
  }
  return rateLimit("RL_AI", () => userId)(c, next);
};
