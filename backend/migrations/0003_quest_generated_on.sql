-- Local date on which a quest was generated. A quest pre-generated for tomorrow is
-- rebuilt (if untouched) once its day arrives, with the full picture of yesterday.
ALTER TABLE daily_quests ADD COLUMN generated_on TEXT;
