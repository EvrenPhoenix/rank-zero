-- The request that cleared a Rift (a random id). Clearing and its rewards are one batch, and each
-- reward checks this, so the rewards go out exactly when that batch's claim took
-- (services/rift.ts clearIfBeaten); a request cut off midway clears nothing.
ALTER TABLE rifts ADD COLUMN cleared_by TEXT;
