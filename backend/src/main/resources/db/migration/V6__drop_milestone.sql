-- Milestones are gone: each one becomes an ordinary one-day task on its date, with no quantity or people.
UPDATE task SET duration_days = 1 WHERE is_milestone AND start IS NOT NULL;

-- Dropping the column also drops the two checks that use it (task_milestone_shape and NOT (is_milestone AND is_summary)).
ALTER TABLE task DROP COLUMN is_milestone;
