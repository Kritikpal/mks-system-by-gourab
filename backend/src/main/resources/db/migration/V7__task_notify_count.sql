-- Tracks how many times admins sent an email notification for a task.
ALTER TABLE task ADD COLUMN notify_count integer NOT NULL DEFAULT 0;
