-- Rank Zero — initial schema (Phase 0/1 tables).
-- Conventions:
--   * ids are TEXT UUIDs (client-generatable for offline-first writes)
--   * timestamps are INTEGER unix epoch milliseconds (UTC)
--   * local calendar days are TEXT 'YYYY-MM-DD' in the player's timezone
--   * STRICT tables: SQLite enforces column types
-- Later phases add their tables in new migrations; never edit a shipped migration.

PRAGMA foreign_keys = ON;

-- ---------------------------------------------------------------- accounts
CREATE TABLE users (
  id            TEXT PRIMARY KEY,
  created_at    INTEGER NOT NULL,
  updated_at    INTEGER NOT NULL,
  deleted_at    INTEGER,                       -- soft delete; hard purge by cron after grace period
  birth_year    INTEGER CHECK (birth_year BETWEEN 1900 AND 2100),
  timezone      TEXT NOT NULL DEFAULT 'UTC',   -- IANA zone, drives daily reset + cron fan-out
  locale        TEXT NOT NULL DEFAULT 'en'
) STRICT;

CREATE TABLE auth_identities (
  id            TEXT PRIMARY KEY,
  user_id       TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  provider      TEXT NOT NULL CHECK (provider IN ('google', 'email')),
  subject       TEXT NOT NULL,                 -- Google 'sub' or normalized email
  email         TEXT,
  created_at    INTEGER NOT NULL,
  UNIQUE (provider, subject)
) STRICT;
CREATE INDEX idx_auth_identities_user ON auth_identities(user_id);

-- Magic links are dev/staging only (no email provider yet). Only the hash is stored.
CREATE TABLE magic_links (
  token_hash    TEXT PRIMARY KEY,
  email         TEXT NOT NULL,
  created_at    INTEGER NOT NULL,
  expires_at    INTEGER NOT NULL,
  used_at       INTEGER
) STRICT;
CREATE INDEX idx_magic_links_email ON magic_links(email, created_at);

-- Rotating refresh tokens. Reuse of a revoked token revokes the whole family.
CREATE TABLE refresh_tokens (
  id            TEXT PRIMARY KEY,
  user_id       TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  family_id     TEXT NOT NULL,
  token_hash    TEXT NOT NULL UNIQUE,
  created_at    INTEGER NOT NULL,
  expires_at    INTEGER NOT NULL,
  revoked_at    INTEGER,
  replaced_by   TEXT
) STRICT;
CREATE INDEX idx_refresh_tokens_user ON refresh_tokens(user_id);
CREATE INDEX idx_refresh_tokens_family ON refresh_tokens(family_id);

-- ---------------------------------------------------------------- profile
CREATE TABLE profiles (
  user_id           TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  username          TEXT NOT NULL,
  username_lower    TEXT NOT NULL UNIQUE,
  avatar_id         TEXT NOT NULL DEFAULT 'default_01', -- built-in avatar set (R2 uploads later)
  avatar_key        TEXT,                                -- R2 object key, once uploads exist
  visibility        TEXT NOT NULL DEFAULT 'friends' CHECK (visibility IN ('public', 'friends', 'private')),
  equipped_title_id TEXT,
  updated_at        INTEGER NOT NULL
) STRICT;

CREATE TABLE player_settings (
  user_id            TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  goals_json         TEXT NOT NULL DEFAULT '[]',
  limitations_json   TEXT NOT NULL DEFAULT '{}',  -- injuries / limitations (sensitive health data)
  days_per_week      INTEGER NOT NULL DEFAULT 3 CHECK (days_per_week BETWEEN 1 AND 7),
  reminder_time      TEXT,                        -- 'HH:MM' local
  health_consent_at  INTEGER,                     -- explicit consent to process health data
  updated_at         INTEGER NOT NULL
) STRICT;

-- ---------------------------------------------------------------- awakening + progress
CREATE TABLE awakening_results (
  id               TEXT PRIMARY KEY,
  user_id          TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  pushups          INTEGER NOT NULL CHECK (pushups >= 0),
  pushups_partial  INTEGER NOT NULL DEFAULT 0 CHECK (pushups_partial IN (0, 1)),
  squats           INTEGER NOT NULL CHECK (squats >= 0),
  core_reps        INTEGER NOT NULL CHECK (core_reps >= 0),
  cardio_minutes   INTEGER NOT NULL CHECK (cardio_minutes >= 0),
  cardio_mode      TEXT NOT NULL CHECK (cardio_mode IN ('walk', 'jog')),
  taken_at         INTEGER NOT NULL
) STRICT;
CREATE INDEX idx_awakening_user ON awakening_results(user_id, taken_at);

-- One row per (player, track): where they are on that track's progression ladder.
CREATE TABLE track_progress (
  user_id            TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  track              TEXT NOT NULL CHECK (track IN ('push', 'legs', 'core', 'cardio')),
  stage              INTEGER NOT NULL DEFAULT 0 CHECK (stage >= 0),
  target_hits_in_row INTEGER NOT NULL DEFAULT 0,
  last_advanced_at   INTEGER,
  updated_at         INTEGER NOT NULL,
  PRIMARY KEY (user_id, track)
) STRICT;

-- ---------------------------------------------------------------- quests
CREATE TABLE daily_quests (
  id              TEXT PRIMARY KEY,
  user_id         TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  local_date      TEXT NOT NULL,                 -- 'YYYY-MM-DD' in player's timezone
  kind            TEXT NOT NULL CHECK (kind IN ('normal', 'recovery', 'slipping', 'rest', 'mobility')),
  source          TEXT NOT NULL CHECK (source IN ('ai', 'rules')),
  system_message  TEXT,
  status          TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'in_progress', 'completed', 'missed', 'rest')),
  completion      REAL NOT NULL DEFAULT 0 CHECK (completion BETWEEN 0 AND 1),
  created_at      INTEGER NOT NULL,
  updated_at      INTEGER NOT NULL,
  UNIQUE (user_id, local_date)
) STRICT;

CREATE TABLE quest_exercises (
  id             TEXT PRIMARY KEY,
  quest_id       TEXT NOT NULL REFERENCES daily_quests(id) ON DELETE CASCADE,
  position       INTEGER NOT NULL,
  track          TEXT NOT NULL CHECK (track IN ('push', 'legs', 'core', 'cardio', 'mobility')),
  exercise_id    TEXT NOT NULL,                  -- key into the ladder config
  stage          INTEGER NOT NULL,
  sets           INTEGER NOT NULL CHECK (sets BETWEEN 1 AND 10),
  reps           INTEGER CHECK (reps BETWEEN 1 AND 200),
  duration_s     INTEGER CHECK (duration_s BETWEEN 1 AND 7200),
  rest_s         INTEGER NOT NULL DEFAULT 60,
  sets_done_json TEXT NOT NULL DEFAULT '[]',     -- e.g. [{"reps":10,"at":...}]
  rating         TEXT CHECK (rating IN ('easy', 'okay', 'hard')),
  CHECK (reps IS NOT NULL OR duration_s IS NOT NULL)
) STRICT;
CREATE INDEX idx_quest_exercises_quest ON quest_exercises(quest_id, position);

CREATE TABLE checkins (
  user_id     TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  local_date  TEXT NOT NULL,
  energy      INTEGER CHECK (energy BETWEEN 1 AND 5),
  soreness    INTEGER CHECK (soreness BETWEEN 1 AND 5),
  sleep       INTEGER CHECK (sleep BETWEEN 1 AND 5),
  pain        INTEGER NOT NULL DEFAULT 0 CHECK (pain IN (0, 1)),
  pain_area   TEXT,
  created_at  INTEGER NOT NULL,
  PRIMARY KEY (user_id, local_date)
) STRICT;

-- ---------------------------------------------------------------- XP, stats, ranks, titles
-- Append-only ledger: player_stats.xp must always equal SUM(amount * multiplier) here.
CREATE TABLE xp_events (
  id          TEXT PRIMARY KEY,
  user_id     TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  source      TEXT NOT NULL,                     -- 'exercise' | 'quest_bonus' | 'dungeon' | ...
  source_id   TEXT,
  amount      INTEGER NOT NULL CHECK (amount >= 0),
  multiplier  REAL NOT NULL DEFAULT 1 CHECK (multiplier BETWEEN 1 AND 3),
  created_at  INTEGER NOT NULL
) STRICT;
CREATE INDEX idx_xp_events_user ON xp_events(user_id, created_at);

CREATE TABLE player_stats (
  user_id              TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  level                INTEGER NOT NULL DEFAULT 1,
  xp                   INTEGER NOT NULL DEFAULT 0,
  strength             INTEGER NOT NULL DEFAULT 1,
  endurance            INTEGER NOT NULL DEFAULT 1,
  agility              INTEGER NOT NULL DEFAULT 1,
  vitality             INTEGER NOT NULL DEFAULT 1,
  rank                 TEXT NOT NULL DEFAULT 'E' CHECK (rank IN ('E', 'D', 'C', 'B', 'A', 'S')),
  streak               INTEGER NOT NULL DEFAULT 0,
  best_streak          INTEGER NOT NULL DEFAULT 0,
  rest_days_used_week  INTEGER NOT NULL DEFAULT 0,
  dungeons_cleared     INTEGER NOT NULL DEFAULT 0,
  updated_at           INTEGER NOT NULL
) STRICT;

CREATE TABLE rank_history (
  id              TEXT PRIMARY KEY,
  user_id         TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  from_rank       TEXT NOT NULL,
  to_rank         TEXT NOT NULL,
  stats_snapshot  TEXT NOT NULL,                 -- JSON, used for before/after share card
  created_at      INTEGER NOT NULL
) STRICT;
CREATE INDEX idx_rank_history_user ON rank_history(user_id, created_at);

CREATE TABLE titles (
  id           TEXT PRIMARY KEY,                 -- e.g. 'first_full_pushup'
  name_key     TEXT NOT NULL,                    -- key into game-strings
  category     TEXT NOT NULL CHECK (category IN ('streak', 'first', 'rank', 'fun', 'dungeon', 'season')),
  rarity       TEXT NOT NULL DEFAULT 'common' CHECK (rarity IN ('common', 'rare', 'epic', 'legendary')),
  created_at   INTEGER NOT NULL
) STRICT;

CREATE TABLE player_titles (
  user_id      TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  title_id     TEXT NOT NULL REFERENCES titles(id),
  unlocked_at  INTEGER NOT NULL,
  PRIMARY KEY (user_id, title_id)
) STRICT;

-- ---------------------------------------------------------------- offline sync
-- Idempotency: every client write carries a client-generated op id; replays are no-ops.
CREATE TABLE sync_ops (
  client_op_id  TEXT PRIMARY KEY,
  user_id       TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  op_type       TEXT NOT NULL,
  applied_at    INTEGER NOT NULL
) STRICT;
CREATE INDEX idx_sync_ops_user ON sync_ops(user_id, applied_at);
