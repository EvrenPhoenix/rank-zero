-- Reference SQL: Clear ALL staging user/player/auth/party data in `rank-zero-staging` D1.
-- Preserves schema, indexes, triggers, and `d1_migrations`.
-- DO NOT run against production. DO NOT execute without first inspecting row counts
-- via `.github/workflows/reset-staging-data.yml` (`mode: dry-run`) and obtaining explicit approval.

DELETE FROM quest_exercises;
DELETE FROM daily_quests;
DELETE FROM checkins;
DELETE FROM awakening_results;
DELETE FROM track_progress;
DELETE FROM personal_bests;
DELETE FROM xp_events;
DELETE FROM player_stats;
DELETE FROM rank_history;
DELETE FROM player_titles;
DELETE FROM sync_ops;
DELETE FROM ai_generations;
DELETE FROM rift_hits;
DELETE FROM rifts;
DELETE FROM party_members;
DELETE FROM chat_authors;
DELETE FROM blocks;
DELETE FROM reports;
DELETE FROM match_queue;
DELETE FROM parties;
DELETE FROM refresh_tokens;
DELETE FROM magic_links;
DELETE FROM auth_identities;
DELETE FROM password_credentials;
DELETE FROM profiles;
DELETE FROM player_settings;
DELETE FROM users;
