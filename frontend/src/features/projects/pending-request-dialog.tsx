"use client";

import { BellRing } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import type { ProgressEntry } from "@/lib/api/types";
import { formatDateTime } from "@/lib/format";
import { ui } from "@/styles/classes";

type Props = {
  /** The pending request to show; the dialog is closed while this is null. */
  entry: ProgressEntry | null;
  onClose: () => void;
  onNotify: (entry: ProgressEntry) => void;
};

/** What the vendor reported on a task, with a way to nudge the engineers to review it. */
export function PendingRequestDialog({ entry, onClose, onNotify }: Props) {
  return (
    <Dialog open={entry !== null} onOpenChange={(open) => (open ? undefined : onClose())}>
      <DialogContent className={ui.dialogNarrow}>
        {entry ? (
          <>
            <DialogHeader>
              <DialogTitle>Pending progress request</DialogTitle>
              <DialogDescription>
                {entry.wbs} {entry.taskName}, sent by {entry.updatedBy} on {formatDateTime(entry.receivedAt)}.
              </DialogDescription>
            </DialogHeader>
            <div className="space-y-1 text-sm">
              <div>
                Done so far {entry.oldDoneQty}, reports +{entry.doneQty} of {entry.taskQty} ({entry.percentComplete}% of the task)
              </div>
              {entry.remark ? <div className={ui.tableCellMuted}>{entry.remark}</div> : null}
              {entry.lastRemindedAt ? (
                <div className={ui.tableCellMuted}>Engineers reminded {formatDateTime(entry.lastRemindedAt)}</div>
              ) : null}
            </div>
            <DialogFooter>
              <Button type="button" variant="outline" onClick={onClose}>
                Close
              </Button>
              <Button type="button" onClick={() => onNotify(entry)}>
                <BellRing className={ui.icon} />
                Notify engineer
              </Button>
            </DialogFooter>
          </>
        ) : null}
      </DialogContent>
    </Dialog>
  );
}
