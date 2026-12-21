import type { MiddlewareHandler } from "hono";
import { verifyAccessToken } from "../lib/auth/jwt";
import { AppError } from "../lib/errors";
import type { AppBindings } from "../lib/types";

/**
 * Requires `Authorization: Bearer <access token>` for a live (not deleted) account and an
 * active (non-revoked, non-expired) session. Sets `c.var.userId`, `c.var.sessionId`, and
 * `c.var.timezone` in a single D1 read.
 */
export const requireAuth: MiddlewareHandler<AppBindings> = async (c, next) => {
  if (c.get("userId")) return next();
  const header = c.req.header("authorization") ?? "";
  const match = /^Bearer (.+)$/i.exec(header);
  if (!match) throw new AppError("unauthorized", "Sign in required.");
  const { userId, sessionId } = await verifyAccessToken(match[1]!, c.env.JWT_SECRET);
  const now = Date.now();
  const row = await c.env.DB.prepare(
    `SELECT u.deleted_at, u.timezone,
            EXISTS(
              SELECT 1 FROM refresh_tokens r
              WHERE r.user_id = u.id AND r.family_id = ? AND r.revoked_at IS NULL AND r.expires_at > ?
            ) AS session_active
     FROM users u
     WHERE u.id = ?`,
  )
    .bind(sessionId, now, userId)
    .first<{ deleted_at: number | null; timezone: string | null; session_active: number }>();
  if (!row || row.deleted_at !== null || row.session_active !== 1) {
    throw new AppError("unauthorized", "Session expired. Please sign in again.");
  }
  c.set("userId", userId);
  c.set("sessionId", sessionId);
  c.set("timezone", row.timezone ?? "UTC");
  await next();
};
