-- Phase 2 (ADR-0014): party chat. Messages live in each party's Durable Object
-- (PartyRoom, 30 days); D1 keeps what has to outlive a party or cross parties.

-- Which party chats a Challenger has written in, so account deletion and the
-- data export can reach their messages even after they left the party.
CREATE TABLE chat_authors (
  party_id  TEXT NOT NULL,
  user_id   TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  PRIMARY KEY (party_id, user_id)
) STRICT;

-- "Don't show me this Challenger": hides their messages and keeps them out of
-- matched parties with you (matchmaking, later).
CREATE TABLE blocks (
  user_id     TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  blocked_id  TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  created_at  INTEGER NOT NULL,
  PRIMARY KEY (user_id, blocked_id)
) STRICT;

-- Reported messages, copied here because chat messages expire. Reviewed by hand
-- until Phase 3's moderation queue.
CREATE TABLE reports (
  id           TEXT PRIMARY KEY,
  reporter_id  TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  reported_id  TEXT NOT NULL,
  party_id     TEXT NOT NULL,
  message_id   TEXT NOT NULL,
  body         TEXT NOT NULL,
  reason       TEXT,
  status       TEXT NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'reviewed')),
  created_at   INTEGER NOT NULL,
  UNIQUE (reporter_id, message_id)
) STRICT;
