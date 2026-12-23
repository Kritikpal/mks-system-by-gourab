-- Partial approval: an engineer may approve only part of a reported quantity. The rest becomes a new PENDING
-- update that points back to the report it came from (split_from_id).

-- Quantity the engineer approved. Null until the update is decided.
ALTER TABLE progress_update ADD COLUMN approved_qty numeric(14,3);
-- The report this balance was split from; null for reports that were not split.
ALTER TABLE progress_update ADD COLUMN split_from_id bigint REFERENCES progress_update (id);

-- An approval can never be more than what was reported, nor negative.
ALTER TABLE progress_update ADD CONSTRAINT progress_update_approved_qty_chk
    CHECK (approved_qty IS NULL OR (approved_qty >= 0 AND approved_qty <= done_qty));

-- Approved reports so far were approved in full, unless they were approved but never applied to the task.
UPDATE progress_update SET approved_qty = done_qty WHERE status = 'APPROVED' AND applied;
UPDATE progress_update SET approved_qty = 0 WHERE status = 'APPROVED' AND NOT applied;

CREATE INDEX progress_update_split_idx ON progress_update (split_from_id);
