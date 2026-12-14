import { AppError } from "../errors";
import { randomToken, sha256Hex, uuid } from "./crypto";
import { ACCESS_TOKEN_TTL_S, signAccessToken } from "./jwt";

export const REFRESH_TOKEN_TTL_MS = 60 * 24 * 3600 * 1000; // 60 days
/** How long a replaced refresh token can be sent again while its replacement is unused (ADR-0004). */
export const REPLACED_GRACE_MS = 24 * 3600 * 1000;

export interface TokenPair {
  accessToken: string;
  refreshToken: string;
  expiresIn: number;
}

/** A new refresh token of a family: its id, the token itself and the statement that stores it. */
async function newToken(env: Env, userId: string, familyId: string, now: number) {
  const id = uuid();
  const refreshToken = randomToken(32);
  const insert = env.DB.prepare(
    "INSERT INTO refresh_tokens (id, user_id, family_id, token_hash, created_at, expires_at) VALUES (?, ?, ?, ?, ?, ?)",
  ).bind(id, userId, familyId, await sha256Hex(refreshToken), now, now + REFRESH_TOKEN_TTL_MS);
  return { id, refreshToken, insert };
}

async function pair(env: Env, userId: string, refreshToken: string): Promise<TokenPair> {
  return { accessToken: await signAccessToken(userId, env.JWT_SECRET), refreshToken, expiresIn: ACCESS_TOKEN_TTL_S };
}

const signInAgain = () => new AppError("unauthorized", "Sign in again.");

/** New session: a fresh refresh-token family. */
export async function issueTokens(env: Env, userId: string): Promise<TokenPair> {
  const t = await newToken(env, userId, uuid(), Date.now());
  await t.insert.run();
  return pair(env, userId, t.refreshToken);
}

/**
 * Rotation with reuse detection: each refresh token works once and a family has one live token.
 * Presenting a used token revokes its whole family (someone may have stolen it), with one
 * exception: the phone may never get the reply (bad connection, app closed mid-request) and send
 * the token it still holds again. A replaced token is exchanged once more within a day while its
 * replacement has never been used; that unused replacement is revoked without being replaced,
 * so whoever holds it ends the family when they use it (ADR-0004).
 */
export async function rotateRefreshToken(env: Env, refreshToken: string): Promise<TokenPair> {
  const row = await env.DB.prepare(
    `SELECT t.id, t.user_id, t.family_id, t.expires_at, t.revoked_at, t.replaced_by, u.deleted_at,
            n.id AS next_id, n.revoked_at AS next_revoked_at
     FROM refresh_tokens t JOIN users u ON u.id = t.user_id
     LEFT JOIN refresh_tokens n ON n.id = t.replaced_by
     WHERE t.token_hash = ?`,
  )
    .bind(await sha256Hex(refreshToken))
    .first<{
      id: string;
      user_id: string;
      family_id: string;
      expires_at: number;
      revoked_at: number | null;
      replaced_by: string | null;
      deleted_at: number | null;
      next_id: string | null;
      next_revoked_at: number | null;
    }>();
  if (!row) throw signInAgain();
  const now = Date.now();
  const replyLost =
    row.revoked_at !== null &&
    row.next_id !== null &&
    row.next_revoked_at === null &&
    now - row.revoked_at < REPLACED_GRACE_MS;
  if (row.revoked_at !== null && !replyLost) {
    await revokeFamily(env, row.family_id);
    throw signInAgain();
  }
  if (row.expires_at < now || row.deleted_at !== null) throw signInAgain();
  const next = await newToken(env, row.user_id, row.family_id, now);
  const claims = replyLost
    ? [
        env.DB.prepare("UPDATE refresh_tokens SET revoked_at = ? WHERE id = ? AND revoked_at IS NULL").bind(
          now,
          row.next_id,
        ),
        env.DB.prepare("UPDATE refresh_tokens SET replaced_by = ? WHERE id = ? AND replaced_by = ?").bind(
          next.id,
          row.id,
          row.next_id,
        ),
      ]
    : [
        env.DB.prepare(
          "UPDATE refresh_tokens SET revoked_at = ?, replaced_by = ? WHERE id = ? AND revoked_at IS NULL",
        ).bind(now, next.id, row.id),
      ];
  // One batch is one transaction: the claims and the new token are stored together or not at all.
  const results = await env.DB.batch([...claims, next.insert]);
  if (results.slice(0, claims.length).some((r) => r.meta.changes !== 1)) {
    await revokeFamily(env, row.family_id); // lost a race with another use of the same token
    throw signInAgain();
  }
  return pair(env, row.user_id, next.refreshToken);
}

export async function revokeFamily(env: Env, familyId: string) {
  await env.DB.prepare("UPDATE refresh_tokens SET revoked_at = ? WHERE family_id = ? AND revoked_at IS NULL")
    .bind(Date.now(), familyId)
    .run();
}

export async function revokeByToken(env: Env, refreshToken: string) {
  const row = await env.DB.prepare("SELECT family_id FROM refresh_tokens WHERE token_hash = ?")
    .bind(await sha256Hex(refreshToken))
    .first<{ family_id: string }>();
  if (row) await revokeFamily(env, row.family_id);
}

export async function revokeAllForUser(env: Env, userId: string) {
  await env.DB.prepare("UPDATE refresh_tokens SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL")
    .bind(Date.now(), userId)
    .run();
}
