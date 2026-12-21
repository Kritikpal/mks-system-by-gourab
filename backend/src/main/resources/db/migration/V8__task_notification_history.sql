-- History of email notifications sent for each task (delay alerts and engineer reminders).
CREATE TABLE task_notification (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    task_id bigint NOT NULL REFERENCES task(id) ON DELETE CASCADE,
    kind text NOT NULL,
    sent_by text NOT NULL,
    recipient_count integer NOT NULL DEFAULT 0,
    note text,
    sent_at timestamp with time zone NOT NULL DEFAULT now()
);

CREATE INDEX idx_task_notification_task ON task_notification(task_id, sent_at DESC);
