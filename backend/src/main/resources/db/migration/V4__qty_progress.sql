-- Progress is entered as done quantity; the percent is calculated from it (done_qty / qty).
-- Tasks with no quantity in the .mpp keep qty = 0 and unit = '' and stay at 0%.
ALTER TABLE task ADD COLUMN qty numeric(14,3) NOT NULL DEFAULT 0 CHECK (qty >= 0);
ALTER TABLE task ADD COLUMN unit text NOT NULL DEFAULT '';
ALTER TABLE task ADD COLUMN done_qty numeric(14,3) NOT NULL DEFAULT 0 CHECK (done_qty >= 0);
ALTER TABLE progress_update ADD COLUMN done_qty numeric(14,3);
