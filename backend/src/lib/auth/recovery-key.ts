/**
 * Cryptographically secure 32-character recovery key generation and verifier hashing.
 *
 * Specifications:
 *  - Exactly 32 characters from an unambiguous 32-character alphabet (uppercase English
 *    letters and digits, excluding O, 0, I and 1; no special symbols):
 *      ABCDEFGHJKLMNPQRSTUVWXYZ23456789
 *  - Provides exactly 160 bits of uniform cryptographic entropy (32 * log2(32) = 160 bits).
 *  - 256 is an exact multiple of 32, so `byte & 0x1f` has zero modulo bias.
 *  - Displayed in eight groups of four separated by hyphens:
 *      XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX
 *  - Hyphens, spaces and lowercase input are normalised automatically on recovery.
 *  - Backend stores ONLY a non-reversible verifier:
 *      PBKDF2-HMAC-SHA256(100,000 iters, 16-byte random salt, HMAC-SHA-256(pepper, canonicalKey))
 *    formatted as `rk_v2$100000$<b64url-salt>$<b64url-hash>`.
 *  - Never log, persist, or echo plaintext recovery keys.
 */
import { AppError } from "../errors";

export const RECOVERY_KEY_LENGTH = 32;
export const RECOVERY_KEY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // exact 32 chars
const ALPHABET_SET = new Set(RECOVERY_KEY_ALPHABET);
const GROUP_SIZE = 4;

const PBKDF2_ITERATIONS = 100_000; // Cloudflare Workers max WebCrypto PBKDF2 iteration count
const SALT_BYTES = 16;
const KEY_BITS = 256;
const HASH_PREFIX = "rk_v2";
const DUMMY_HASH = `${HASH_PREFIX}$${PBKDF2_ITERATIONS}$AAAAAAAAAAAAAAAAAAAAAA$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA`;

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

/** Formats a canonical 32-char recovery key as eight groups of four separated by hyphens. */
export function formatRecoveryKey(canonicalKey: string): string {
  const clean = normaliseRecoveryKeyInput(canonicalKey);
  const groups: string[] = [];
  for (let i = 0; i < clean.length; i += GROUP_SIZE) {
    groups.push(clean.slice(i, i + GROUP_SIZE));
  }
  return groups.join("-");
}

/** Generates a cryptographically secure 32-character recovery key (160 bits of uniform entropy). */
export function generateRecoveryKey(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(RECOVERY_KEY_LENGTH));
  let out = "";
  for (let i = 0; i < RECOVERY_KEY_LENGTH; i++) {
    // 256 is divisible by 32 (8x), so masking the low 5 bits is strictly unbiased.
    out += RECOVERY_KEY_ALPHABET[bytes[i]! & 0x1f]!;
  }
  return out;
}

/** Uppercases and removes spaces and hyphens without altering key characters. */
export function normaliseRecoveryKeyInput(raw: string): string {
  return raw.toUpperCase().replace(/[\s-]+/g, "");
}

/** Validates that a normalised recovery key is exact length 32 and uses only the unambiguous alphabet. */
export function isValidRecoveryKeyFormat(normalisedKey: string): boolean {
  if (normalisedKey.length !== RECOVERY_KEY_LENGTH) return false;
  for (let i = 0; i < normalisedKey.length; i++) {
    if (!ALPHABET_SET.has(normalisedKey[i]!)) return false;
  }
  return true;
}

async function derivePepperBytes(env: { RECOVERY_PEPPER?: string; JWT_SECRET?: string }): Promise<Uint8Array> {
  if (env.RECOVERY_PEPPER && env.RECOVERY_PEPPER.length >= 32) {
    return encoder.encode(env.RECOVERY_PEPPER);
  }
  if (!env.JWT_SECRET || env.JWT_SECRET.length < 32) {
    throw new AppError("internal", "Server auth is not configured");
  }
  // Domain-separated sub-key derived from JWT_SECRET when RECOVERY_PEPPER is not set separately.
  const baseKey = await crypto.subtle.importKey(
    "raw",
    encoder.encode(env.JWT_SECRET),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const sig = await crypto.subtle.sign("HMAC", baseKey, encoder.encode("rank-zero-recovery-pepper-v2"));
  return new Uint8Array(sig);
}

async function hmacKey(
  env: { RECOVERY_PEPPER?: string; JWT_SECRET?: string },
  canonicalKey: string,
): Promise<Uint8Array> {
  const pepper = await derivePepperBytes(env);
  const key = await crypto.subtle.importKey("raw", pepper, { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const digest = await crypto.subtle.sign("HMAC", key, encoder.encode(canonicalKey));
  return new Uint8Array(digest);
}

async function derivePbkdf2(input: Uint8Array, salt: Uint8Array, iterations: number): Promise<Uint8Array> {
  const key = await crypto.subtle.importKey("raw", input, "PBKDF2", false, ["deriveBits"]);
  const bits = await crypto.subtle.deriveBits({ name: "PBKDF2", salt, iterations, hash: "SHA-256" }, key, KEY_BITS);
  return new Uint8Array(bits);
}

/** Computes a non-reversible salted verifier for a canonical 32-character recovery key. */
export async function hashRecoveryKey(
  env: { RECOVERY_PEPPER?: string; JWT_SECRET?: string },
  recoveryKey: string,
): Promise<string> {
  const canonical = normaliseRecoveryKeyInput(recoveryKey);
  const peppered = await hmacKey(env, canonical);
  const salt = crypto.getRandomValues(new Uint8Array(SALT_BYTES));
  const derived = await derivePbkdf2(peppered, salt, PBKDF2_ITERATIONS);
  return `${HASH_PREFIX}$${PBKDF2_ITERATIONS}$${toBase64Url(salt)}$${toBase64Url(derived)}`;
}

/** Constant-time verifier comparison for a recovery key. */
export async function verifyRecoveryKey(
  env: { RECOVERY_PEPPER?: string; JWT_SECRET?: string },
  candidateKey: string,
  storedHash: string,
): Promise<boolean> {
  const canonical = normaliseRecoveryKeyInput(candidateKey);
  const parts = storedHash.split("$");
  if (parts.length !== 4 || parts[0] !== HASH_PREFIX) return false;
  const iterations = Number(parts[1]);
  if (!Number.isInteger(iterations) || iterations < 1 || iterations > PBKDF2_ITERATIONS) return false;
  const salt = fromBase64Url(parts[2]!);
  const expected = fromBase64Url(parts[3]!);
  if (!salt || !expected || salt.length < 8 || expected.length !== KEY_BITS / 8) return false;
  const peppered = await hmacKey(env, canonical);
  const actual = await derivePbkdf2(peppered, salt, iterations);
  return constantTimeEqual(actual, expected);
}

/** Runs equivalent KDF work when no account exists to reduce username-timing side channels. */
export async function verifyDummyRecoveryKey(
  env: { RECOVERY_PEPPER?: string; JWT_SECRET?: string },
  candidateKey: string,
): Promise<void> {
  await verifyRecoveryKey(env, candidateKey, DUMMY_HASH);
}
