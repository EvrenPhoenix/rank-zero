/**
 * Age gates (ADR-0014). Only a birth year is stored, so someone born this many years
 * ago may still be 17; one more year makes 18+ certain (the safe side for minors).
 */
export const ADULT_YEAR_GAP = 19;

/** Surely 18+; a missing birth year counts as not. */
export async function isAdult(db: D1Database, userId: string, year = new Date().getUTCFullYear()): Promise<boolean> {
  const r = await db
    .prepare("SELECT birth_year AS y FROM users WHERE id = ?")
    .bind(userId)
    .first<{ y: number | null }>();
  return r?.y != null && year - r.y >= ADULT_YEAR_GAP;
}
