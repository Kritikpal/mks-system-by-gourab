-- Data the redesigned screens need and V1 does not hold. Only adds: existing rows and queries keep working.
-- Everything else on the screens (health, variance, delay, on-time share, median days to decide) is calculated.

-- Settings screen: one row for the whole application.
CREATE TABLE notification_settings (
    id smallint PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    -- Master switch for every alert and reminder.
    email_enabled boolean NOT NULL DEFAULT true,
    -- Days past its finish date before a task counts as delayed.
    delay_after_days integer NOT NULL DEFAULT 1 CHECK (delay_after_days >= 0),
    notify_vendor boolean NOT NULL DEFAULT true,
    notify_engineers boolean NOT NULL DEFAULT true,
    notify_admins boolean NOT NULL DEFAULT false,
    repeat_every_days integer NOT NULL DEFAULT 3 CHECK (repeat_every_days >= 1),
    max_alerts_per_task integer NOT NULL DEFAULT 5 CHECK (max_alerts_per_task >= 1),
    -- India Standard Time.
    send_time time without time zone NOT NULL DEFAULT '09:00',
    -- Null until an admin changes a setting for the first time.
    updated_by bigint REFERENCES app_user (id) ON DELETE SET NULL,
    updated_at timestamp with time zone
);
INSERT INTO notification_settings DEFAULT VALUES;

-- The engineer shown for the project, and with whom its pending requests wait. At most one per project;
-- being on the membership row, it goes away when that engineer leaves the project.
ALTER TABLE user_project ADD COLUMN is_lead boolean NOT NULL DEFAULT false;
CREATE UNIQUE INDEX user_project_one_lead_idx ON user_project (project_id) WHERE is_lead;

-- The task's planned finish when the report was sent: the report is on time if received by then.
-- Copied because the task's date can change later. Null for reports sent before this column existed.
ALTER TABLE progress_update ADD COLUMN due_date timestamp without time zone;

ALTER TABLE task_notification
    -- The vendor the task was assigned to when the notice was sent; the task may be reassigned later.
    ADD COLUMN vendor_id bigint REFERENCES app_user (id) ON DELETE SET NULL,
    -- The finish date the alert was about. Repeats are counted per date, so moving the date starts over.
    ADD COLUMN task_finish timestamp without time zone,
    -- true when the daily job sent it, false when an admin pressed the button.
    ADD COLUMN automatic boolean NOT NULL DEFAULT false;

-- Vendor counts on the Accounts, Team and Vendor performance screens.
CREATE INDEX task_assignee_idx ON task (assignee_id);
CREATE INDEX progress_update_user_idx ON progress_update (user_id, received_at);
