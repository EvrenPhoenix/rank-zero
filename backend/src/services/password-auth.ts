/**
 * Temporary username + dual-password authentication service.
 *
 * Keeps credentials isolated in `password_credentials` (keyed by `users.id`) so all game
 * progress stays independent of the sign-in method and Google Sign-In can be reinstated
 * or linked later with zero progress loss.
 */
import { PURGE_AFTER_MS } from "../jobs/cleanup";
import { uuid } from "../lib/auth/crypto";
import {
  checkUsernameRules,
  hashPassword,
  passwordsMatch,
  validateAccountPassword,
  validateOwnershipPassword,
  validateUsername,
  verifyDummyPassword,
  verifyPassword,
} from "../lib/auth/password";
import { issueTokens } from "../lib/auth/session";
import { AppError, isUniqueError } from "../lib/errors";

export const MAX_FAILED_ATTEMPTS = 5;
export const LOCKOUT_MS = 15 * 60 * 1000;
const DAY_MS = 24 * 3600 * 1000;

export function deletedAccountMessage(deletedAt: number, now: number): string {
  const days = Math.max(1, Math.ceil((deletedAt + PURGE_AFTER_MS - now) / DAY_MS) + 1);
  return `This account was deleted. It is erased within ${days} day${days === 1 ? "" : "s"}; after that you can start again with the same sign-in.`;
}

interface CredentialRow {
  user_id: string;
  username: string;
  account_pw_hash: string;
  ownership_pw_hash: string;
  failed_login_attempts: number;
  login_locked_until: number | null;
  failed_ownership_attempts: number;
  ownership_locked_until: number | null;
  deleted_at: number | null;
}

const CREDENTIAL_SELECT = `
  SELECT pc.user_id, pc.username, pc.account_pw_hash, pc.ownership_pw_hash,
         pc.failed_login_attempts, pc.login_locked_until,
         pc.failed_ownership_attempts, pc.ownership_locked_until,
         u.deleted_at
  FROM password_credentials pc
  JOIN users u ON u.id = pc.user_id
`;

function lockoutMessage(lockedUntil: number, now: number, kind: "sign-in" | "ownership password"): string {
  const mins = Math.max(1, Math.ceil((lockedUntil - now) / 60_000));
  return `Too many failed ${kind} attempts. Try again in ${mins} minute${mins === 1 ? "" : "s"}.`;
}

async function recordFailedAttempt(
  env: Env,
  userId: string,
  field: "login" | "ownership",
  _currentAttempts: number,
  _currentLockedUntil: number | null,
  now: number,
): Promise<number | null> {
  const attemptCol = field === "login" ? "failed_login_attempts" : "failed_ownership_attempts";
  const lockCol = field === "login" ? "login_locked_until" : "ownership_locked_until";
  const nextLockedUntil = now + LOCKOUT_MS;
  const row = await env.DB.prepare(
    `UPDATE password_credentials
     SET ${attemptCol} = CASE
           WHEN ${lockCol} IS NOT NULL AND ${lockCol} <= ? THEN 1
           ELSE ${attemptCol} + 1
         END,
         ${lockCol} = CASE
           WHEN (CASE WHEN ${lockCol} IS NOT NULL AND ${lockCol} <= ? THEN 1 ELSE ${attemptCol} + 1 END) >= ?
             THEN ?
           ELSE NULL
         END,
         updated_at = ?
     WHERE user_id = ?
     RETURNING ${lockCol} AS locked_until`,
  )
    .bind(now, now, MAX_FAILED_ATTEMPTS, nextLockedUntil, now, userId)
    .first<{ locked_until: number | null }>();
  return row?.locked_until ?? null;
}

export async function isUsernameTaken(env: Env, usernameLower: string, excludeUserId?: string): Promise<boolean> {
  const [cred, prof] = await env.DB.batch([
    excludeUserId
      ? env.DB.prepare("SELECT 1 FROM password_credentials WHERE username_lower = ? AND user_id != ? LIMIT 1").bind(
          usernameLower,
          excludeUserId,
        )
      : env.DB.prepare("SELECT 1 FROM password_credentials WHERE username_lower = ? LIMIT 1").bind(usernameLower),
    excludeUserId
      ? env.DB.prepare("SELECT 1 FROM profiles WHERE username_lower = ? AND user_id != ? LIMIT 1").bind(
          usernameLower,
          excludeUserId,
        )
      : env.DB.prepare("SELECT 1 FROM profiles WHERE username_lower = ? LIMIT 1").bind(usernameLower),
  ]);
  return (cred?.results.length ?? 0) > 0 || (prof?.results.length ?? 0) > 0;
}

export async function checkUsernameAvailability(
  env: Env,
  rawUsername: string,
): Promise<{ username: string; available: boolean; valid: boolean; message: string }> {
  const rule = checkUsernameRules(rawUsername);
  if (!rule.valid) {
    return { username: rawUsername, available: false, valid: false, message: rule.reason };
  }
  const taken = await isUsernameTaken(env, rawUsername.toLowerCase());
  if (taken) {
    return { username: rawUsername, available: false, valid: true, message: "Username already taken" };
  }
  return { username: rawUsername, available: true, valid: true, message: "Username available" };
}

export async function registerWithPassword(
  env: Env,
  input: { username: string; accountPassword: string; ownershipPassword: string },
) {
  validateUsername(input.username);
  validateAccountPassword(input.accountPassword, input.username);
  validateOwnershipPassword(input.ownershipPassword, input.accountPassword, input.username);

  const usernameLower = input.username.toLowerCase();
  if (await isUsernameTaken(env, usernameLower)) {
    throw new AppError("conflict", "Username already taken");
  }

  // Independently hash both passwords with separate CSPRNG salts.
  const [accountPwHash, ownershipPwHash] = await Promise.all([
    hashPassword(input.accountPassword),
    hashPassword(input.ownershipPassword),
  ]);

  const userId = uuid();
  const now = Date.now();
  try {
    await env.DB.batch([
      env.DB.prepare("INSERT INTO users (id, created_at, updated_at) VALUES (?, ?, ?)").bind(userId, now, now),
      env.DB.prepare(
        `INSERT INTO password_credentials (
           user_id, username, username_lower, account_pw_hash, ownership_pw_hash,
           account_pw_updated_at, ownership_pw_updated_at, created_at, updated_at
         ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      ).bind(userId, input.username, usernameLower, accountPwHash, ownershipPwHash, now, now, now, now),
    ]);
  } catch (e) {
    if (isUniqueError(e, "password_credentials.username_lower")) {
      throw new AppError("conflict", "Username already taken");
    }
    throw e;
  }

  const tokens = await issueTokens(env, userId);
  return { ...tokens, isNewUser: true };
}

export async function loginWithPassword(env: Env, input: { username: string; accountPassword: string }) {
  const usernameLower = input.username.trim().toLowerCase();
  const row = await env.DB.prepare(`${CREDENTIAL_SELECT} WHERE pc.username_lower = ?`)
    .bind(usernameLower)
    .first<CredentialRow>();

  if (!row) {
    await verifyDummyPassword(input.accountPassword);
    throw new AppError("unauthorized", "Invalid username or password.");
  }

  const now = Date.now();
  if (row.login_locked_until !== null && row.login_locked_until > now) {
    throw new AppError("rate_limited", lockoutMessage(row.login_locked_until, now, "sign-in"));
  }

  const ok = await verifyPassword(input.accountPassword, row.account_pw_hash);
  if (!ok) {
    const lockedUntil = await recordFailedAttempt(
      env,
      row.user_id,
      "login",
      row.failed_login_attempts,
      row.login_locked_until,
      now,
    );
    if (lockedUntil !== null) {
      throw new AppError("rate_limited", lockoutMessage(lockedUntil, now, "sign-in"));
    }
    throw new AppError("unauthorized", "Invalid username or password.");
  }

  if (row.failed_login_attempts > 0 || row.login_locked_until !== null) {
    await env.DB.prepare(
      "UPDATE password_credentials SET failed_login_attempts = 0, login_locked_until = NULL, updated_at = ? WHERE user_id = ?",
    )
      .bind(now, row.user_id)
      .run();
  }

  // Only reveal deletion status after the account password is verified.
  if (row.deleted_at !== null) {
    throw new AppError("forbidden", deletedAccountMessage(row.deleted_at, now));
  }

  const tokens = await issueTokens(env, row.user_id);
  return { ...tokens, isNewUser: false };
}

export async function getPasswordCredentialForUser(env: Env, userId: string): Promise<CredentialRow | null> {
  return env.DB.prepare(`${CREDENTIAL_SELECT} WHERE pc.user_id = ?`).bind(userId).first<CredentialRow>();
}

export async function verifyOwnershipPasswordForUser(
  env: Env,
  userId: string,
  ownershipPassword: string,
  opts?: { genericError?: boolean },
): Promise<CredentialRow> {
  const row = await getPasswordCredentialForUser(env, userId);
  if (!row) {
    throw new AppError("bad_request", "This account does not use password authentication.");
  }

  const now = Date.now();
  if (row.ownership_locked_until !== null && row.ownership_locked_until > now) {
    throw new AppError("rate_limited", lockoutMessage(row.ownership_locked_until, now, "ownership password"));
  }

  const ok = await verifyPassword(ownershipPassword, row.ownership_pw_hash);
  if (!ok) {
    const lockedUntil = await recordFailedAttempt(
      env,
      row.user_id,
      "ownership",
      row.failed_ownership_attempts,
      row.ownership_locked_until,
      now,
    );
    if (lockedUntil !== null) {
      throw new AppError("rate_limited", lockoutMessage(lockedUntil, now, "ownership password"));
    }
    throw new AppError(
      "unauthorized",
      opts?.genericError ? "Invalid username or ownership password." : "Incorrect ownership password.",
    );
  }

  if (row.failed_ownership_attempts > 0 || row.ownership_locked_until !== null) {
    await env.DB.prepare(
      "UPDATE password_credentials SET failed_ownership_attempts = 0, ownership_locked_until = NULL, updated_at = ? WHERE user_id = ?",
    )
      .bind(now, row.user_id)
      .run();
  }

  return row;
}

export async function resetAccountPassword(
  env: Env,
  input: { username: string; ownershipPassword: string; newAccountPassword: string },
) {
  const usernameLower = input.username.trim().toLowerCase();
  const existing = await env.DB.prepare(`${CREDENTIAL_SELECT} WHERE pc.username_lower = ?`)
    .bind(usernameLower)
    .first<CredentialRow>();

  if (!existing) {
    await verifyDummyPassword(input.ownershipPassword);
    throw new AppError("unauthorized", "Invalid username or ownership password.");
  }

  const verified = await verifyOwnershipPasswordForUser(env, existing.user_id, input.ownershipPassword, {
    genericError: true,
  });
  const now = Date.now();
  if (verified.deleted_at !== null) {
    throw new AppError("forbidden", deletedAccountMessage(verified.deleted_at, now));
  }

  validateAccountPassword(input.newAccountPassword, verified.username);
  if (passwordsMatch(input.newAccountPassword, input.ownershipPassword)) {
    throw new AppError("bad_request", "Account password must be different from your ownership password.");
  }

  const newHash = await hashPassword(input.newAccountPassword);
  await env.DB.batch([
    env.DB.prepare(
      `UPDATE password_credentials
       SET account_pw_hash = ?, failed_login_attempts = 0, login_locked_until = NULL,
           account_pw_updated_at = ?, updated_at = ?
       WHERE user_id = ?`,
    ).bind(newHash, now, now, verified.user_id),
    env.DB.prepare("UPDATE refresh_tokens SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL").bind(
      now,
      verified.user_id,
    ),
  ]);

  return { reset: true as const };
}

export async function changeAccountPassword(
  env: Env,
  userId: string,
  input: { ownershipPassword: string; newAccountPassword: string },
) {
  const verified = await verifyOwnershipPasswordForUser(env, userId, input.ownershipPassword);
  validateAccountPassword(input.newAccountPassword, verified.username);
  if (passwordsMatch(input.newAccountPassword, input.ownershipPassword)) {
    throw new AppError("bad_request", "Account password must be different from your ownership password.");
  }

  const now = Date.now();
  const newHash = await hashPassword(input.newAccountPassword);
  await env.DB.batch([
    env.DB.prepare(
      `UPDATE password_credentials
       SET account_pw_hash = ?, failed_login_attempts = 0, login_locked_until = NULL,
           account_pw_updated_at = ?, updated_at = ?
       WHERE user_id = ?`,
    ).bind(newHash, now, now, userId),
    env.DB.prepare("UPDATE refresh_tokens SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL").bind(
      now,
      userId,
    ),
  ]);

  const tokens = await issueTokens(env, userId);
  return { ...tokens, isNewUser: false };
}

export async function changeOwnershipPassword(
  env: Env,
  userId: string,
  input: { currentOwnershipPassword: string; accountPassword: string; newOwnershipPassword: string },
) {
  const verified = await verifyOwnershipPasswordForUser(env, userId, input.currentOwnershipPassword);
  const accountOk = await verifyPassword(input.accountPassword, verified.account_pw_hash);
  if (!accountOk) {
    throw new AppError("unauthorized", "Incorrect account password.");
  }

  validateOwnershipPassword(input.newOwnershipPassword, input.accountPassword, verified.username);
  if (input.newOwnershipPassword === input.currentOwnershipPassword) {
    throw new AppError("bad_request", "New ownership password must be different from your current ownership password.");
  }

  const now = Date.now();
  const newHash = await hashPassword(input.newOwnershipPassword);
  await env.DB.batch([
    env.DB.prepare(
      `UPDATE password_credentials
       SET ownership_pw_hash = ?, failed_ownership_attempts = 0, ownership_locked_until = NULL,
           ownership_pw_updated_at = ?, updated_at = ?
       WHERE user_id = ?`,
    ).bind(newHash, now, now, userId),
    env.DB.prepare("UPDATE refresh_tokens SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL").bind(
      now,
      userId,
    ),
  ]);

  const tokens = await issueTokens(env, userId);
  return { ...tokens, isNewUser: false };
}
