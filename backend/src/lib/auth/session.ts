import { AppError } from "../errors";
import { randomToken, sha256Hex, uuid } from "./crypto";
import { ACCESS_TOKEN_TTL_S, signAccessToken } from "./jwt";

export const REFRESH_TOKEN_TTL_MS = 60 * 24 * 3600 * 1000; // 60 days

export interface TokenPair {
  accessToken: string;
  refreshToken: string;
  expiresIn: number;
}

/** New session: a fresh refresh-token family. */
export async function issueTokens(env: Env, userId: string, familyId = uuid()): Promise<TokenPair> {
  const refreshToken = randomToken(32);
  const now = Date.now();
  await env.DB.prepare(
    "INSERT INTO refresh_tokens (id, user_id, family_id, token_hash, created_at, expires_at) VALUES (?, ?, ?, ?, ?, ?)",
  )
    .bind(uuid(), userId, familyId, await sha256Hex(refreshToken), now, now + REFRESH_TOKEN_TTL_MS)
    .run();
  return { accessToken: await signAccessToken(userId, env.JWT_SECRET), refreshToken, expiresIn: ACCESS_TOKEN_TTL_S };
}

/**
 * Rotation with reuse detection: each refresh token works once. Presenting an
 * already-used token revokes its whole family (someone may have stolen it).
 */
export async function rotateRefreshToken(env: Env, refreshToken: string): Promise<TokenPair> {
  const hash = await sha256Hex(refreshToken);
  const row = await env.DB.prepare(
    `SELECT t.id, t.user_id, t.family_id, t.expires_at, t.revoked_at, u.deleted_at
     FROM refresh_tokens t JOIN users u ON u.id = t.user_id WHERE t.token_hash = ?`,
  )
    .bind(hash)
    .first<{
      id: string;
      user_id: string;
      family_id: string;
      expires_at: number;
      revoked_at: number | null;
      deleted_at: number | null;
    }>();
  if (!row) throw new AppError("unauthorized", "Sign in again.");
  const now = Date.now();
  if (row.revoked_at !== null) {
    await revokeFamily(env, row.family_id);
    throw new AppError("unauthorized", "Sign in again.");
  }
  if (row.expires_at < now || row.deleted_at !== null) throw new AppError("unauthorized", "Sign in again.");
  const res = await env.DB.prepare("UPDATE refresh_tokens SET revoked_at = ? WHERE id = ? AND revoked_at IS NULL")
    .bind(now, row.id)
    .run();
  if (res.meta.changes !== 1) {
    await revokeFamily(env, row.family_id); // lost a race with another use of the same token
    throw new AppError("unauthorized", "Sign in again.");
  }
  return issueTokens(env, row.user_id, row.family_id);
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
