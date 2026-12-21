import { AppError } from "../errors";
import { randomToken, sha256Hex, uuid } from "./crypto";
import { ACCESS_TOKEN_TTL_S, signAccessToken } from "./jwt";

export const REFRESH_TOKEN_TTL_MS = 60 * 24 * 3600 * 1000; // 60 days
/** How long a replaced refresh token can be sent again while its replacement is unused. */
export const REPLACED_GRACE_MS = 24 * 3600 * 1000;

export interface SessionMeta {
  deviceName?: string | null;
  countryCode?: string | null;
}

export interface TokenPair {
  accessToken: string;
  refreshToken: string;
  expiresIn: number;
  sessionId: string;
}

export interface ActiveSession {
  sessionId: string;
  deviceName: string;
  countryCode: string | null;
  createdAt: number;
  lastUsedAt: number;
  expiresAt: number;
  current: boolean;
}

function cleanDeviceName(raw?: string | null): string {
  const trimmed = Array.from(raw ?? "")
    .filter((ch) => {
      const code = ch.charCodeAt(0);
      return code >= 0x20 && code !== 0x7f;
    })
    .join("")
    .trim();
  return trimmed.slice(0, 80) || "Android device";
}

function cleanCountry(raw?: string | null): string | null {
  const v = (raw ?? "").trim().toUpperCase();
  return /^[A-Z]{2}$/.test(v) ? v : null;
}

/** Builds a new refresh token INSERT statement for a session family (reusable in atomic D1 batches). */
export async function prepareNewToken(env: Env, userId: string, familyId: string, now: number, meta?: SessionMeta) {
  const id = uuid();
  const refreshToken = randomToken(32);
  const deviceName = cleanDeviceName(meta?.deviceName);
  const countryCode = cleanCountry(meta?.countryCode);
  const insert = env.DB.prepare(
    `INSERT INTO refresh_tokens (id, user_id, family_id, token_hash, device_name, last_used_at, country_code, created_at, expires_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
  ).bind(
    id,
    userId,
    familyId,
    await sha256Hex(refreshToken),
    deviceName,
    now,
    countryCode,
    now,
    now + REFRESH_TOKEN_TTL_MS,
  );
  return { id, familyId, refreshToken, insert };
}

export async function tokenPairFor(
  env: Env,
  userId: string,
  sessionId: string,
  refreshToken: string,
): Promise<TokenPair> {
  return {
    accessToken: await signAccessToken(userId, sessionId, env.JWT_SECRET),
    refreshToken,
    expiresIn: ACCESS_TOKEN_TTL_S,
    sessionId,
  };
}

const signInAgain = () => new AppError("unauthorized", "Please sign in again.");

/** Creates a brand-new session (fresh refresh-token family). */
export async function issueTokens(env: Env, userId: string, meta?: SessionMeta): Promise<TokenPair> {
  const familyId = uuid();
  const t = await prepareNewToken(env, userId, familyId, Date.now(), meta);
  await t.insert.run();
  return tokenPairFor(env, userId, familyId, t.refreshToken);
}

/**
 * Rotation with reuse detection: each refresh token works once and a family has one live token.
 * Presenting a used token revokes its whole family (theft signal), with one lost-reply grace window.
 */
export async function rotateRefreshToken(env: Env, refreshToken: string, meta?: SessionMeta): Promise<TokenPair> {
  const row = await env.DB.prepare(
    `SELECT t.id, t.user_id, t.family_id, t.device_name, t.country_code, t.expires_at, t.revoked_at, t.replaced_by,
            u.deleted_at, n.id AS next_id, n.revoked_at AS next_revoked_at
     FROM refresh_tokens t
     JOIN users u ON u.id = t.user_id
     LEFT JOIN refresh_tokens n ON n.id = t.replaced_by
     WHERE t.token_hash = ?`,
  )
    .bind(await sha256Hex(refreshToken))
    .first<{
      id: string;
      user_id: string;
      family_id: string;
      device_name: string | null;
      country_code: string | null;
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
  const next = await prepareNewToken(env, row.user_id, row.family_id, now, {
    deviceName: meta?.deviceName ?? row.device_name,
    countryCode: meta?.countryCode ?? row.country_code,
  });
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
  const results = await env.DB.batch([...claims, next.insert]);
  if (results.slice(0, claims.length).some((r) => r.meta.changes !== 1)) {
    await revokeFamily(env, row.family_id);
    throw signInAgain();
  }
  return tokenPairFor(env, row.user_id, row.family_id, next.refreshToken);
}

export async function listSessions(env: Env, userId: string, currentSessionId: string): Promise<ActiveSession[]> {
  const now = Date.now();
  const { results } = await env.DB.prepare(
    `SELECT family_id, device_name, country_code,
            (SELECT MIN(c.created_at) FROM refresh_tokens c WHERE c.family_id = r.family_id) AS started_at,
            COALESCE(last_used_at, created_at) AS last_used,
            expires_at
     FROM refresh_tokens r
     WHERE user_id = ? AND revoked_at IS NULL AND expires_at > ?
     ORDER BY last_used DESC`,
  )
    .bind(userId, now)
    .all<{
      family_id: string;
      device_name: string | null;
      country_code: string | null;
      started_at: number | null;
      last_used: number;
      expires_at: number;
    }>();
  return results.map((r) => ({
    sessionId: r.family_id,
    deviceName: cleanDeviceName(r.device_name),
    countryCode: r.country_code,
    createdAt: r.started_at ?? r.last_used,
    lastUsedAt: r.last_used,
    expiresAt: r.expires_at,
    current: r.family_id === currentSessionId,
  }));
}

export async function revokeFamily(env: Env, familyId: string) {
  await env.DB.prepare("UPDATE refresh_tokens SET revoked_at = ? WHERE family_id = ? AND revoked_at IS NULL")
    .bind(Date.now(), familyId)
    .run();
}

export async function revokeSessionForUser(env: Env, userId: string, sessionId: string): Promise<boolean> {
  const res = await env.DB.prepare(
    "UPDATE refresh_tokens SET revoked_at = ? WHERE user_id = ? AND family_id = ? AND revoked_at IS NULL",
  )
    .bind(Date.now(), userId, sessionId)
    .run();
  return res.meta.changes > 0;
}

export async function revokeOtherSessions(env: Env, userId: string, keepSessionId: string): Promise<number> {
  const res = await env.DB.prepare(
    "UPDATE refresh_tokens SET revoked_at = ? WHERE user_id = ? AND family_id != ? AND revoked_at IS NULL",
  )
    .bind(Date.now(), userId, keepSessionId)
    .run();
  return res.meta.changes;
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
