-- A milestone is a single date: no quantity, no vendor or engineer, finish = start.
-- actual_finish on a milestone is the date it was reached (NULL until it is).

-- Clean rows written before the application enforced this.
UPDATE task
SET qty = 0, unit = '', done_qty = 0, assignee_id = NULL, engineer_id = NULL, duration_days = 0,
    start = COALESCE(start, finish), finish = COALESCE(start, finish)
WHERE is_milestone;

-- Reached milestones get their planned date as the reached date: the real one was never recorded.
UPDATE task SET actual_finish = COALESCE(actual_finish, finish)
WHERE is_milestone AND status = 'COMPLETED';
UPDATE task SET actual_finish = NULL
WHERE is_milestone AND status <> 'COMPLETED';

ALTER TABLE task ADD CONSTRAINT task_milestone_shape CHECK (
    NOT is_milestone OR (
        qty = 0 AND done_qty = 0 AND assignee_id IS NULL AND engineer_id IS NULL
        AND (finish IS NULL OR finish = start)
        AND (actual_finish IS NULL) = (status <> 'COMPLETED')
    )
);
