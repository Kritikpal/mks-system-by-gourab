-- The day the automatic delay alerts last went out, so a restart or a second server cannot send them twice.
ALTER TABLE notification_settings ADD COLUMN last_alert_run date;
