-- Imports no longer overwrite progress, so there is nothing to count.
ALTER TABLE schedule_import DROP COLUMN progress_overwritten;
