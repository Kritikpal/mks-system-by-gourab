-- Native project management schema. Tasks are created and edited in the app (no .mpp import).

CREATE TABLE project (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    title text NOT NULL,
    status text NOT NULL DEFAULT 'PLANNING'
        CHECK (status IN ('PLANNING', 'ACTIVE', 'ON_HOLD', 'COMPLETED')),
    -- Typed in by an admin.
    start_date timestamp without time zone,
    -- Derived: the latest task finish. Maintained by TaskTree.refresh, never edited directly.
    finish_date timestamp without time zone,
    created_at timestamp with time zone NOT NULL DEFAULT now()
);

CREATE TABLE app_user (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name text NOT NULL,
    phone text UNIQUE,
    email text UNIQUE,
    password_hash text NOT NULL,
    role text NOT NULL CHECK (role IN ('ADMIN', 'VENDOR', 'ENGINEER')),
    is_active boolean NOT NULL DEFAULT true,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    CHECK (phone IS NOT NULL OR email IS NOT NULL)
);

CREATE TABLE user_project (
    user_id bigint NOT NULL REFERENCES app_user (id),
    project_id bigint NOT NULL REFERENCES project (id),
    PRIMARY KEY (user_id, project_id)
);

CREATE TABLE task (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id bigint NOT NULL REFERENCES project (id),
    parent_id bigint REFERENCES task (id) ON DELETE CASCADE,
    -- Order among siblings (0-based). The only thing typed in; the three columns below follow from it.
    position integer NOT NULL DEFAULT 0 CHECK (position >= 0),
    -- Derived by TaskTree.refresh: depth-first order in the project, outline code ("1.2.3"), depth (1 = top).
    seq integer NOT NULL DEFAULT 0,
    wbs text NOT NULL DEFAULT '',
    outline_level integer NOT NULL DEFAULT 1,
    name text NOT NULL,
    notes text,
    -- Derived: a task with children. Its dates and progress are rolled up from them.
    is_summary boolean NOT NULL DEFAULT false,
    is_milestone boolean NOT NULL DEFAULT false,
    status text NOT NULL DEFAULT 'NOT_STARTED'
        CHECK (status IN ('NOT_STARTED', 'IN_PROGRESS', 'COMPLETED', 'BLOCKED')),
    priority text NOT NULL DEFAULT 'NORMAL' CHECK (priority IN ('LOW', 'NORMAL', 'HIGH')),
    assignee_id bigint REFERENCES app_user (id) ON DELETE SET NULL,
    start timestamp without time zone,
    finish timestamp without time zone,
    duration_days numeric(12,4),
    -- Progress is entered as done quantity; the percent is calculated from it (done_qty / qty).
    qty numeric(14,3) NOT NULL DEFAULT 0 CHECK (qty >= 0),
    unit text NOT NULL DEFAULT '',
    done_qty numeric(14,3) NOT NULL DEFAULT 0 CHECK (done_qty >= 0),
    percent_complete numeric(5,2) NOT NULL DEFAULT 0,
    actual_start timestamp without time zone,
    actual_finish timestamp without time zone,
    progress_source text NOT NULL DEFAULT 'MANUAL',
    progress_updated_at timestamp with time zone,
    -- How many times admins sent an email notification for this task.
    notify_count integer NOT NULL DEFAULT 0,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    CHECK (NOT (is_milestone AND is_summary))
);
CREATE INDEX task_project_seq_idx ON task (project_id, seq);
CREATE INDEX task_parent_idx ON task (parent_id);

-- Progress entered by a vendor is PENDING until an engineer approves it; only then does it change the task.
CREATE TABLE progress_update (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id bigint NOT NULL REFERENCES app_user (id),
    task_id bigint NOT NULL REFERENCES task (id),
    percent_complete numeric(5,2) NOT NULL,
    done_qty numeric(14,3),
    actual_start timestamp without time zone,
    actual_finish timestamp without time zone,
    remark text,
    recorded_at timestamp with time zone NOT NULL,
    received_at timestamp with time zone NOT NULL DEFAULT now(),
    status text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    reviewed_by bigint REFERENCES app_user (id),
    reviewed_at timestamp with time zone,
    review_remark text,
    -- false when an approved update was older than one already applied, so it is kept in history only.
    applied boolean NOT NULL DEFAULT false,
    -- When an admin last nudged the engineers about this (still pending) update.
    last_reminded_at timestamp with time zone
);
CREATE INDEX progress_update_task_idx ON progress_update (task_id);

CREATE TABLE progress_attachment (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    progress_update_id bigint NOT NULL REFERENCES progress_update (id),
    file_name text NOT NULL,
    content_type text,
    size bigint NOT NULL,
    file_bytes bytea NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE INDEX progress_attachment_update_idx ON progress_attachment (progress_update_id);

-- History of email notifications sent for each task (delay alerts and engineer reminders).
CREATE TABLE task_notification (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    task_id bigint NOT NULL REFERENCES task (id) ON DELETE CASCADE,
    kind text NOT NULL,
    sent_by text NOT NULL,
    recipient_count integer NOT NULL DEFAULT 0,
    note text,
    sent_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE INDEX idx_task_notification_task ON task_notification (task_id, sent_at DESC);
