-- Progress entered by a vendor is PENDING until an engineer approves it; only then does it change the task.
ALTER TABLE progress_update ADD COLUMN status text NOT NULL DEFAULT 'APPROVED'
    CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'));
ALTER TABLE progress_update ALTER COLUMN status SET DEFAULT 'PENDING';
ALTER TABLE progress_update ADD COLUMN reviewed_by bigint REFERENCES app_user (id);
ALTER TABLE progress_update ADD COLUMN reviewed_at timestamp with time zone;
ALTER TABLE progress_update ADD COLUMN review_remark text;
-- false when an approved update was older than one already applied, so it is kept in history only.
ALTER TABLE progress_update ADD COLUMN applied boolean NOT NULL DEFAULT false;
UPDATE progress_update SET applied = true;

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
CREATE INDEX progress_update_task_idx ON progress_update (task_id);
