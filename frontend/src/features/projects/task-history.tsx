"use client";

import { useState } from "react";
import { Button } from "@/components/ui/button";
import { AttachmentPreviewDialog } from "@/features/progress/attachment-preview-dialog";
import type { ProgressEntry, Task, TaskNotification } from "@/lib/api/types";
import { formatDate, formatDayMonth, plural } from "@/lib/format";
import { daysSince } from "@/lib/schedule";
import { ui } from "@/styles/classes";

type Item =
  | { kind: "report"; at: string; entry: ProgressEntry; total: number | null }
  | { kind: "notice"; at: string; notice: TaskNotification };

/** Newest first; each approved or pending report carries the running total it brings the task to. */
function itemsOf(entries: ProgressEntry[], notices: TaskNotification[]): Item[] {
  let approved = 0;
  const reports = [...entries]
    .sort((a, b) => a.receivedAt.localeCompare(b.receivedAt))
    .map((entry): Item => {
      if (entry.status === "APPROVED") approved += entry.approvedQty ?? entry.doneQty;
      const total = entry.status === "REJECTED" ? null : approved + (entry.status === "PENDING" ? entry.doneQty : 0);
      return { kind: "report", at: entry.receivedAt, entry, total };
    });
  const sent = notices
    .filter((notice) => notice.kind === "DELAY")
    .map((notice): Item => ({ kind: "notice", at: notice.sentAt, notice }));
  return [...reports, ...sent].sort((a, b) => b.at.localeCompare(a.at));
}

function filesText(entry: ProgressEntry): string {
  const photos = entry.attachments.every((file) => file.contentType?.startsWith("image/"));
  return `${plural(entry.attachments.length, photos ? "photo" : "file")} attached`;
}

type Props = {
  task: Task;
  entries: ProgressEntry[];
  notices: TaskNotification[];
};

export function TaskHistory({ task, entries, notices }: Props) {
  const [photosOnly, setPhotosOnly] = useState(false);
  const [preview, setPreview] = useState<ProgressEntry | null>(null);
  const all = itemsOf(entries, notices);
  const items = photosOnly ? all.filter((item) => item.kind === "report" && item.entry.attachments.length > 0) : all;
  const measured = task.qty > 0;
  const amount = (value: number) => `${value.toLocaleString()} ${task.unit}`.trim();

  return (
    <section className={ui.panel}>
      <div className={ui.panelHeading}>
        <h2 className={ui.sectionTitle}>History</h2>
        <Button variant="outline" size="sm" aria-pressed={photosOnly} onClick={() => setPhotosOnly(!photosOnly)}>
          {photosOnly ? "Show everything" : "Show photos only"}
        </Button>
      </div>
      {items.length === 0 ? (
        <p className={ui.historyEmpty}>{photosOnly ? "No report has photos yet." : "Nothing reported on this task yet."}</p>
      ) : (
        <ol className={ui.historyList}>
          {items.map((item) =>
            item.kind === "notice" ? (
              <li key={`n${item.notice.id}`} className={ui.historyItem}>
                <div className={ui.historyDate}>{formatDate(item.at)}</div>
                <div className={ui.historyBody}>
                  <div className={ui.historyHead}>
                    <span className={ui.strong}>Delay notice sent{task.assigneeName ? ` to ${task.assigneeName}` : ""}</span>
                    <span className={`${ui.chip} ${ui.chipGrey}`}>Notice</span>
                  </div>
                  <p className={ui.historyLine}>
                    Sent by {item.notice.sentBy}
                    {item.notice.note ? `: ${item.notice.note}` : "."}
                  </p>
                </div>
              </li>
            ) : (
              <li key={`r${item.entry.id}`} className={ui.historyItem}>
                <div className={ui.historyDate}>{formatDate(item.at)}</div>
                <ReportBody
                  entry={item.entry}
                  total={item.total}
                  what={measured ? `reported ${amount(item.entry.doneQty)}` : `reported ${item.entry.percentComplete}%`}
                  totalText={item.total !== null && measured ? `Running total ${item.total.toLocaleString()} of ${amount(task.qty)}.` : null}
                  onFiles={() => setPreview(item.entry)}
                />
              </li>
            ),
          )}
        </ol>
      )}
      <AttachmentPreviewDialog key={preview?.id} entry={preview} initialIndex={0} onClose={() => setPreview(null)} />
    </section>
  );
}

type BodyProps = {
  entry: ProgressEntry;
  total: number | null;
  what: string;
  totalText: string | null;
  onFiles: () => void;
};

function ReportBody({ entry, what, totalText, onFiles }: BodyProps) {
  const chip =
    entry.status === "PENDING" ? (
      <span className={`${ui.chip} ${ui.chipAmber}`}>Awaiting approval</span>
    ) : entry.status === "APPROVED" ? (
      <span className={`${ui.chip} ${ui.chipGreen}`}>Approved</span>
    ) : (
      <span className={`${ui.chip} ${ui.chipRed}`}>Rejected</span>
    );
  const waiting = entry.status === "PENDING" ? daysSince(entry.receivedAt) : 0;
  return (
    <div className={ui.historyBody}>
      <div className={ui.historyHead}>
        <span className={ui.strong}>
          {entry.updatedBy} {what}
        </span>
        {chip}
      </div>
      <p className={ui.historyLine}>
        {entry.status === "REJECTED" ? "Not added to the total. " : totalText ? `${totalText} ` : ""}
        {entry.attachments.length > 0 ? (
          <button type="button" className={ui.linkButton} onClick={onFiles}>
            {filesText(entry)}.
          </button>
        ) : null}
      </p>
      {entry.remark ? <p className={ui.historyRemark}>Vendor: {entry.remark}</p> : null}
      {entry.status === "PENDING" ? (
        <p className={ui.historyRemark}>{waiting > 0 ? `Waiting ${plural(waiting, "day")}.` : "Sent today."}</p>
      ) : null}
      {entry.reviewedBy ? (
        <p className={ui.historyRemark}>
          {entry.reviewedBy}
          {entry.reviewRemark ? `: ${entry.reviewRemark}` : `, ${formatDayMonth(entry.reviewedAt)}.`}
        </p>
      ) : null}
    </div>
  );
}
