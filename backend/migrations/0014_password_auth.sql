-- Temporary modular username + dual-password authentication credentials (ADR: reversible testing auth).
-- Stored separately from `auth_identities` so Google Sign-In can be reinstated or linked later
-- against the same `users.id` without losing any Challenger progress.
-- Never edit a shipped migration; add a new one.

CREATE TABLE password_credentials (
  user_id                   TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  username                  TEXT NOT NULL,
  username_lower            TEXT NOT NULL UNIQUE,
  account_pw_hash           TEXT NOT NULL,
  ownership_pw_hash         TEXT NOT NULL,
  failed_login_attempts     INTEGER NOT NULL DEFAULT 0,
  login_locked_until        INTEGER,
  failed_ownership_attempts INTEGER NOT NULL DEFAULT 0,
  ownership_locked_until    INTEGER,
  account_pw_updated_at     INTEGER NOT NULL,
  ownership_pw_updated_at   INTEGER NOT NULL,
  created_at                INTEGER NOT NULL,
  updated_at                INTEGER NOT NULL
) STRICT;
