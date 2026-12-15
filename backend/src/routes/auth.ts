import { createRoute, OpenAPIHono, z } from "@hono/zod-openapi";
import { randomToken, sha256Hex, uuid } from "../lib/auth/crypto";
import { PURGE_AFTER_MS } from "../jobs/cleanup";
import { verifyGoogleIdToken } from "../lib/auth/google";
import { issueTokens, revokeByToken, rotateRefreshToken } from "../lib/auth/session";
import { emailSenderFor } from "../lib/email";
import { AppError, ErrorResponseSchema, isUniqueError } from "../lib/errors";
import type { AppBindings } from "../lib/types";
import { rateLimit } from "../middleware/rate-limit";
import { TokenPairSchema } from "./schemas";

const MAGIC_LINK_TTL_MS = 15 * 60 * 1000;
const json = <T extends z.ZodType>(schema: T) => ({ content: { "application/json": { schema } } });
const errors = {
  400: { description: "Bad request", ...json(ErrorResponseSchema) },
  401: { description: "Not signed in", ...json(ErrorResponseSchema) },
  429: { description: "Too many requests", ...json(ErrorResponseSchema) },
};

/** Find or create the user behind an identity (Google sub, or email for magic links). */
const DAY_MS = 24 * 3600 * 1000;

/**
 * A deleted account can't sign in until the daily cleanup erases it (30 days
 * on, at its next run), so the person learns when they can start again.
 */
export function deletedMessage(deletedAt: number, now: number): string {
  const days = Math.max(1, Math.ceil((deletedAt + PURGE_AFTER_MS - now) / DAY_MS) + 1);
  return `This account was deleted. It is erased within ${days} day${days === 1 ? "" : "s"}; after that you can start again with the same sign-in.`;
}

async function userFor(
  env: Env,
  provider: "google" | "email",
  subject: string,
  email: string,
  retried = false,
): Promise<{ userId: string; isNew: boolean }> {
  const found = await env.DB.prepare(
    "SELECT i.user_id, u.deleted_at FROM auth_identities i JOIN users u ON u.id = i.user_id WHERE i.provider = ? AND i.subject = ?",
  )
    .bind(provider, subject)
    .first<{ user_id: string; deleted_at: number | null }>();
  if (found) {
    if (found.deleted_at !== null) throw new AppError("forbidden", deletedMessage(found.deleted_at, Date.now()));
    return { userId: found.user_id, isNew: false };
  }
  const userId = uuid();
  const now = Date.now();
  try {
    await env.DB.batch([
      env.DB.prepare("INSERT INTO users (id, created_at, updated_at) VALUES (?, ?, ?)").bind(userId, now, now),
      env.DB.prepare(
        "INSERT INTO auth_identities (id, user_id, provider, subject, email, created_at) VALUES (?, ?, ?, ?, ?, ?)",
      ).bind(uuid(), userId, provider, subject, email, now),
    ]);
  } catch (e) {
    // The same first sign-in arrived twice at once (a double tap): the other request made the account
    // (this batch wrote nothing), so sign in to that one.
    if (!retried && isUniqueError(e, "auth_identities")) return userFor(env, provider, subject, email, true);
    throw e;
  }
  return { userId, isNew: true };
}

const google = createRoute({
  method: "post",
  path: "/v1/auth/google",
  tags: ["auth"],
  summary: "Sign in with a Google ID token (Android Credential Manager)",
  request: { body: json(z.object({ idToken: z.string().min(20).max(8192) })) },
  responses: { 200: { description: "Signed in", ...json(TokenPairSchema) }, ...errors },
});

const magicStart = createRoute({
  method: "post",
  path: "/v1/auth/magic-link",
  tags: ["auth"],
  summary: "Dev/staging only: send a sign-in link (written to the server log; no email provider yet)",
  request: { body: json(z.object({ email: z.string().email().max(254) })) },
  responses: {
    202: {
      description: "Link sent (logged)",
      ...json(z.object({ sent: z.literal(true), devToken: z.string().optional() })),
    },
    404: { description: "Disabled on this server", ...json(ErrorResponseSchema) },
    ...errors,
  },
});

const magicVerify = createRoute({
  method: "post",
  path: "/v1/auth/magic-link/verify",
  tags: ["auth"],
  summary: "Dev/staging only: exchange a magic-link token for a session",
  request: { body: json(z.object({ token: z.string().min(20).max(200) })) },
  responses: {
    200: { description: "Signed in", ...json(TokenPairSchema) },
    404: { description: "Disabled", ...json(ErrorResponseSchema) },
    ...errors,
  },
});

const refresh = createRoute({
  method: "post",
  path: "/v1/auth/refresh",
  tags: ["auth"],
  summary: "Rotate a refresh token (each works once; reuse revokes the session, unless the reply was lost)",
  request: { body: json(z.object({ refreshToken: z.string().min(20).max(200) })) },
  responses: { 200: { description: "New tokens", ...json(TokenPairSchema) }, ...errors },
});

const logout = createRoute({
  method: "post",
  path: "/v1/auth/logout",
  tags: ["auth"],
  summary: "End this session",
  request: { body: json(z.object({ refreshToken: z.string().min(20).max(200) })) },
  responses: { 204: { description: "Signed out" }, ...errors },
});

export const authRoutes = new OpenAPIHono<AppBindings>();
authRoutes.use("/v1/auth/*", rateLimit("RL_AUTH"));

authRoutes.openapi(google, async (c) => {
  const { idToken } = c.req.valid("json");
  const id = await verifyGoogleIdToken(idToken, c.env.GOOGLE_WEB_CLIENT_ID);
  const { userId, isNew } = await userFor(c.env, "google", id.sub, id.email);
  return c.json({ ...(await issueTokens(c.env, userId)), isNewUser: isNew }, 200);
});

authRoutes.openapi(magicStart, async (c) => {
  if (c.env.MAGIC_LINKS_ENABLED !== "true") throw new AppError("not_found", "Route not found");
  const email = c.req.valid("json").email.trim().toLowerCase();
  const recent = await c.env.DB.prepare("SELECT COUNT(*) AS n FROM magic_links WHERE email = ? AND created_at > ?")
    .bind(email, Date.now() - MAGIC_LINK_TTL_MS)
    .first<{ n: number }>();
  if ((recent?.n ?? 0) >= 3) throw new AppError("rate_limited", "Too many links. Try again in 15 minutes.");
  const token = randomToken(32);
  const now = Date.now();
  await c.env.DB.prepare("INSERT INTO magic_links (token_hash, email, created_at, expires_at) VALUES (?, ?, ?, ?)")
    .bind(await sha256Hex(token), email, now, now + MAGIC_LINK_TTL_MS)
    .run();
  await emailSenderFor(c.env).send({
    to: email,
    subject: "Your Rank Zero sign-in link",
    text: `Open on your phone to sign in (valid 15 minutes):\nrankzero://auth/magic?token=${token}`,
  });
  // Local dev only: hand the token back so tests and `wrangler dev` don't need logs.
  return c.json({ sent: true as const, ...(c.env.APP_ENV === "dev" ? { devToken: token } : {}) }, 202);
});

authRoutes.openapi(magicVerify, async (c) => {
  if (c.env.MAGIC_LINKS_ENABLED !== "true") throw new AppError("not_found", "Route not found");
  const hash = await sha256Hex(c.req.valid("json").token);
  const row = await c.env.DB.prepare("SELECT email, expires_at, used_at FROM magic_links WHERE token_hash = ?")
    .bind(hash)
    .first<{ email: string; expires_at: number; used_at: number | null }>();
  if (!row || row.used_at !== null || row.expires_at < Date.now())
    throw new AppError("unauthorized", "This link has expired. Ask for a new one.");
  const res = await c.env.DB.prepare("UPDATE magic_links SET used_at = ? WHERE token_hash = ? AND used_at IS NULL")
    .bind(Date.now(), hash)
    .run();
  if (res.meta.changes !== 1) throw new AppError("unauthorized", "This link was already used.");
  const { userId, isNew } = await userFor(c.env, "email", row.email, row.email);
  return c.json({ ...(await issueTokens(c.env, userId)), isNewUser: isNew }, 200);
});

authRoutes.openapi(refresh, async (c) => {
  return c.json({ ...(await rotateRefreshToken(c.env, c.req.valid("json").refreshToken)), isNewUser: false }, 200);
});

authRoutes.openapi(logout, async (c) => {
  await revokeByToken(c.env, c.req.valid("json").refreshToken);
  return c.body(null, 204);
});
