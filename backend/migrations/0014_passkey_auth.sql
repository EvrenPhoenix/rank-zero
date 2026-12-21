-- Definitive passwordless authentication schema:
--   1. `accounts`: authoritative unique username (case-preserving, case-insensitive uniqueness)
--   2. `passkeys`: WebAuthn / FIDO2 public-key credentials (zero passwords, zero biometrics stored)
--   3. `recovery_keys`: single-use 32-character recovery key verifiers (160-bit entropy, never plaintext)
--   4. `auth_challenges`: short-lived, single-use WebAuthn challenges
--   5. `reauth_grants`: short-lived, single-use fresh-authentication grants for sensitive actions
--   6. `refresh_tokens`: extended with non-PII session metadata (device name, last used, country)
-- Permanently drops all legacy auth tables (`password_credentials`, `magic_links`, `auth_identities`).
-- Never edit a shipped migration; add a new one.

DROP TABLE IF EXISTS password_credentials;
DROP TABLE IF EXISTS magic_links;
DROP TABLE IF EXISTS auth_identities;

CREATE TABLE accounts (
  user_id                  TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  username                 TEXT NOT NULL,
  username_lower           TEXT NOT NULL UNIQUE,
  failed_recovery_attempts INTEGER NOT NULL DEFAULT 0,
  recovery_locked_until    INTEGER,
  created_at               INTEGER NOT NULL,
  updated_at               INTEGER NOT NULL
) STRICT;

CREATE TABLE passkeys (
  id              TEXT PRIMARY KEY,
  user_id         TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  credential_id   TEXT NOT NULL UNIQUE,
  public_key      BLOB NOT NULL,
  counter         INTEGER NOT NULL DEFAULT 0,
  aaguid          TEXT,
  transports_json TEXT NOT NULL DEFAULT '[]',
  device_type     TEXT NOT NULL DEFAULT 'multiDevice' CHECK (device_type IN ('singleDevice', 'multiDevice')),
  backed_up       INTEGER NOT NULL DEFAULT 0 CHECK (backed_up IN (0, 1)),
  label           TEXT NOT NULL,
  created_at      INTEGER NOT NULL,
  last_used_at    INTEGER
) STRICT;

CREATE INDEX idx_passkeys_user ON passkeys(user_id);

CREATE TABLE recovery_keys (
  id              TEXT PRIMARY KEY,
  user_id         TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  key_hash        TEXT NOT NULL,
  status          TEXT NOT NULL CHECK (status IN ('active', 'used', 'revoked')),
  issued_at       INTEGER NOT NULL,
  confirmed_at    INTEGER,
  used_at         INTEGER,
  revoked_at      INTEGER,
  replaces_key_id TEXT REFERENCES recovery_keys(id) ON DELETE SET NULL
) STRICT;

CREATE UNIQUE INDEX idx_recovery_keys_one_active ON recovery_keys(user_id) WHERE status = 'active';
CREATE INDEX idx_recovery_keys_user ON recovery_keys(user_id, issued_at);

CREATE TABLE auth_challenges (
  id               TEXT PRIMARY KEY,
  challenge        TEXT NOT NULL UNIQUE,
  purpose          TEXT NOT NULL CHECK (purpose IN ('register', 'login', 'reauth', 'add_passkey', 'recovery')),
  user_id          TEXT REFERENCES users(id) ON DELETE CASCADE,
  pending_username TEXT,
  recovery_key_id  TEXT,
  expires_at       INTEGER NOT NULL,
  used_at          INTEGER,
  created_at       INTEGER NOT NULL
) STRICT;

CREATE INDEX idx_auth_challenges_expires ON auth_challenges(expires_at);

CREATE TABLE reauth_grants (
  token_hash TEXT PRIMARY KEY,
  user_id    TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  scope      TEXT NOT NULL CHECK (scope IN (
               'change_username',
               'add_passkey',
               'remove_passkey',
               'regenerate_recovery_key',
               'delete_account'
             )),
  expires_at INTEGER NOT NULL,
  used_at    INTEGER,
  created_at INTEGER NOT NULL
) STRICT;

CREATE INDEX idx_reauth_grants_expires ON reauth_grants(expires_at);

ALTER TABLE refresh_tokens ADD COLUMN device_name TEXT;
ALTER TABLE refresh_tokens ADD COLUMN last_used_at INTEGER;
ALTER TABLE refresh_tokens ADD COLUMN country_code TEXT;
