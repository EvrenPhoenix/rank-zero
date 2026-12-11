-- Phase 2 (ADR-0014): the weekly Rift, a party's shared boss.
-- HP = 70 x the members' planned training days that week (min 140). Each
-- member's daily quest hits it once a day for its done share x 100 (best result
-- counts). Cleared when damage >= HP: +150 XP to everyone who hit it that week.
-- No penalties: an uncleared Rift just ends with the week.

CREATE TABLE rifts (
  party_id    TEXT NOT NULL REFERENCES parties(id) ON DELETE CASCADE,
  week_start  TEXT NOT NULL,                 -- Monday, YYYY-MM-DD (quest local dates)
  hp_max      INTEGER NOT NULL CHECK (hp_max > 0),
  damage      INTEGER NOT NULL DEFAULT 0,    -- SUM(rift_hits.damage), kept in step
  cleared_at  INTEGER,
  created_at  INTEGER NOT NULL,
  PRIMARY KEY (party_id, week_start)
) STRICT;

CREATE TABLE rift_hits (
  party_id    TEXT NOT NULL,
  week_start  TEXT NOT NULL,
  user_id     TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  local_date  TEXT NOT NULL,
  damage      INTEGER NOT NULL CHECK (damage BETWEEN 1 AND 100),
  updated_at  INTEGER NOT NULL,
  PRIMARY KEY (party_id, user_id, local_date),
  FOREIGN KEY (party_id, week_start) REFERENCES rifts(party_id, week_start) ON DELETE CASCADE
) STRICT;

CREATE INDEX idx_rift_hits_week ON rift_hits(party_id, week_start);
