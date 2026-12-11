-- When an admin last nudged the engineers about this (still pending) progress update.
ALTER TABLE progress_update ADD COLUMN last_reminded_at timestamptz;
