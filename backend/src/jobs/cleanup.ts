/** Daily clean-up (cron): purge accounts deleted > 30 days ago (FK cascades remove their data), expired tokens, auth challenges, reauth grants, AI logs, reports about purged accounts, week-old match waits and month-old sync receipts. */
import { MATCH_WAIT_MS } from "../services/match";

export const PURGE_AFTER_MS = 30 * 24 * 3600 * 1000;
/** Sync receipts (`sync_ops`) are kept this long: an op sent again later is outside the sync window anyway. */
export const SYNC_RECEIPT_MS = 30 * 24 * 3600 * 1000;

export async function dailyCleanup(env: Env, nowMs = Date.now()) {
  const [users, tokens, challenges, grants, aiRows, reports, queue, receipts] = await env.DB.batch([
    env.DB.prepare("DELETE FROM users WHERE deleted_at IS NOT NULL AND deleted_at < ?").bind(nowMs - PURGE_AFTER_MS),
    env.DB.prepare(
      "DELETE FROM refresh_tokens WHERE expires_at < ? OR (revoked_at IS NOT NULL AND revoked_at < ?)",
    ).bind(nowMs, nowMs - 7 * 24 * 3600 * 1000),
    env.DB.prepare("DELETE FROM auth_challenges WHERE expires_at < ? OR used_at IS NOT NULL").bind(nowMs - 3600 * 1000),
    env.DB.prepare("DELETE FROM reauth_grants WHERE expires_at < ? OR used_at IS NOT NULL").bind(nowMs - 3600 * 1000),
    env.DB.prepare("DELETE FROM ai_generations WHERE created_at < ?").bind(nowMs - PURGE_AFTER_MS),
    // Reports keep a copy of a chat message; it goes once the reported account is purged.
    env.DB.prepare("DELETE FROM reports WHERE reported_id NOT IN (SELECT id FROM users)"),
    env.DB.prepare("DELETE FROM match_queue WHERE created_at < ?").bind(nowMs - MATCH_WAIT_MS),
    // Per user, so the (user_id, applied_at) index finds the old rows without reading the table.
    env.DB.prepare("DELETE FROM sync_ops WHERE user_id IN (SELECT id FROM users) AND applied_at < ?").bind(
      nowMs - SYNC_RECEIPT_MS,
    ),
  ]);
  const result = {
    usersPurged: users!.meta.changes,
    tokensDeleted: tokens!.meta.changes,
    challengesDeleted: challenges!.meta.changes,
    reauthGrantsDeleted: grants!.meta.changes,
    aiGenerationsDeleted: aiRows!.meta.changes,
    reportsDeleted: reports!.meta.changes,
    matchWaitsEnded: queue!.meta.changes,
    syncReceiptsDeleted: receipts!.meta.changes,
  };
  console.info("daily cleanup", result);
  return result;
}
