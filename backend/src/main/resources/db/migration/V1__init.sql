-- Generated from Daya_schema.xlsx
CREATE TABLE project (
    id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    guid uuid,
    title text NOT NULL,
    subject text,
    company text,
    author text,
    last_author text,
    creation_date timestamp without time zone,
    last_saved timestamp without time zone,
    revision integer,
    currency_code text,
    start_date timestamp without time zone,
    finish_date timestamp without time zone,
    actual_start timestamp without time zone,
    duration_days numeric(12,4),
    default_calendar_unique_id integer,
    mpp_raw jsonb NOT NULL DEFAULT '{}',
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (id)
);

CREATE TABLE app_user (
    id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    name text NOT NULL,
    phone text UNIQUE,
    email text UNIQUE,
    password_hash text NOT NULL,
    role text NOT NULL,
    is_active boolean NOT NULL DEFAULT true,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (id),
    CHECK (phone IS NOT NULL OR email IS NOT NULL),
    CHECK (role IN ('ADMIN', 'VENDOR'))
);

CREATE TABLE schedule_import (
    id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    project_id bigint NOT NULL,
    file_name text NOT NULL,
    file_sha256 text NOT NULL,
    file_bytes bytea,
    uploaded_at timestamp with time zone NOT NULL DEFAULT now(),
    tasks_added integer,
    tasks_updated integer,
    tasks_removed integer,
    progress_overwritten integer,
    PRIMARY KEY (id)
);

CREATE TABLE task (
    id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    project_id bigint NOT NULL,
    mpp_unique_id integer NOT NULL,
    guid uuid,
    mpp_id integer NOT NULL,
    parent_id bigint,
    wbs text NOT NULL,
    outline_number text,
    outline_level integer NOT NULL,
    name text NOT NULL,
    notes text,
    is_summary boolean NOT NULL DEFAULT false,
    is_milestone boolean NOT NULL DEFAULT false,
    is_critical boolean NOT NULL DEFAULT false,
    is_active boolean NOT NULL DEFAULT true,
    task_type text,
    task_mode text,
    constraint_type text,
    constraint_date timestamp without time zone,
    priority integer,
    calendar_unique_id integer,
    created_in_mpp timestamp without time zone,
    start timestamp without time zone,
    finish timestamp without time zone,
    duration_days numeric(12,4),
    scheduled_start timestamp without time zone,
    scheduled_finish timestamp without time zone,
    scheduled_duration_days numeric(12,4),
    early_start timestamp without time zone,
    early_finish timestamp without time zone,
    late_start timestamp without time zone,
    late_finish timestamp without time zone,
    total_slack_days numeric(12,4),
    free_slack_days numeric(12,4),
    start_slack_days numeric(12,4),
    finish_slack_days numeric(12,4),
    baseline_start timestamp without time zone,
    baseline_finish timestamp without time zone,
    baseline_duration_days numeric(12,4),
    percent_complete numeric(5,2) NOT NULL DEFAULT 0,
    actual_start timestamp without time zone,
    actual_finish timestamp without time zone,
    activity_percent_complete numeric(5,2),
    percent_work_complete numeric(5,2),
    actual_duration_days numeric(12,4),
    remaining_duration_days numeric(12,4),
    complete_through timestamp without time zone,
    resume timestamp without time zone,
    stop timestamp without time zone,
    work_splits jsonb,
    progress_source text NOT NULL DEFAULT 'MPP',
    progress_updated_at timestamp with time zone,
    last_import_id bigint,
    removed_in_import_id bigint,
    mpp_raw jsonb NOT NULL DEFAULT '{}',
    PRIMARY KEY (id),
    UNIQUE (project_id, mpp_unique_id)
);

CREATE TABLE user_project (
    user_id bigint NOT NULL,
    project_id bigint NOT NULL,
    PRIMARY KEY (user_id, project_id)
);

CREATE TABLE progress_update (
    id bigint GENERATED ALWAYS AS IDENTITY NOT NULL,
    user_id bigint NOT NULL,
    task_id bigint NOT NULL,
    percent_complete numeric(5,2) NOT NULL,
    actual_start timestamp without time zone,
    actual_finish timestamp without time zone,
    remark text,
    recorded_at timestamp with time zone NOT NULL,
    received_at timestamp with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (id)
);

ALTER TABLE schedule_import ADD FOREIGN KEY (project_id) REFERENCES project (id);
ALTER TABLE task ADD FOREIGN KEY (project_id) REFERENCES project (id);
ALTER TABLE task ADD FOREIGN KEY (parent_id) REFERENCES task (id);
ALTER TABLE task ADD FOREIGN KEY (last_import_id) REFERENCES schedule_import (id);
ALTER TABLE task ADD FOREIGN KEY (removed_in_import_id) REFERENCES schedule_import (id);
ALTER TABLE user_project ADD FOREIGN KEY (user_id) REFERENCES app_user (id);
ALTER TABLE user_project ADD FOREIGN KEY (project_id) REFERENCES project (id);
ALTER TABLE progress_update ADD FOREIGN KEY (user_id) REFERENCES app_user (id);
ALTER TABLE progress_update ADD FOREIGN KEY (task_id) REFERENCES task (id);
