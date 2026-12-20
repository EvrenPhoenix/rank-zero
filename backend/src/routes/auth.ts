import { createRoute, OpenAPIHono, z } from "@hono/zod-openapi";
import { randomToken, sha256Hex, uuid } from "../lib/auth/crypto";
import { verifyGoogleIdToken } from "../lib/auth/google";
import { issueTokens, revokeByToken, rotateRefreshToken } from "../lib/auth/session";
import { emailSenderFor } from "../lib/email";
import { AppError, ErrorResponseSchema, isUniqueError } from "../lib/errors";
import type { AppBindings } from "../lib/types";
import { rateLimit } from "../middleware/rate-limit";
import {
  checkUsernameAvailability,
  deletedAccountMessage,
  loginWithPassword,
  registerWithPassword,
  resetAccountPassword,
} from "../services/password-auth";
import { TokenPairSchema } from "./schemas";

const MAGIC_LINK_TTL_MS = 15 * 60 * 1000;
const json = <T extends z.ZodType>(schema: T) => ({ content: { "application/json": { schema } } });
const errors = {
  400: { description: "Bad request", ...json(ErrorResponseSchema) },
  401: { description: "Not signed in", ...json(ErrorResponseSchema) },
  403: { description: "Forbidden", ...json(ErrorResponseSchema) },
  404: { description: "Disabled on this server", ...json(ErrorResponseSchema) },
  409: { description: "Conflict", ...json(ErrorResponseSchema) },
  429: { description: "Too many requests", ...json(ErrorResponseSchema) },
};

/**
 * A deleted account can't sign in until the daily cleanup erases it (30 days
 * on, at its next run), so the person learns when they can start again.
 */
export { deletedAccountMessage as deletedMessage };

/** Find or create the user behind an identity (Google sub, or email for magic links). */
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
    if (found.deleted_at !== null) throw new AppError("forbidden", deletedAccountMessage(found.deleted_at, Date.now()));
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

const UsernameAvailabilitySchema = z
  .object({
    username: z.string(),
    available: z.boolean(),
    valid: z.boolean(),
    message: z.string(),
  })
  .openapi("UsernameAvailability");

const usernameAvailable = createRoute({
  method: "get",
  path: "/v1/auth/username-available",
  tags: ["auth"],
  summary: "Check if a username is valid and available (case-insensitive uniqueness)",
  request: { query: z.object({ username: z.string().min(1).max(40) }) },
  responses: { 200: { description: "Availability status", ...json(UsernameAvailabilitySchema) }, ...errors },
});

const registerPassword = createRoute({
  method: "post",
  path: "/v1/auth/register",
  tags: ["auth"],
  summary: "Create a temporary testing account with a username, account password and ownership password",
  request: {
    body: json(
      z.object({
        username: z.string().min(1).max(40),
        accountPassword: z.string().min(1).max(128),
        ownershipPassword: z.string().min(1).max(128),
      }),
    ),
  },
  responses: { 201: { description: "Account created and signed in", ...json(TokenPairSchema) }, ...errors },
});

const loginPassword = createRoute({
  method: "post",
  path: "/v1/auth/login",
  tags: ["auth"],
  summary: "Sign in with username (case-insensitive) and account password",
  request: {
    body: json(
      z.object({
        username: z.string().min(1).max(40),
        accountPassword: z.string().min(1).max(128),
      }),
    ),
  },
  responses: { 200: { description: "Signed in", ...json(TokenPairSchema) }, ...errors },
});

const resetPassword = createRoute({
  method: "post",
  path: "/v1/auth/reset-password",
  tags: ["auth"],
  summary: "Reset the account password using the ownership password (revokes all existing sessions)",
  request: {
    body: json(
      z.object({
        username: z.string().min(1).max(40),
        ownershipPassword: z.string().min(1).max(128),
        newAccountPassword: z.string().min(1).max(128),
      }),
    ),
  },
  responses: {
    200: { description: "Account password reset", ...json(z.object({ reset: z.literal(true) })) },
    ...errors,
  },
});

const google = createRoute({
  method: "post",
  path: "/v1/auth/google",
  tags: ["auth"],
  summary: "Sign in with a Google ID token (Android Credential Manager; temporarily disabled)",
  request: { body: json(z.object({ idToken: z.string().min(20).max(8192) })) },
  responses: { 200: { description: "Signed in", ...json(TokenPairSchema) }, ...errors },
});

const magicStart = createRoute({
  method: "post",
  path: "/v1/auth/magic-link",
  tags: ["auth"],
  summary: "Dev only: send a sign-in link (written to the server log; no email provider yet)",
  request: { body: json(z.object({ email: z.string().email().max(254) })) },
  responses: {
    202: {
      description: "Link sent (logged)",
      ...json(z.object({ sent: z.literal(true), devToken: z.string().optional() })),
    },
    ...errors,
  },
});

const magicVerify = createRoute({
  method: "post",
  path: "/v1/auth/magic-link/verify",
  tags: ["auth"],
  summary: "Dev only: exchange a magic-link token for a session",
  request: { body: json(z.object({ token: z.string().min(20).max(200) })) },
  responses: {
    200: { description: "Signed in", ...json(TokenPairSchema) },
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

// Real-time username availability checks get the higher social rate limit (30/min per IP);
// all mutating authentication routes keep the strict RL_AUTH limit (10/min per IP).
authRoutes.use("/v1/auth/username-available", rateLimit("RL_SOCIAL"));
for (const path of [
  "/v1/auth/register",
  "/v1/auth/login",
  "/v1/auth/reset-password",
  "/v1/auth/google",
  "/v1/auth/magic-link",
  "/v1/auth/magic-link/verify",
  "/v1/auth/refresh",
  "/v1/auth/logout",
]) {
  authRoutes.use(path, rateLimit("RL_AUTH"));
}

function requirePasswordAuth(env: Env): void {
  if (env.PASSWORD_AUTH_ENABLED !== "true") {
    throw new AppError("not_found", "Username authentication is disabled.");
  }
}

authRoutes.openapi(usernameAvailable, async (c) => {
  requirePasswordAuth(c.env);
  const { username } = c.req.valid("query");
  return c.json(await checkUsernameAvailability(c.env, username), 200);
});

authRoutes.openapi(registerPassword, async (c) => {
  requirePasswordAuth(c.env);
  return c.json(await registerWithPassword(c.env, c.req.valid("json")), 201);
});

authRoutes.openapi(loginPassword, async (c) => {
  requirePasswordAuth(c.env);
  return c.json(await loginWithPassword(c.env, c.req.valid("json")), 200);
});

authRoutes.openapi(resetPassword, async (c) => {
  requirePasswordAuth(c.env);
  return c.json(await resetAccountPassword(c.env, c.req.valid("json")), 200);
});

authRoutes.openapi(google, async (c) => {
  if (c.env.GOOGLE_AUTH_ENABLED !== "true") {
    throw new AppError("not_found", "Google sign-in is temporarily disabled.");
  }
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
