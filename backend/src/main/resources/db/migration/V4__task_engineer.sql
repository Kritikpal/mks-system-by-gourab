-- Each task gets its own vendor (assignee_id) and engineer. Assignees who are engineers move to the new column.
ALTER TABLE task ADD COLUMN engineer_id bigint REFERENCES app_user (id) ON DELETE SET NULL;
UPDATE task t SET engineer_id = t.assignee_id, assignee_id = NULL
FROM app_user u WHERE u.id = t.assignee_id AND u.role = 'ENGINEER';
CREATE INDEX task_engineer_idx ON task (engineer_id);
