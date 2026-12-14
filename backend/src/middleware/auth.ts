import type { MiddlewareHandler } from "hono";
import { verifyAccessToken } from "../lib/auth/jwt";
import { AppError } from "../lib/errors";
import type { AppBindings } from "../lib/types";

/**
 * Requires `Authorization: Bearer <access token>` for a live (not deleted) account; sets c.var.userId
 * and c.var.timezone (read in the same query: most routes need the player's day). A path matched by
 * two of a group's patterns ("/v1/me" and "/v1/me/*") is checked once.
 */
export const requireAuth: MiddlewareHandler<AppBindings> = async (c, next) => {
  if (c.get("userId")) return next();
  const header = c.req.header("authorization") ?? "";
  const match = /^Bearer (.+)$/i.exec(header);
  if (!match) throw new AppError("unauthorized", "Sign in required.");
  const userId = await verifyAccessToken(match[1]!, c.env.JWT_SECRET);
  const user = await c.env.DB.prepare("SELECT deleted_at, timezone FROM users WHERE id = ?")
    .bind(userId)
    .first<{ deleted_at: number | null; timezone: string | null }>();
  if (!user || user.deleted_at !== null) throw new AppError("unauthorized", "Sign in required.");
  c.set("userId", userId);
  c.set("timezone", user.timezone ?? "UTC");
  await next();
};
