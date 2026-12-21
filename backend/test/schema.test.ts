import { env } from "cloudflare:workers";
import { describe, expect, it } from "vitest";

const REQUIRED_TABLES = [
  "users",
  "accounts",
  "passkeys",
  "recovery_keys",
  "auth_challenges",
  "reauth_grants",
  "refresh_tokens",
  "profiles",
  "player_settings",
  "awakening_results",
  "track_progress",
  "daily_quests",
  "quest_exercises",
  "checkins",
  "xp_events",
  "player_stats",
  "rank_history",
  "personal_bests",
  "player_titles",
  "sync_ops",
];

const REMOVED_LEGACY_TABLES = ["auth_identities", "magic_links", "password_credentials"];

describe("D1 schema", () => {
  it("has every required table and drops all legacy auth tables after migrations", async () => {
    const { results } = await env.DB.prepare(
      "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE '_cf_%'",
    ).all<{ name: string }>();
    const names = results.map((r) => r.name);
    for (const t of REQUIRED_TABLES) expect(names).toContain(t);
    for (const t of REMOVED_LEGACY_TABLES) expect(names).not.toContain(t);
  });

  it("enforces constraints (rank must be E–S)", async () => {
    const now = Date.now();
    await env.DB.prepare("INSERT INTO users (id, created_at, updated_at) VALUES (?, ?, ?)").bind("u1", now, now).run();
    await expect(
      env.DB.prepare("INSERT INTO player_stats (user_id, rank, updated_at) VALUES (?, ?, ?)")
        .bind("u1", "Z", now)
        .run(),
    ).rejects.toThrow();
  });

  it("keeps one daily quest per player per local day", async () => {
    const now = Date.now();
    await env.DB.prepare("INSERT INTO users (id, created_at, updated_at) VALUES (?, ?, ?)").bind("u2", now, now).run();
    const insert = (id: string) =>
      env.DB.prepare(
        "INSERT INTO daily_quests (id, user_id, local_date, kind, day_type, source, message_key, state_version, created_at, updated_at) VALUES (?, 'u2', '2026-12-08', 'normal', 'training', 'rules', 'quest_normal', 0, ?, ?)",
      )
        .bind(id, now, now)
        .run();
    await insert("q1");
    await expect(insert("q2")).rejects.toThrow();
  });
});
