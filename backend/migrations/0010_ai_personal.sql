-- Personalisation (owner decision 2026-12-12): a second opt-in under System tuning.
-- With it, the AI also sees goals, limitations and the Challenger's note; without it,
-- only recent workouts and check-ins. Switching System tuning off clears it too.
ALTER TABLE player_settings ADD COLUMN ai_personal_at INTEGER;
