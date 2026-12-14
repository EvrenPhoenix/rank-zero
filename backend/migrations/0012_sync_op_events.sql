-- What a sync reply said for each op (its game events: XP, stage, level, titles, rank), so sending the
-- op again after a lost reply brings back the same celebrations instead of none.
-- The daily clean-up drops receipts after 30 days: an op sent again that late is outside the
-- sync window (7 days ago to tomorrow) and is skipped anyway.
ALTER TABLE sync_ops ADD COLUMN events_json TEXT;
