/**
 * Passwordless authentication service:
 *  - Username availability (real-time, case-insensitive uniqueness, never reserves cancelled sign-ups)
 *  - WebAuthn Passkey registration -> atomic user + account + passkey + recovery key + session creation
 *  - Discoverable (usernameless) passkey sign-in with counter monotonicity & instant session revocation
 *  - Fresh passkey re-authentication issuing short-lived, single-use, scoped reauth grants
 *  - Account recovery using username + single-use 32-character recovery key + new passkey
 *  - Passkey listing, addition, removal (preventing removal of final passkey)
 *  - Recovery key regeneration (atomic invalidation of previous key) & confirmation
 */
import { PURGE_AFTER_MS } from "../jobs/cleanup";
import { randomToken, sha256Hex, uuid } from "../lib/auth/crypto";
import {
  formatRecoveryKey,
  generateRecoveryKey,
  hashRecoveryKey,
  isValidRecoveryKeyFormat,
  normaliseRecoveryKeyInput,
  verifyDummyRecoveryKey,
  verifyRecoveryKey,
} from "../lib/auth/recovery-key";
import { issueTokens, prepareNewToken, revokeAllForUser, tokenPairFor, type SessionMeta } from "../lib/auth/session";
import { checkUsernameRules, validateUsername } from "../lib/auth/username";
import {
  base64UrlToBytes,
  bytesToBase64Url,
  generateAuthenticationOptions,
  generateRegistrationOptions,
  getRpConfig,
  parseTransports,
  verifyAuthenticationResponse,
  verifyRegistrationResponse,
  type AuthenticationResponseJSON,
  type RegistrationResponseJSON,
} from "../lib/auth/webauthn";
import { AppError, isUniqueError } from "../lib/errors";

export const CHALLENGE_TTL_MS = 5 * 60 * 1000; // 5 minutes
export const REAUTH_GRANT_TTL_MS = 5 * 60 * 1000; // 5 minutes
export const MAX_RECOVERY_ATTEMPTS = 5;
export const RECOVERY_LOCKOUT_MS = 15 * 60 * 1000; // 15 minutes
export const MAX_PASSKEYS_PER_USER = 10;
const DAY_MS = 24 * 3600 * 1000;

export type ReauthScope =
  "change_username" | "add_passkey" | "remove_passkey" | "regenerate_recovery_key" | "delete_account";

export function deletedAccountMessage(deletedAt: number, now: number): string {
  const days = Math.max(1, Math.ceil((deletedAt + PURGE_AFTER_MS - now) / DAY_MS) + 1);
  return `This account was deleted. It is erased within ${days} day${days === 1 ? "" : "s"}; after that you can start again with the same username.`;
}

function cleanLabel(raw?: string | null, fallback = "Passkey"): string {
  const cleaned = Array.from(raw ?? "")
    .filter((ch) => {
      const code = ch.charCodeAt(0);
      return code >= 0x20 && code !== 0x7f;
    })
    .join("")
    .trim();
  return cleaned.slice(0, 60) || fallback;
}

function lockoutMessage(lockedUntil: number, now: number): string {
  const mins = Math.max(1, Math.ceil((lockedUntil - now) / 60_000));
  return `Too many failed recovery attempts. Please try again in ${mins} minute${mins === 1 ? "" : "s"}.`;
}

// ------------------------------------------------------------------ username availability

export async function isUsernameTaken(env: Env, usernameLower: string, excludeUserId?: string): Promise<boolean> {
  const [acct, prof] = await env.DB.batch([
    excludeUserId
      ? env.DB.prepare("SELECT 1 FROM accounts WHERE username_lower = ? AND user_id != ? LIMIT 1").bind(
          usernameLower,
          excludeUserId,
        )
      : env.DB.prepare("SELECT 1 FROM accounts WHERE username_lower = ? LIMIT 1").bind(usernameLower),
    excludeUserId
      ? env.DB.prepare("SELECT 1 FROM profiles WHERE username_lower = ? AND user_id != ? LIMIT 1").bind(
          usernameLower,
          excludeUserId,
        )
      : env.DB.prepare("SELECT 1 FROM profiles WHERE username_lower = ? LIMIT 1").bind(usernameLower),
  ]);
  return (acct?.results.length ?? 0) > 0 || (prof?.results.length ?? 0) > 0;
}

export async function checkUsernameAvailability(env: Env, rawUsername: string) {
  const rule = checkUsernameRules(rawUsername);
  if (!rule.valid) {
    return {
      username: rawUsername,
      available: false,
      valid: false,
      code: rule.code,
      message: rule.message,
    };
  }
  const taken = await isUsernameTaken(env, rawUsername.toLowerCase());
  if (taken) {
    return {
      username: rawUsername,
      available: false,
      valid: true,
      code: "taken" as const,
      message: "Username already taken",
    };
  }
  return {
    username: rawUsername,
    available: true,
    valid: true,
    code: "ok" as const,
    message: "Username available",
  };
}

// ------------------------------------------------------------------ challenges

async function storeChallenge(
  env: Env,
  params: {
    challenge: string;
    purpose: "register" | "login" | "reauth" | "add_passkey" | "recovery";
    userId?: string | null;
    pendingUsername?: string | null;
    recoveryKeyId?: string | null;
  },
): Promise<{ challengeId: string; expiresAt: number }> {
  const id = uuid();
  const now = Date.now();
  const expiresAt = now + CHALLENGE_TTL_MS;
  await env.DB.prepare(
    `INSERT INTO auth_challenges (id, challenge, purpose, user_id, pending_username, recovery_key_id, expires_at, created_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
  )
    .bind(
      id,
      params.challenge,
      params.purpose,
      params.userId ?? null,
      params.pendingUsername ?? null,
      params.recoveryKeyId ?? null,
      expiresAt,
      now,
    )
    .run();
  return { challengeId: id, expiresAt };
}

interface ChallengeRow {
  id: string;
  challenge: string;
  purpose: "register" | "login" | "reauth" | "add_passkey" | "recovery";
  user_id: string | null;
  pending_username: string | null;
  recovery_key_id: string | null;
  expires_at: number;
  used_at: number | null;
}

async function consumeChallenge(
  env: Env,
  challengeId: string,
  expectedPurpose: ChallengeRow["purpose"],
  expectedUserId?: string,
): Promise<ChallengeRow> {
  const now = Date.now();
  const row = await env.DB.prepare(
    `UPDATE auth_challenges
     SET used_at = ?
     WHERE id = ? AND purpose = ? AND used_at IS NULL AND expires_at > ?
       ${expectedUserId ? "AND user_id = ?" : ""}
     RETURNING id, challenge, purpose, user_id, pending_username, recovery_key_id, expires_at, used_at`,
  )
    .bind(
      ...(expectedUserId
        ? [now, challengeId, expectedPurpose, now, expectedUserId]
        : [now, challengeId, expectedPurpose, now]),
    )
    .first<ChallengeRow>();
  if (!row) {
    throw new AppError("unauthorized", "This sign-in request has expired. Please try again.");
  }
  return row;
}

// ------------------------------------------------------------------ registration

export async function startRegistration(env: Env, rawUsername: string) {
  validateUsername(rawUsername);
  if (await isUsernameTaken(env, rawUsername.toLowerCase())) {
    throw new AppError("conflict", "Username already taken");
  }
  const rp = getRpConfig(env);
  const tempUserHandle = crypto.getRandomValues(new Uint8Array(32));
  const options = await generateRegistrationOptions({
    rpName: rp.rpName,
    rpID: rp.rpID,
    userName: rawUsername,
    userDisplayName: rawUsername,
    userID: tempUserHandle,
    attestationType: "none",
    authenticatorSelection: {
      residentKey: "required",
      requireResidentKey: true,
      userVerification: "required",
    },
    timeout: CHALLENGE_TTL_MS,
  });
  // Does NOT create a user or reserve the username until passkey creation succeeds!
  const { challengeId, expiresAt } = await storeChallenge(env, {
    challenge: options.challenge,
    purpose: "register",
    pendingUsername: rawUsername,
  });
  return { challengeId, expiresAt, options };
}

export async function finishRegistration(
  env: Env,
  input: { challengeId: string; response: RegistrationResponseJSON; label?: string | null },
  meta?: SessionMeta,
) {
  const ch = await consumeChallenge(env, input.challengeId, "register");
  const username = ch.pending_username;
  if (!username) throw new AppError("bad_request", "Missing username for registration.");
  validateUsername(username);

  const rp = getRpConfig(env);
  let verification;
  try {
    verification = await verifyRegistrationResponse({
      response: input.response,
      expectedChallenge: ch.challenge,
      expectedOrigin: rp.expectedOrigins,
      expectedRPID: rp.rpID,
      requireUserVerification: true,
    });
  } catch {
    throw new AppError("unauthorized", "Passkey verification failed. Please try again.");
  }
  if (!verification.verified || !verification.registrationInfo) {
    throw new AppError("unauthorized", "Passkey verification failed. Please try again.");
  }

  const usernameLower = username.toLowerCase();
  if (await isUsernameTaken(env, usernameLower)) {
    throw new AppError("conflict", "Username already taken");
  }

  const { credential, credentialDeviceType, credentialBackedUp, aaguid } = verification.registrationInfo;
  const credentialId = credential.id;
  const publicKeyBytes = new Uint8Array(credential.publicKey);
  const transportsJson = JSON.stringify(credential.transports ?? []);

  const userId = uuid();
  const passkeyId = uuid();
  const recoveryKeyId = uuid();
  const familyId = uuid();
  const now = Date.now();
  const label = cleanLabel(input.label ?? meta?.deviceName, "Primary passkey");

  // Generate 32-char recovery key (160 bits entropy); store ONLY non-reversible verifier.
  const rawRecoveryKey = generateRecoveryKey();
  const formattedRecoveryKey = formatRecoveryKey(rawRecoveryKey);
  const recoveryKeyHash = await hashRecoveryKey(env, rawRecoveryKey);
  const sessionTok = await prepareNewToken(env, userId, familyId, now, meta);

  try {
    await env.DB.batch([
      env.DB.prepare("INSERT INTO users (id, created_at, updated_at) VALUES (?, ?, ?)").bind(userId, now, now),
      env.DB.prepare(
        "INSERT INTO accounts (user_id, username, username_lower, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
      ).bind(userId, username, usernameLower, now, now),
      env.DB.prepare(
        `INSERT INTO passkeys (id, user_id, credential_id, public_key, counter, aaguid, transports_json, device_type, backed_up, label, created_at, last_used_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      ).bind(
        passkeyId,
        userId,
        credentialId,
        publicKeyBytes,
        credential.counter,
        aaguid || null,
        transportsJson,
        credentialDeviceType,
        credentialBackedUp ? 1 : 0,
        label,
        now,
        now,
      ),
      env.DB.prepare(
        "INSERT INTO recovery_keys (id, user_id, key_hash, status, issued_at) VALUES (?, ?, ?, 'active', ?)",
      ).bind(recoveryKeyId, userId, recoveryKeyHash, now),
      sessionTok.insert,
    ]);
  } catch (e) {
    if (isUniqueError(e, "accounts.username_lower")) {
      throw new AppError("conflict", "Username already taken");
    }
    if (isUniqueError(e, "passkeys.credential_id")) {
      throw new AppError("conflict", "That passkey is already registered.");
    }
    throw e;
  }

  const tokens = await tokenPairFor(env, userId, familyId, sessionTok.refreshToken);
  return {
    ...tokens,
    isNewUser: true,
    username,
    passkey: {
      id: passkeyId,
      label,
      deviceType: credentialDeviceType,
      backedUp: credentialBackedUp,
      createdAt: now,
      lastUsedAt: now,
    },
    recoveryKey: formattedRecoveryKey,
  };
}

// ------------------------------------------------------------------ login (discoverable passkey)

export async function startLogin(env: Env, rawUsername?: string | null) {
  const rp = getRpConfig(env);
  let allowCredentials: { id: string; transports?: ReturnType<typeof parseTransports> }[] | undefined;
  if (rawUsername && rawUsername.trim().length > 0) {
    const { results } = await env.DB.prepare(
      `SELECT p.credential_id, p.transports_json
       FROM passkeys p
       JOIN accounts a ON a.user_id = p.user_id
       WHERE a.username_lower = ?`,
    )
      .bind(rawUsername.trim().toLowerCase())
      .all<{ credential_id: string; transports_json: string }>();
    // Do NOT leak whether a username exists if empty; omit allowCredentials on miss.
    if (results.length > 0) {
      allowCredentials = results.map((r) => ({
        id: r.credential_id,
        transports: parseTransports(r.transports_json),
      }));
    }
  }
  const options = await generateAuthenticationOptions({
    rpID: rp.rpID,
    userVerification: "required",
    allowCredentials,
    timeout: CHALLENGE_TTL_MS,
  });
  const { challengeId, expiresAt } = await storeChallenge(env, {
    challenge: options.challenge,
    purpose: "login",
  });
  return { challengeId, expiresAt, options };
}

interface PasskeyAuthRow {
  id: string;
  user_id: string;
  credential_id: string;
  public_key: ArrayBuffer | Uint8Array;
  counter: number;
  transports_json: string;
  deleted_at: number | null;
}

function toUint8Array(raw: ArrayBuffer | Uint8Array | number[]): Uint8Array<ArrayBuffer> {
  if (raw instanceof Uint8Array) {
    const copy = new Uint8Array(new ArrayBuffer(raw.byteLength));
    copy.set(raw);
    return copy;
  }
  if (Array.isArray(raw)) {
    const copy = new Uint8Array(new ArrayBuffer(raw.length));
    copy.set(raw);
    return copy;
  }
  const copy = new Uint8Array(new ArrayBuffer(raw.byteLength));
  copy.set(new Uint8Array(raw));
  return copy;
}

async function verifyPasskeyAssertion(
  env: Env,
  challenge: string,
  response: AuthenticationResponseJSON,
  expectedUserId?: string,
): Promise<{ passkey: PasskeyAuthRow; newCounter: number; backedUp: boolean }> {
  const credentialId = response.id;
  const passkey = await env.DB.prepare(
    `SELECT p.id, p.user_id, p.credential_id, p.public_key, p.counter, p.transports_json, u.deleted_at
     FROM passkeys p
     JOIN users u ON u.id = p.user_id
     WHERE p.credential_id = ?`,
  )
    .bind(credentialId)
    .first<PasskeyAuthRow>();
  if (!passkey) {
    throw new AppError("unauthorized", "We couldn't find a matching account for that passkey.");
  }
  if (expectedUserId && passkey.user_id !== expectedUserId) {
    throw new AppError("forbidden", "That passkey belongs to a different account.");
  }

  const rp = getRpConfig(env);
  let verification;
  try {
    verification = await verifyAuthenticationResponse({
      response,
      expectedChallenge: challenge,
      expectedOrigin: rp.expectedOrigins,
      expectedRPID: rp.rpID,
      requireUserVerification: true,
      credential: {
        id: passkey.credential_id,
        publicKey: toUint8Array(passkey.public_key),
        counter: passkey.counter,
        transports: parseTransports(passkey.transports_json),
      },
    });
  } catch {
    throw new AppError("unauthorized", "Passkey sign-in could not be verified. Please try again.");
  }
  if (!verification.verified) {
    throw new AppError("unauthorized", "Passkey sign-in could not be verified. Please try again.");
  }
  const { newCounter, credentialBackedUp } = verification.authenticationInfo;
  // Clone protection: if authenticator tracks counters (non-zero), reject regressions or replays.
  if (passkey.counter > 0 && newCounter > 0 && newCounter <= passkey.counter) {
    throw new AppError("unauthorized", "This passkey appears out of sync. Please recover your account.");
  }
  return { passkey, newCounter, backedUp: credentialBackedUp };
}

export async function finishLogin(
  env: Env,
  input: { challengeId: string; response: AuthenticationResponseJSON },
  meta?: SessionMeta,
) {
  const ch = await consumeChallenge(env, input.challengeId, "login");
  const { passkey, newCounter, backedUp } = await verifyPasskeyAssertion(env, ch.challenge, input.response);

  const now = Date.now();
  await env.DB.prepare("UPDATE passkeys SET counter = ?, backed_up = ?, last_used_at = ? WHERE id = ?")
    .bind(newCounter, backedUp ? 1 : 0, now, passkey.id)
    .run();

  if (passkey.deleted_at !== null) {
    throw new AppError("forbidden", deletedAccountMessage(passkey.deleted_at, now));
  }

  const tokens = await issueTokens(env, passkey.user_id, meta);
  return { ...tokens, isNewUser: false };
}

// ------------------------------------------------------------------ fresh re-authentication grants

export async function startReauth(env: Env, userId: string) {
  const { results } = await env.DB.prepare("SELECT credential_id, transports_json FROM passkeys WHERE user_id = ?")
    .bind(userId)
    .all<{ credential_id: string; transports_json: string }>();
  if (results.length === 0) {
    throw new AppError("conflict", "No passkeys found on this account.");
  }
  const rp = getRpConfig(env);
  const options = await generateAuthenticationOptions({
    rpID: rp.rpID,
    userVerification: "required",
    allowCredentials: results.map((r) => ({
      id: r.credential_id,
      transports: parseTransports(r.transports_json),
    })),
    timeout: CHALLENGE_TTL_MS,
  });
  const { challengeId, expiresAt } = await storeChallenge(env, {
    challenge: options.challenge,
    purpose: "reauth",
    userId,
  });
  return { challengeId, expiresAt, options };
}

export async function finishReauth(
  env: Env,
  userId: string,
  input: { challengeId: string; scope: ReauthScope; response: AuthenticationResponseJSON },
) {
  const ch = await consumeChallenge(env, input.challengeId, "reauth", userId);
  const { passkey, newCounter, backedUp } = await verifyPasskeyAssertion(env, ch.challenge, input.response, userId);

  const now = Date.now();
  const reauthToken = randomToken(32);
  const expiresAt = now + REAUTH_GRANT_TTL_MS;
  await env.DB.batch([
    env.DB.prepare("UPDATE passkeys SET counter = ?, backed_up = ?, last_used_at = ? WHERE id = ?").bind(
      newCounter,
      backedUp ? 1 : 0,
      now,
      passkey.id,
    ),
    env.DB.prepare(
      "INSERT INTO reauth_grants (token_hash, user_id, scope, expires_at, created_at) VALUES (?, ?, ?, ?, ?)",
    ).bind(await sha256Hex(reauthToken), userId, input.scope, expiresAt, now),
  ]);
  return { reauthToken, scope: input.scope, expiresAt };
}

export async function consumeReauthGrant(env: Env, userId: string, scope: ReauthScope, reauthToken: string) {
  const now = Date.now();
  const hash = await sha256Hex(reauthToken);
  const res = await env.DB.prepare(
    `UPDATE reauth_grants
     SET used_at = ?
     WHERE token_hash = ? AND user_id = ? AND scope = ? AND used_at IS NULL AND expires_at > ?`,
  )
    .bind(now, hash, userId, scope, now)
    .run();
  if (res.meta.changes !== 1) {
    throw new AppError("unauthorized", "Fresh passkey confirmation required. Please verify again.");
  }
}

// ------------------------------------------------------------------ manage passkeys

export async function listPasskeys(env: Env, userId: string) {
  const { results } = await env.DB.prepare(
    `SELECT id, label, device_type, backed_up, created_at, last_used_at
     FROM passkeys WHERE user_id = ? ORDER BY created_at ASC`,
  )
    .bind(userId)
    .all<{
      id: string;
      label: string;
      device_type: "singleDevice" | "multiDevice";
      backed_up: number;
      created_at: number;
      last_used_at: number | null;
    }>();
  return results.map((r) => ({
    id: r.id,
    label: r.label,
    deviceType: r.device_type,
    backedUp: r.backed_up === 1,
    createdAt: r.created_at,
    lastUsedAt: r.last_used_at,
  }));
}

export async function startAddPasskey(env: Env, userId: string, reauthToken: string) {
  await consumeReauthGrant(env, userId, "add_passkey", reauthToken);
  const acct = await env.DB.prepare("SELECT username FROM accounts WHERE user_id = ?")
    .bind(userId)
    .first<{ username: string }>();
  if (!acct) throw new AppError("not_found", "Account not found.");

  const { results: existing } = await env.DB.prepare(
    "SELECT credential_id, transports_json FROM passkeys WHERE user_id = ?",
  )
    .bind(userId)
    .all<{ credential_id: string; transports_json: string }>();
  if (existing.length >= MAX_PASSKEYS_PER_USER) {
    throw new AppError("conflict", `You can keep up to ${MAX_PASSKEYS_PER_USER} passkeys on one account.`);
  }

  const rp = getRpConfig(env);
  const options = await generateRegistrationOptions({
    rpName: rp.rpName,
    rpID: rp.rpID,
    userName: acct.username,
    userDisplayName: acct.username,
    userID: new TextEncoder().encode(userId),
    attestationType: "none",
    excludeCredentials: existing.map((r) => ({
      id: r.credential_id,
      transports: parseTransports(r.transports_json),
    })),
    authenticatorSelection: {
      residentKey: "required",
      requireResidentKey: true,
      userVerification: "required",
    },
    timeout: CHALLENGE_TTL_MS,
  });
  const { challengeId, expiresAt } = await storeChallenge(env, {
    challenge: options.challenge,
    purpose: "add_passkey",
    userId,
  });
  return { challengeId, expiresAt, options };
}

export async function finishAddPasskey(
  env: Env,
  userId: string,
  input: { challengeId: string; response: RegistrationResponseJSON; label?: string | null },
  meta?: SessionMeta,
) {
  const ch = await consumeChallenge(env, input.challengeId, "add_passkey", userId);
  const rp = getRpConfig(env);
  let verification;
  try {
    verification = await verifyRegistrationResponse({
      response: input.response,
      expectedChallenge: ch.challenge,
      expectedOrigin: rp.expectedOrigins,
      expectedRPID: rp.rpID,
      requireUserVerification: true,
    });
  } catch {
    throw new AppError("unauthorized", "Passkey verification failed. Please try again.");
  }
  if (!verification.verified || !verification.registrationInfo) {
    throw new AppError("unauthorized", "Passkey verification failed. Please try again.");
  }
  const { credential, credentialDeviceType, credentialBackedUp, aaguid } = verification.registrationInfo;
  const passkeyId = uuid();
  const now = Date.now();
  const label = cleanLabel(input.label ?? meta?.deviceName, "Additional passkey");
  try {
    await env.DB.prepare(
      `INSERT INTO passkeys (id, user_id, credential_id, public_key, counter, aaguid, transports_json, device_type, backed_up, label, created_at, last_used_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
    )
      .bind(
        passkeyId,
        userId,
        credential.id,
        new Uint8Array(credential.publicKey),
        credential.counter,
        aaguid || null,
        JSON.stringify(credential.transports ?? []),
        credentialDeviceType,
        credentialBackedUp ? 1 : 0,
        label,
        now,
        now,
      )
      .run();
  } catch (e) {
    if (isUniqueError(e, "passkeys.credential_id")) {
      throw new AppError("conflict", "That passkey is already registered.");
    }
    throw e;
  }
  return {
    id: passkeyId,
    label,
    deviceType: credentialDeviceType,
    backedUp: credentialBackedUp,
    createdAt: now,
    lastUsedAt: now,
  };
}

export async function removePasskey(env: Env, userId: string, passkeyId: string, reauthToken: string) {
  await consumeReauthGrant(env, userId, "remove_passkey", reauthToken);
  const countRow = await env.DB.prepare("SELECT COUNT(*) AS n FROM passkeys WHERE user_id = ?")
    .bind(userId)
    .first<{ n: number }>();
  if ((countRow?.n ?? 0) <= 1) {
    throw new AppError("conflict", "You cannot remove your only passkey. Add a replacement passkey first.");
  }
  // Delete only when another passkey exists for this user (atomic safety guard).
  const res = await env.DB.prepare(
    `DELETE FROM passkeys
     WHERE id = ? AND user_id = ? AND (SELECT COUNT(*) FROM passkeys WHERE user_id = ?) > 1`,
  )
    .bind(passkeyId, userId, userId)
    .run();
  if (res.meta.changes === 0) {
    throw new AppError("not_found", "Passkey not found.");
  }
}

// ------------------------------------------------------------------ username change

export async function changeUsername(env: Env, userId: string, newUsername: string, reauthToken: string) {
  await consumeReauthGrant(env, userId, "change_username", reauthToken);
  validateUsername(newUsername);
  const lower = newUsername.toLowerCase();
  if (await isUsernameTaken(env, lower, userId)) {
    throw new AppError("conflict", "Username already taken");
  }
  const now = Date.now();
  try {
    await env.DB.batch([
      env.DB.prepare("UPDATE accounts SET username = ?, username_lower = ?, updated_at = ? WHERE user_id = ?").bind(
        newUsername,
        lower,
        now,
        userId,
      ),
      env.DB.prepare("UPDATE profiles SET username = ?, username_lower = ?, updated_at = ? WHERE user_id = ?").bind(
        newUsername,
        lower,
        now,
        userId,
      ),
    ]);
  } catch (e) {
    if (isUniqueError(e, "accounts.username_lower") || isUniqueError(e, "profiles.username_lower")) {
      throw new AppError("conflict", "Username already taken");
    }
    throw e;
  }
  return { username: newUsername };
}

// ------------------------------------------------------------------ recovery key lifecycle

export async function confirmRecoveryKeySaved(env: Env, userId: string) {
  const now = Date.now();
  await env.DB.prepare(
    "UPDATE recovery_keys SET confirmed_at = COALESCE(confirmed_at, ?) WHERE user_id = ? AND status = 'active'",
  )
    .bind(now, userId)
    .run();
  return { confirmed: true as const };
}

export async function getRecoveryKeyStatus(env: Env, userId: string) {
  const row = await env.DB.prepare(
    "SELECT issued_at, confirmed_at FROM recovery_keys WHERE user_id = ? AND status = 'active'",
  )
    .bind(userId)
    .first<{ issued_at: number; confirmed_at: number | null }>();
  if (!row) return { hasActiveKey: false, issuedAt: null, confirmed: false };
  return { hasActiveKey: true, issuedAt: row.issued_at, confirmed: row.confirmed_at !== null };
}

export async function regenerateRecoveryKey(env: Env, userId: string, reauthToken: string) {
  await consumeReauthGrant(env, userId, "regenerate_recovery_key", reauthToken);
  const now = Date.now();
  const prev = await env.DB.prepare("SELECT id FROM recovery_keys WHERE user_id = ? AND status = 'active'")
    .bind(userId)
    .first<{ id: string }>();

  const newKeyId = uuid();
  const rawRecoveryKey = generateRecoveryKey();
  const formattedRecoveryKey = formatRecoveryKey(rawRecoveryKey);
  const newKeyHash = await hashRecoveryKey(env, rawRecoveryKey);

  await env.DB.batch([
    env.DB.prepare(
      "UPDATE recovery_keys SET status = 'revoked', revoked_at = ? WHERE user_id = ? AND status = 'active'",
    ).bind(now, userId),
    env.DB.prepare(
      `INSERT INTO recovery_keys (id, user_id, key_hash, status, issued_at, replaces_key_id)
       VALUES (?, ?, ?, 'active', ?, ?)`,
    ).bind(newKeyId, userId, newKeyHash, now, prev?.id ?? null),
  ]);

  return { recoveryKey: formattedRecoveryKey, issuedAt: now };
}

// ------------------------------------------------------------------ account recovery

async function recordFailedRecoveryAttempt(env: Env, userId: string, now: number): Promise<number | null> {
  const nextLockedUntil = now + RECOVERY_LOCKOUT_MS;
  const row = await env.DB.prepare(
    `UPDATE accounts
     SET failed_recovery_attempts = CASE
           WHEN recovery_locked_until IS NOT NULL AND recovery_locked_until <= ? THEN 1
           ELSE failed_recovery_attempts + 1
         END,
         recovery_locked_until = CASE
           WHEN (CASE WHEN recovery_locked_until IS NOT NULL AND recovery_locked_until <= ? THEN 1 ELSE failed_recovery_attempts + 1 END) >= ?
             THEN ?
           ELSE NULL
         END,
         updated_at = ?
     WHERE user_id = ?
     RETURNING recovery_locked_until AS locked_until`,
  )
    .bind(now, now, MAX_RECOVERY_ATTEMPTS, nextLockedUntil, now, userId)
    .first<{ locked_until: number | null }>();
  return row?.locked_until ?? null;
}

const GENERIC_RECOVERY_ERROR =
  "We couldn't verify those recovery details. Please check your username and recovery key.";

export async function startAccountRecovery(env: Env, input: { username: string; recoveryKey: string }) {
  const canonicalKey = normaliseRecoveryKeyInput(input.recoveryKey);
  const usernameLower = input.username.trim().toLowerCase();

  const acct = await env.DB.prepare(
    `SELECT a.user_id, a.username, a.failed_recovery_attempts, a.recovery_locked_until, u.deleted_at,
            rk.id AS recovery_key_id, rk.key_hash
     FROM accounts a
     JOIN users u ON u.id = a.user_id
     LEFT JOIN recovery_keys rk ON rk.user_id = a.user_id AND rk.status = 'active'
     WHERE a.username_lower = ?`,
  )
    .bind(usernameLower)
    .first<{
      user_id: string;
      username: string;
      failed_recovery_attempts: number;
      recovery_locked_until: number | null;
      deleted_at: number | null;
      recovery_key_id: string | null;
      key_hash: string | null;
    }>();

  if (!acct || !acct.recovery_key_id || !acct.key_hash || !isValidRecoveryKeyFormat(canonicalKey)) {
    await verifyDummyRecoveryKey(env, canonicalKey);
    throw new AppError("unauthorized", GENERIC_RECOVERY_ERROR);
  }

  const now = Date.now();
  if (acct.recovery_locked_until !== null && acct.recovery_locked_until > now) {
    throw new AppError("rate_limited", lockoutMessage(acct.recovery_locked_until, now));
  }

  const ok = await verifyRecoveryKey(env, canonicalKey, acct.key_hash);
  if (!ok) {
    const lockedUntil = await recordFailedRecoveryAttempt(env, acct.user_id, now);
    if (lockedUntil !== null) throw new AppError("rate_limited", lockoutMessage(lockedUntil, now));
    throw new AppError("unauthorized", GENERIC_RECOVERY_ERROR);
  }

  if (acct.deleted_at !== null) {
    throw new AppError("forbidden", deletedAccountMessage(acct.deleted_at, now));
  }

  if (acct.failed_recovery_attempts > 0 || acct.recovery_locked_until !== null) {
    await env.DB.prepare(
      "UPDATE accounts SET failed_recovery_attempts = 0, recovery_locked_until = NULL, updated_at = ? WHERE user_id = ?",
    )
      .bind(now, acct.user_id)
      .run();
  }

  const rp = getRpConfig(env);
  const options = await generateRegistrationOptions({
    rpName: rp.rpName,
    rpID: rp.rpID,
    userName: acct.username,
    userDisplayName: acct.username,
    userID: new TextEncoder().encode(acct.user_id),
    attestationType: "none",
    authenticatorSelection: {
      residentKey: "required",
      requireResidentKey: true,
      userVerification: "required",
    },
    timeout: CHALLENGE_TTL_MS,
  });

  // Does NOT invalidate the old recovery key or passkeys until finish succeeds!
  const { challengeId, expiresAt } = await storeChallenge(env, {
    challenge: options.challenge,
    purpose: "recovery",
    userId: acct.user_id,
    recoveryKeyId: acct.recovery_key_id,
  });
  return { challengeId, expiresAt, username: acct.username, options };
}

export async function finishAccountRecovery(
  env: Env,
  input: { challengeId: string; response: RegistrationResponseJSON; label?: string | null },
  meta?: SessionMeta,
) {
  const ch = await consumeChallenge(env, input.challengeId, "recovery");
  const userId = ch.user_id;
  const oldKeyId = ch.recovery_key_id;
  if (!userId || !oldKeyId) {
    throw new AppError("unauthorized", "This recovery request has expired. Please try again.");
  }

  const rp = getRpConfig(env);
  let verification;
  try {
    verification = await verifyRegistrationResponse({
      response: input.response,
      expectedChallenge: ch.challenge,
      expectedOrigin: rp.expectedOrigins,
      expectedRPID: rp.rpID,
      requireUserVerification: true,
    });
  } catch {
    throw new AppError("unauthorized", "New passkey verification failed. Your account was not changed.");
  }
  if (!verification.verified || !verification.registrationInfo) {
    throw new AppError("unauthorized", "New passkey verification failed. Your account was not changed.");
  }

  const now = Date.now();
  // Atomically claim the single-use recovery key BEFORE rotating credentials.
  // If a simultaneous recovery attempt already claimed it, abort without touching passkeys or sessions.
  const claim = await env.DB.prepare(
    "UPDATE recovery_keys SET status = 'used', used_at = ? WHERE id = ? AND user_id = ? AND status = 'active'",
  )
    .bind(now, oldKeyId, userId)
    .run();
  if (claim.meta.changes !== 1) {
    throw new AppError("unauthorized", GENERIC_RECOVERY_ERROR);
  }

  const { credential, credentialDeviceType, credentialBackedUp, aaguid } = verification.registrationInfo;
  const newPasskeyId = uuid();
  const newKeyId = uuid();
  const familyId = uuid();
  const label = cleanLabel(input.label ?? meta?.deviceName, "Recovered passkey");

  const rawNewRecoveryKey = generateRecoveryKey();
  const formattedNewRecoveryKey = formatRecoveryKey(rawNewRecoveryKey);
  const newRecoveryKeyHash = await hashRecoveryKey(env, rawNewRecoveryKey);
  const sessionTok = await prepareNewToken(env, userId, familyId, now, meta);

  try {
    await env.DB.batch([
      env.DB.prepare("DELETE FROM passkeys WHERE user_id = ?").bind(userId),
      env.DB.prepare(
        `INSERT INTO passkeys (id, user_id, credential_id, public_key, counter, aaguid, transports_json, device_type, backed_up, label, created_at, last_used_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      ).bind(
        newPasskeyId,
        userId,
        credential.id,
        new Uint8Array(credential.publicKey),
        credential.counter,
        aaguid || null,
        JSON.stringify(credential.transports ?? []),
        credentialDeviceType,
        credentialBackedUp ? 1 : 0,
        label,
        now,
        now,
      ),
      env.DB.prepare("UPDATE refresh_tokens SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL").bind(
        now,
        userId,
      ),
      env.DB.prepare(
        "UPDATE accounts SET failed_recovery_attempts = 0, recovery_locked_until = NULL, updated_at = ? WHERE user_id = ?",
      ).bind(now, userId),
      env.DB.prepare(
        `INSERT INTO recovery_keys (id, user_id, key_hash, status, issued_at, replaces_key_id)
         VALUES (?, ?, ?, 'active', ?, ?)`,
      ).bind(newKeyId, userId, newRecoveryKeyHash, now, oldKeyId),
      sessionTok.insert,
    ]);
  } catch (e) {
    // Restore old recovery key if credential insertion hit an unexpected constraint (e.g. duplicate credential ID).
    await env.DB.prepare("UPDATE recovery_keys SET status = 'active', used_at = NULL WHERE id = ?")
      .bind(oldKeyId)
      .run();
    if (isUniqueError(e, "passkeys.credential_id")) {
      throw new AppError("conflict", "That passkey is already registered. Please create a new passkey.");
    }
    throw e;
  }

  const acct = await env.DB.prepare("SELECT username FROM accounts WHERE user_id = ?")
    .bind(userId)
    .first<{ username: string }>();

  const tokens = await tokenPairFor(env, userId, familyId, sessionTok.refreshToken);
  return {
    ...tokens,
    isNewUser: false,
    username: acct?.username ?? "",
    passkey: {
      id: newPasskeyId,
      label,
      deviceType: credentialDeviceType,
      backedUp: credentialBackedUp,
      createdAt: now,
      lastUsedAt: now,
    },
    recoveryKey: formattedNewRecoveryKey,
  };
}

export { bytesToBase64Url, base64UrlToBytes, revokeAllForUser };
