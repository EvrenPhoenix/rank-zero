-- Phase 1 game state. Staging has no players yet, so quest/progress tables
-- are recreated in the shape the rule-based engine needs (ADR-0011).
-- Never edit a shipped migration; add a new one.

-- ---------------------------------------------------------------- settings
ALTER TABLE player_settings ADD COLUMN training_days_json TEXT NOT NULL DEFAULT '[1,3,5]';
ALTER TABLE player_settings ADD COLUMN limitations_note TEXT;
ALTER TABLE player_settings ADD COLUMN start_date TEXT; -- local date of the Awakening

-- ---------------------------------------------------------------- progress (recreated)
DROP TABLE track_progress;
CREATE TABLE track_progress (
  user_id      TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  track        TEXT NOT NULL CHECK (track IN ('push', 'legs', 'core', 'cardio')),
  stage        INTEGER NOT NULL CHECK (stage >= 0),
  amounts_json TEXT NOT NULL,                   -- next prescription, one entry per set
  hits         INTEGER NOT NULL DEFAULT 0,
  hard_streak  INTEGER NOT NULL DEFAULT 0,
  updated_at   INTEGER NOT NULL,
  PRIMARY KEY (user_id, track)
) STRICT;

CREATE TABLE personal_bests (
  user_id     TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  track       TEXT NOT NULL CHECK (track IN ('push', 'legs', 'core', 'cardio')),
  stage       INTEGER NOT NULL,
  best_amount INTEGER NOT NULL,                 -- best single set (reps or seconds)
  updated_at  INTEGER NOT NULL,
  PRIMARY KEY (user_id, track, stage)
) STRICT;

-- ---------------------------------------------------------------- quests (recreated)
DROP TABLE quest_exercises;
DROP TABLE daily_quests;
CREATE TABLE daily_quests (
  id             TEXT PRIMARY KEY,
  user_id        TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  local_date     TEXT NOT NULL,
  kind           TEXT NOT NULL CHECK (kind IN ('normal', 'light', 'rest', 'recovery', 'slipping', 'mobility')),
  day_type       TEXT NOT NULL CHECK (day_type IN ('training', 'light', 'rest')),
  source         TEXT NOT NULL CHECK (source IN ('rules', 'rules_local', 'ai')),
  message_key    TEXT NOT NULL,
  state_version  INTEGER NOT NULL,              -- player_stats.state_version when generated
  completion     INTEGER NOT NULL DEFAULT 0 CHECK (completion BETWEEN 0 AND 100),
  volume_json    TEXT NOT NULL DEFAULT '{}',    -- weighted volume done per track
  completed_at   INTEGER,
  created_at     INTEGER NOT NULL,
  updated_at     INTEGER NOT NULL,
  UNIQUE (user_id, local_date)
) STRICT;

CREATE TABLE quest_exercises (
  quest_id      TEXT NOT NULL REFERENCES daily_quests(id) ON DELETE CASCADE,
  position      INTEGER NOT NULL,
  track         TEXT NOT NULL CHECK (track IN ('push', 'legs', 'core', 'cardio', 'mobility')),
  exercise_id   TEXT NOT NULL,
  stage         INTEGER NOT NULL,
  unit          TEXT NOT NULL CHECK (unit IN ('reps', 'seconds')),
  per_side      INTEGER NOT NULL DEFAULT 0 CHECK (per_side IN (0, 1)),
  amounts_json  TEXT NOT NULL,                  -- prescription per set
  done_json     TEXT NOT NULL DEFAULT '[]',     -- done per set (null = not yet)
  rest_s        INTEGER NOT NULL,
  rating        TEXT CHECK (rating IN ('easy', 'okay', 'hard')),
  finalized_at  INTEGER,
  flagged       INTEGER NOT NULL DEFAULT 0,     -- anti-cheat plausibility flag
  PRIMARY KEY (quest_id, position)
) STRICT;

-- ---------------------------------------------------------------- stats
ALTER TABLE player_stats ADD COLUMN state_version INTEGER NOT NULL DEFAULT 0;
ALTER TABLE player_stats ADD COLUMN quests_completed INTEGER NOT NULL DEFAULT 0;
ALTER TABLE player_stats ADD COLUMN slipping_completed INTEGER NOT NULL DEFAULT 0;
ALTER TABLE player_stats ADD COLUMN hard_ratings INTEGER NOT NULL DEFAULT 0;

-- Titles come from shared/game-config/titles.json, so no FK to a titles table.
DROP TABLE player_titles;
DROP TABLE titles;
CREATE TABLE player_titles (
  user_id     TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  title_id    TEXT NOT NULL,
  unlocked_at INTEGER NOT NULL,
  PRIMARY KEY (user_id, title_id)
) STRICT;

CREATE INDEX idx_daily_quests_user_date ON daily_quests(user_id, local_date);
