-- Phase 2 (ADR-0014): parties of 2–5 Challengers, joined with an invite code.
-- Each Challenger is in at most one party (UNIQUE user_id). Members see each
-- other's public game card only (username, sigil, rank, level, streak, title,
-- today's quest done or not), never check-ins, pain, birth year or email.

CREATE TABLE parties (
  id                 TEXT PRIMARY KEY,
  invite_code        TEXT UNIQUE,          -- current code; a renewed code replaces it
  invite_expires_at  INTEGER,              -- ms epoch; codes last 7 days
  created_at         INTEGER NOT NULL,
  updated_at         INTEGER NOT NULL
) STRICT;

CREATE TABLE party_members (
  party_id   TEXT NOT NULL REFERENCES parties(id) ON DELETE CASCADE,
  user_id    TEXT NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
  role       TEXT NOT NULL DEFAULT 'member' CHECK (role IN ('leader', 'member')),
  joined_at  INTEGER NOT NULL,
  PRIMARY KEY (party_id, user_id)
) STRICT;

CREATE INDEX idx_party_members_party ON party_members(party_id, joined_at);
