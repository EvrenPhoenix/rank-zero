/**
 * Username validation and PBKDF2-HMAC-SHA256 password hashing for the temporary
 * username + dual-password authentication system.
 *
 * Cloudflare Workers (`workerd`) caps WebCrypto PBKDF2 at 100,000 iterations
 * (higher values throw NotSupportedError). Each password gets its own independent
 * 16-byte CSPRNG salt and 32-byte derived key stored in a versioned format:
 *   pbkdf2_sha256$100000$<base64url-salt>$<base64url-hash>
 */
import banned from "../../../../shared/game-config/banned-terms.json";
import { AppError } from "../errors";

export const ACCOUNT_PW_MIN = 8;
export const OWNERSHIP_PW_MIN = 10;
export const PW_MAX = 128;

const PBKDF2_ITERATIONS = 100_000;
const SALT_BYTES = 16;
const KEY_BITS = 256;
const HASH_PREFIX = "pbkdf2_sha256";
// Pre-formatted dummy hash with 16-byte zero salt and 32-byte zero hash so unknown-user
// lookups run the same PBKDF2 work as real lookups (timing side-channel mitigation).
const DUMMY_HASH = `${HASH_PREFIX}$${PBKDF2_ITERATIONS}$AAAAAAAAAAAAAAAAAAAAAA$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA`;

const USERNAME_RE = /^[A-Za-z0-9]{3,20}$/;
// eslint-disable-next-line no-control-regex
const CONTROL_CHAR_RE = /[\x00-\x1f\x7f]/;
const RESERVED = ["admin", "system", "rankzero", "rank_zero", "support", "moderator", "official", "staff"];

const encoder = new TextEncoder();

function toBase64Url(bytes: Uint8Array): string {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]!);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function fromBase64Url(encoded: string): Uint8Array | null {
  if (!/^[A-Za-z0-9_-]+$/.test(encoded)) return null;
  const padded = encoded.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (encoded.length % 4)) % 4);
  try {
    const binary = atob(padded);
    const out = new Uint8Array(binary.length);
    for (let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i);
    return out;
  } catch {
    return null;
  }
}

function constantTimeEqual(a: Uint8Array, b: Uint8Array): boolean {
  let diff = a.length ^ b.length;
  const len = Math.max(a.length, b.length);
  for (let i = 0; i < len; i++) {
    diff |= (a[i] ?? 0) ^ (b[i] ?? 0);
  }
  return diff === 0;
}

async function derivePbkdf2(password: string, salt: Uint8Array, iterations: number): Promise<Uint8Array> {
  const key = await crypto.subtle.importKey("raw", encoder.encode(password), "PBKDF2", false, ["deriveBits"]);
  const bits = await crypto.subtle.deriveBits({ name: "PBKDF2", salt, iterations, hash: "SHA-256" }, key, KEY_BITS);
  return new Uint8Array(bits);
}

/** Checks username format, reserved words, and banned terms without throwing. */
export function checkUsernameRules(name: string): { valid: true } | { valid: false; reason: string } {
  if (!USERNAME_RE.test(name)) {
    return { valid: false, reason: "Username must be 3-20 letters and numbers only." };
  }
  const lower = name.toLowerCase();
  if (RESERVED.some((r) => lower.includes(r))) {
    return { valid: false, reason: "That name is reserved." };
  }
  if (banned.terms.some((t) => !t.includes(" ") && lower.includes(t.replace(/\s/g, "")))) {
    return { valid: false, reason: "Please choose another name." };
  }
  return { valid: true };
}

/** Throws `AppError("bad_request", ...)` if the username violates format or safety rules. */
export function validateUsername(name: string): void {
  const check = checkUsernameRules(name);
  if (!check.valid) throw new AppError("bad_request", check.reason);
}

function validatePasswordBase(password: string, label: string, minLength: number, username: string): void {
  if (password.length < minLength || password.length > PW_MAX) {
    throw new AppError("bad_request", `${label} must be ${minLength}-${PW_MAX} characters.`);
  }
  if (CONTROL_CHAR_RE.test(password)) {
    throw new AppError("bad_request", `${label} contains invalid characters.`);
  }
  if (password.trim().length === 0) {
    throw new AppError("bad_request", `${label} cannot be blank.`);
  }
  if (!/[A-Za-z]/.test(password) || !/[0-9]/.test(password)) {
    throw new AppError("bad_request", `${label} must include at least one letter and one number.`);
  }
  if (username && password.trim().toLowerCase() === username.toLowerCase()) {
    throw new AppError("bad_request", `${label} cannot be the same as your username.`);
  }
}

export function passwordsMatch(a: string, b: string): boolean {
  return a === b || a.trim().toLowerCase() === b.trim().toLowerCase();
}

export function validateAccountPassword(password: string, username: string): void {
  validatePasswordBase(password, "Account password", ACCOUNT_PW_MIN, username);
}

export function validateOwnershipPassword(
  ownershipPassword: string,
  accountPassword: string | null,
  username: string,
): void {
  validatePasswordBase(ownershipPassword, "Ownership password", OWNERSHIP_PW_MIN, username);
  if (accountPassword !== null && passwordsMatch(ownershipPassword, accountPassword)) {
    throw new AppError("bad_request", "Ownership password must be different from your account password.");
  }
}

export async function hashPassword(password: string): Promise<string> {
  const salt = crypto.getRandomValues(new Uint8Array(SALT_BYTES));
  const derived = await derivePbkdf2(password, salt, PBKDF2_ITERATIONS);
  return `${HASH_PREFIX}$${PBKDF2_ITERATIONS}$${toBase64Url(salt)}$${toBase64Url(derived)}`;
}

export async function verifyPassword(password: string, storedHash: string): Promise<boolean> {
  const parts = storedHash.split("$");
  if (parts.length !== 4 || parts[0] !== HASH_PREFIX) return false;
  const iterations = Number(parts[1]);
  if (!Number.isInteger(iterations) || iterations < 1 || iterations > PBKDF2_ITERATIONS) return false;
  const salt = fromBase64Url(parts[2]!);
  const expected = fromBase64Url(parts[3]!);
  if (!salt || !expected || salt.length < 8 || expected.length !== KEY_BITS / 8) return false;
  const actual = await derivePbkdf2(password, salt, iterations);
  return constantTimeEqual(actual, expected);
}

/** Performs equivalent PBKDF2 work when no account exists to reduce username-timing leaks. */
export async function verifyDummyPassword(password: string): Promise<void> {
  await verifyPassword(password, DUMMY_HASH);
}
