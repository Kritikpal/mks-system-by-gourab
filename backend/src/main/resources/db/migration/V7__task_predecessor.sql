-- A task may name one predecessor in its own project; the service checks the project, loops and dates.
-- Deleting the predecessor clears the link rather than deleting the dependent task.
ALTER TABLE task ADD COLUMN predecessor_id bigint REFERENCES task (id) ON DELETE SET NULL;
ALTER TABLE task ADD CONSTRAINT task_not_own_predecessor CHECK (predecessor_id IS NULL OR predecessor_id <> id);
