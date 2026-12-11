-- Phase 1.5 owner decision (2026-12-11): AI quest tuning is opt-in, off by default.
-- Time the Challenger switched "System tuning (AI)" on; NULL = off. The AI
-- pipeline skips everyone without it (ADR-0013).
ALTER TABLE player_settings ADD COLUMN ai_tuning_at INTEGER;
