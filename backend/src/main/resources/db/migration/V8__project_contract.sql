-- Contract details typed in by an admin. Amounts are in crore (1 crore = 10 million rupees). All are optional.
ALTER TABLE project ADD COLUMN agreement_no text;
ALTER TABLE project ADD COLUMN commencement_date date;
ALTER TABLE project ADD COLUMN agreement_amount_cr numeric(12,2) CHECK (agreement_amount_cr >= 0);
ALTER TABLE project ADD COLUMN executed_amount_cr numeric(12,2) CHECK (executed_amount_cr >= 0);
