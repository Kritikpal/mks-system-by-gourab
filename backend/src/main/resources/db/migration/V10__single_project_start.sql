-- The start date and the date of commencement were the same date, so only start_date is kept.
-- Where a project had only a commencement date, that becomes its start date.
UPDATE project SET start_date = commencement_date::timestamp
WHERE start_date IS NULL AND commencement_date IS NOT NULL;
ALTER TABLE project DROP COLUMN commencement_date;
