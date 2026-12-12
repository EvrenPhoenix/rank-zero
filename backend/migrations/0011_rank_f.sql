-- Rank F (owner decision 2026-12-12): the new starting rank, below E; E now needs Level 2.
-- Players keep the rank they have (ranks never go down); new and re-awakened players start at F.
-- SQLite can't change a CHECK, so player_stats is rebuilt with F allowed and as the default.
-- No table references player_stats and it has no indexes or triggers of its own.
PRAGMA defer_foreign_keys = true;

CREATE TABLE player_stats_new (
  user_id              TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  level                INTEGER NOT NULL DEFAULT 1,
  xp                   INTEGER NOT NULL DEFAULT 0,
  strength             INTEGER NOT NULL DEFAULT 1,
  endurance            INTEGER NOT NULL DEFAULT 1,
  agility              INTEGER NOT NULL DEFAULT 1,
  vitality             INTEGER NOT NULL DEFAULT 1,
  rank                 TEXT NOT NULL DEFAULT 'F' CHECK (rank IN ('F', 'E', 'D', 'C', 'B', 'A', 'S')),
  streak               INTEGER NOT NULL DEFAULT 0,
  best_streak          INTEGER NOT NULL DEFAULT 0,
  rest_days_used_week  INTEGER NOT NULL DEFAULT 0,
  dungeons_cleared     INTEGER NOT NULL DEFAULT 0,
  updated_at           INTEGER NOT NULL,
  state_version        INTEGER NOT NULL DEFAULT 0,
  quests_completed     INTEGER NOT NULL DEFAULT 0,
  slipping_completed   INTEGER NOT NULL DEFAULT 0,
  hard_ratings         INTEGER NOT NULL DEFAULT 0
) STRICT;

INSERT INTO player_stats_new (user_id, level, xp, strength, endurance, agility, vitality, rank, streak, best_streak,
  rest_days_used_week, dungeons_cleared, updated_at, state_version, quests_completed, slipping_completed, hard_ratings)
SELECT user_id, level, xp, strength, endurance, agility, vitality, rank, streak, best_streak,
  rest_days_used_week, dungeons_cleared, updated_at, state_version, quests_completed, slipping_completed, hard_ratings
FROM player_stats;

DROP TABLE player_stats;
ALTER TABLE player_stats_new RENAME TO player_stats;
