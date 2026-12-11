-- Phase 2 (ADR-0014): matchmaking with strangers. 18+ only and opt in ("Find a party").
-- Matches on a rank band and a UTC offset within 3 hours; matched parties chat in
-- signals only, even when everyone is 18+.

-- Set on parties made by matchmaking: the band ('ED', 'CB', 'AS') and the UTC offset
-- (minutes) they were matched on. NULL for parties made with an invite code.
ALTER TABLE parties ADD COLUMN match_band TEXT;
ALTER TABLE parties ADD COLUMN match_offset INTEGER;
CREATE INDEX idx_parties_match ON parties(match_band) WHERE match_band IS NOT NULL;

-- Challengers waiting for a match (7 days at most; the daily clean-up drops older ones).
CREATE TABLE match_queue (
  user_id     TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  band        TEXT NOT NULL CHECK (band IN ('ED', 'CB', 'AS')),
  utc_offset  INTEGER NOT NULL,
  created_at  INTEGER NOT NULL
) STRICT;
CREATE INDEX idx_match_queue_band ON match_queue(band, created_at);
