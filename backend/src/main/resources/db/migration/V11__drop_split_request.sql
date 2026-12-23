-- A partial approval now closes the whole request: the part not approved is sent again by the vendor,
-- so no request is split from another any more.
DROP INDEX IF EXISTS progress_update_split_idx;
ALTER TABLE progress_update DROP COLUMN split_from_id;
