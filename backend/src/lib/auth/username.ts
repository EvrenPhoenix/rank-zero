/**
 * Authoritative username validation for Rank Zero's passwordless identity model.
 *
 * Rules:
 *  - ASCII uppercase English letters, lowercase English letters, and digits only (`^[A-Za-z0-9]{3,20}$`).
 *  - Rejects spaces, symbols, Unicode lookalikes, and invisible characters.
 *  - Preserves original capitalisation while enforcing case-insensitive uniqueness in D1 (`username_lower`).
 *  - Reserves official, administrative, system, security, and banned terms.
 */
import banned from "../../../../shared/game-config/banned-terms.json";
import { AppError } from "../errors";

export const USERNAME_MIN = 3;
export const USERNAME_MAX = 20;

const ASCII_ALNUM_RE = /^[A-Za-z0-9]+$/;

const RESERVED = [
  "admin",
  "administrator",
  "system",
  "rankzero",
  "rank0",
  "support",
  "helpdesk",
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
  "evren",
];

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
  if (RESERVED.some((r) => lower.includes(r))) {
    return { valid: false, code: "reserved", message: "Username unavailable" };
  }
  if (banned.terms.some((t) => !t.includes(" ") && lower.includes(t.replace(/\s/g, "")))) {
    return { valid: false, code: "banned", message: "Username unavailable" };
  }
  return { valid: true, code: "ok" };
}

export function validateUsername(name: string): void {
  const result = checkUsernameRules(name);
  if (!result.valid) {
    throw new AppError("bad_request", result.message);
  }
}
