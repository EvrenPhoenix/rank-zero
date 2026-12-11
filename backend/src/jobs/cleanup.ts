/** Daily clean-up (cron): purge accounts deleted > 30 days ago (FK cascades remove their data), old tokens, links, AI logs, reports about purged accounts and week-old match waits. */
import { MATCH_WAIT_MS } from "../services/match";

export const PURGE_AFTER_MS = 30 * 24 * 3600 * 1000;

export async function dailyCleanup(env: Env, nowMs = Date.now()) {
  const [users, tokens, links, aiRows, reports, queue] = await env.DB.batch([
    env.DB.prepare("DELETE FROM users WHERE deleted_at IS NOT NULL AND deleted_at < ?").bind(nowMs - PURGE_AFTER_MS),
    env.DB.prepare(
      "DELETE FROM refresh_tokens WHERE expires_at < ? OR (revoked_at IS NOT NULL AND revoked_at < ?)",
    ).bind(nowMs, nowMs - 7 * 24 * 3600 * 1000),
    env.DB.prepare("DELETE FROM magic_links WHERE expires_at < ?").bind(nowMs - 24 * 3600 * 1000),
    env.DB.prepare("DELETE FROM ai_generations WHERE created_at < ?").bind(nowMs - PURGE_AFTER_MS),
    // Reports keep a copy of a chat message; it goes once the reported account is purged.
    env.DB.prepare("DELETE FROM reports WHERE reported_id NOT IN (SELECT id FROM users)"),
    env.DB.prepare("DELETE FROM match_queue WHERE created_at < ?").bind(nowMs - MATCH_WAIT_MS),
  ]);
  const result = {
    usersPurged: users!.meta.changes,
    tokensDeleted: tokens!.meta.changes,
    linksDeleted: links!.meta.changes,
    aiGenerationsDeleted: aiRows!.meta.changes,
    reportsDeleted: reports!.meta.changes,
    matchWaitsEnded: queue!.meta.changes,
  };
  console.info("daily cleanup", result);
  return result;
}
