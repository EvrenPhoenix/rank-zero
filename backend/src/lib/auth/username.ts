/**
 * Authoritative username validation for Rank Zero's passwordless identity model.
 *
 * Rules:
 *  - ASCII uppercase English letters, lowercase English letters, and digits only (`^[A-Za-z0-9]{3,20}$`).
 *  - Rejects spaces, symbols, Unicode lookalikes, and invisible characters.
 *  - Preserves original capitalisation while enforcing case-insensitive uniqueness in D1 (`username_lower`).
 *  - Reserves official, administrative, system, and security names via exact match or clear
 *    impersonation prefixes only (never broad substring matching that blocks normal names).
 */
import { AppError } from "../errors";

export const USERNAME_MIN = 3;
export const USERNAME_MAX = 20;

const ASCII_ALNUM_RE = /^[A-Za-z0-9]+$/;

const RESERVED_EXACT = new Set([
  "admin",
  "administrator",
  "system",
  "rankzero",
  "rank0",
  "support",
  "help",
  "helpdesk",
  "mod",
  "moderator",
  "official",
  "staff",
  "security",
  "owner",
  "founder",
  "developer",
  "devteam",
  "root",
  "superuser",
  "noreply",
  "api",
  "auth",
  "billing",
  "privacy",
  "terms",
  "legal",
  "status",
  "health",
  "null",
  "undefined",
  "none",
  "anonymous",
  "deleted",
  "bot",
  "service",
]);

const RESERVED_PREFIXES = ["admin", "official", "rankzero", "rank0", "support", "moderator", "system"];

export type UsernameCheckCode = "ok" | "too_short" | "too_long" | "invalid_chars" | "reserved" | "banned";

export function checkUsernameRules(
  name: string,
): { valid: true; code: "ok" } | { valid: false; code: Exclude<UsernameCheckCode, "ok">; message: string } {
  if (name.length < USERNAME_MIN) {
    return { valid: false, code: "too_short", message: "Username too short" };
  }
  if (name.length > USERNAME_MAX) {
    return { valid: false, code: "too_long", message: "Username too long" };
  }
  if (!ASCII_ALNUM_RE.test(name)) {
    return { valid: false, code: "invalid_chars", message: "Invalid characters" };
  }
  const lower = name.toLowerCase();
  if (RESERVED_EXACT.has(lower) || RESERVED_PREFIXES.some((prefix) => lower.startsWith(prefix))) {
    return { valid: false, code: "reserved", message: "Username unavailable" };
  }
  return { valid: true, code: "ok" };
}

export function validateUsername(name: string): void {
  const result = checkUsernameRules(name);
  if (!result.valid) {
    throw new AppError("bad_request", result.message);
  }
}
