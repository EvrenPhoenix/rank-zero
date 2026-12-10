import type { MiddlewareHandler } from "hono";
import { verifyAccessToken } from "../lib/auth/jwt";
import { AppError } from "../lib/errors";
import type { AppBindings } from "../lib/types";

/** Requires `Authorization: Bearer <access token>` for a live (not deleted) account; sets c.var.userId. */
export const requireAuth: MiddlewareHandler<AppBindings> = async (c, next) => {
  const header = c.req.header("authorization") ?? "";
  const match = /^Bearer (.+)$/i.exec(header);
  if (!match) throw new AppError("unauthorized", "Sign in required.");
  const userId = await verifyAccessToken(match[1]!, c.env.JWT_SECRET);
  const user = await c.env.DB.prepare("SELECT deleted_at FROM users WHERE id = ?")
    .bind(userId)
    .first<{ deleted_at: number | null }>();
  if (!user || user.deleted_at !== null) throw new AppError("unauthorized", "Sign in required.");
  c.set("userId", userId);
  await next();
};
