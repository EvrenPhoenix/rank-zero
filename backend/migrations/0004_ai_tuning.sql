-- Phase 1.5: AI-tuned quests (ADR-0013).

-- Exercises the AI eased (never change progression).
ALTER TABLE quest_exercises ADD COLUMN adapted INTEGER NOT NULL DEFAULT 0 CHECK (adapted IN (0, 1));

-- One row per AI attempt: monitoring + per-user and global daily caps.
-- Never stores the prompt or the model's answer.
CREATE TABLE ai_generations (
  id              TEXT PRIMARY KEY,
  user_id         TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  local_date      TEXT NOT NULL,
  trigger         TEXT NOT NULL CHECK (trigger IN ('cron', 'checkin')),
  status          TEXT NOT NULL CHECK (status IN ('applied', 'kept_rules', 'rejected', 'error')),
  action          TEXT,
  reason          TEXT,
  model           TEXT NOT NULL,
  prompt_version  TEXT NOT NULL,
  latency_ms      INTEGER,
  tokens_in       INTEGER,
  tokens_out      INTEGER,
  created_at      INTEGER NOT NULL
) STRICT;

CREATE INDEX ai_generations_user_day ON ai_generations (user_id, local_date);
CREATE INDEX ai_generations_created ON ai_generations (created_at);
