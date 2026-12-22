"use client";

import { useQueries } from "@tanstack/react-query";
import Link from "next/link";
import { useState } from "react";
import { ColumnHeaders, type Column } from "@/components/common/column-headers";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { FilterMenu } from "@/components/common/filter-menu";
import { Button } from "@/components/ui/button";
import { Table, TableBody, TableCell, TableRow } from "@/components/ui/table";
import { ROUTES } from "@/config/routes";
import { AttachmentPreviewDialog } from "@/features/progress/attachment-preview-dialog";
import { NotifyEngineerDialog } from "@/features/progress/notify-engineer-dialog";
import { progressApi, queryKeys } from "@/lib/api/endpoints";
import type { ProgressEntry, ProgressStatus, Project, Task } from "@/lib/api/types";
import { downloadCsv } from "@/lib/csv";
import { formatDate, formatDayMonth, plural } from "@/lib/format";
import { ALL_VENDORS, vendorOptions } from "@/lib/labels";
import { daysSince, LONG_WAIT_DAYS } from "@/lib/schedule";
import { useSelection } from "@/lib/use-selection";
import { ui } from "@/styles/classes";

const COLUMNS: Column[] = [
  { label: "WBS", width: "6%" },
  { label: "Task", width: "28%" },
  { label: "Vendor", width: "17%" },
  { label: "Reported", width: "9%", numeric: true },
  { label: "Submitted", width: "12%" },
  { label: "Files", width: "7%" },
  { label: "Engineer", width: "10%" },
  { label: "Actions", width: "7%", numeric: true },
];
const COLUMN_COUNT = COLUMNS.length + 1;
/** The API returns at most this many requests per status. */
const API_LIMIT = 200;

const STATUSES: ProgressStatus[] = ["PENDING", "APPROVED", "REJECTED"];
type View = ProgressStatus | "ALL";
const VIEWS: { value: View; label: string; word: string }[] = [
  { value: "PENDING", label: "Pending", word: "pending " },
  { value: "APPROVED", label: "Approved", word: "approved " },
  { value: "REJECTED", label: "Rejected", word: "rejected " },
  { value: "ALL", label: "All", word: "" },
];

export function ProjectApprovals({ project, tasks }: { project: Project; tasks: Task[] }) {
  const lists = useQueries({
    queries: STATUSES.map((status) => ({
      queryKey: queryKeys.progress(status, project.id),
      queryFn: () => progressApi.list(status, project.id),
    })),
  });
  const [view, setView] = useState<View>("PENDING");
  const [vendor, setVendor] = useState(ALL_VENDORS);
  const [reminding, setReminding] = useState(false);
  const [preview, setPreview] = useState<ProgressEntry | null>(null);

  const isPending = lists.some((list) => list.isPending);
  const error = lists.find((list) => list.isError)?.error;
  const all = lists.flatMap((list) => list.data ?? []);
  const inView = all.filter((entry) => view === "ALL" || entry.status === view);
  const shown = inView
    .filter((entry) => vendor === ALL_VENDORS || entry.updatedBy === vendor)
    // Waiting requests: the one that waited longest first. History: the latest first.
    .sort((a, b) => (Date.parse(a.receivedAt) - Date.parse(b.receivedAt)) * (view === "PENDING" ? 1 : -1));
  const selectable = shown.filter((entry) => entry.status === "PENDING");
  const selection = useSelection(selectable.map((entry) => entry.id));
  const selected = selectable.filter((entry) => selection.has(entry.id));
  const units = new Map(tasks.map((task) => [task.id, task.unit]));
  const word = VIEWS.find((option) => option.value === view)?.word ?? "";

  function countOf(status: View): string {
    const chosen = lists.filter((_, index) => status === "ALL" || STATUSES[index] === status);
    const count = chosen.reduce((sum, list) => sum + (list.data?.length ?? 0), 0);
    return chosen.some((list) => list.data?.length === API_LIMIT) ? `${count}+` : String(count);
  }

  function reported(entry: ProgressEntry): string {
    return entry.taskQty > 0
      ? `${entry.doneQty.toLocaleString()} ${units.get(entry.taskId) ?? ""}`.trim()
      : `${Math.round(entry.percentComplete)}%`;
  }

  function engineerOf(entry: ProgressEntry): string | null {
    return entry.reviewedBy ?? project.engineerName;
  }

  function exportRows() {
    downloadCsv(`${project.title} approvals.csv`, [
      ["WBS", "Task", "Vendor", "Reported", "Status", "Submitted", "Files", "Engineer"],
      ...shown.map((entry) => [
        entry.wbs,
        entry.taskName,
        entry.updatedBy,
        reported(entry),
        entry.status.toLowerCase(),
        formatDate(entry.receivedAt),
        entry.attachments.length,
        engineerOf(entry),
      ]),
    ]);
  }

  return (
    <>
      <div className={ui.listBar}>
        <div className={ui.accountTabList} role="group" aria-label="Filter by decision">
          {VIEWS.map((option) => (
            <button
              key={option.value}
              type="button"
              className={ui.accountTab}
              aria-current={option.value === view ? "true" : undefined}
              onClick={() => setView(option.value)}
            >
              {option.label} {isPending ? "" : countOf(option.value)}
            </button>
          ))}
        </div>
        <div className={ui.listTools}>
          <FilterMenu
            text={`Vendor: ${vendor === ALL_VENDORS ? "all" : vendor}`}
            value={vendor}
            options={vendorOptions(all.map((entry) => entry.updatedBy))}
            onChange={setVendor}
          />
          <Button variant="outline" disabled={shown.length === 0} onClick={exportRows}>
            Export
          </Button>
        </div>
      </div>
      {selected.length > 0 ? (
        <div className={ui.panelBarTinted}>
          <span>
            <span className={ui.strongDark}>{selected.length} selected</span>{" "}
            <span className={ui.muted}>{waitingWith(selected.length, project.engineerName)}</span>
          </span>
          <Button size="sm" onClick={() => setReminding(true)}>
            Remind engineer
          </Button>
        </div>
      ) : null}
      <Table className={ui.listTable}>
        <ColumnHeaders
          columns={[
            {
              width: "4%",
              label: (
                <input
                  type="checkbox"
                  className={ui.tableCheckbox}
                  aria-label="Select all pending requests"
                  checked={selection.all}
                  onChange={(event) => selection.toggleAll(event.target.checked)}
                />
              ),
            },
            ...COLUMNS,
          ]}
        />
        <TableBody>
          {isPending && !error ? <LoadingRows columns={COLUMN_COUNT} /> : null}
          {error ? <ErrorRow columns={COLUMN_COUNT} error={error} /> : null}
          {!isPending && !error && shown.length === 0 ? (
            <EmptyRow columns={COLUMN_COUNT} message={`No ${word}requests.`} />
          ) : null}
          {shown.map((entry) => (
            <TableRow key={entry.id}>
              <TableCell>
                {entry.status === "PENDING" ? (
                  <input
                    type="checkbox"
                    className={ui.tableCheckbox}
                    aria-label={`Select ${entry.taskName}`}
                    checked={selection.has(entry.id)}
                    onChange={() => selection.toggle(entry.id)}
                  />
                ) : null}
              </TableCell>
              <TableCell className={ui.mutedCell}>{entry.wbs}</TableCell>
              <th scope="row" className={ui.rowHeader}>
                <Link href={ROUTES.projectTask(project.id, entry.taskId)} className={ui.link}>
                  {entry.taskName}
                </Link>
              </th>
              <TableCell>{entry.updatedBy}</TableCell>
              <TableCell className={ui.numericStrong}>{reported(entry)}</TableCell>
              <TableCell>
                {formatDayMonth(entry.receivedAt)}
                <Outcome entry={entry} />
              </TableCell>
              <TableCell>
                {entry.attachments.length > 0 ? (
                  <button type="button" className={ui.linkButton} onClick={() => setPreview(entry)}>
                    {filesOf(entry)}
                  </button>
                ) : null}
              </TableCell>
              <TableCell>{engineerOf(entry)}</TableCell>
              <TableCell className={ui.numeric}>
                <Button
                  variant="outline"
                  size="sm"
                  nativeButton={false}
                  aria-label={`View ${entry.taskName}`}
                  render={<Link href={ROUTES.projectTask(project.id, entry.taskId)} />}
                >
                  View
                </Button>
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
      <p className={ui.tableNote}>
        Showing {shown.length} of {inView.length} {word}
        {inView.length === 1 ? "request" : "requests"} in this project, {view === "PENDING" ? "oldest" : "newest"} first.
      </p>
      <NotifyEngineerDialog
        entries={reminding ? selected : []}
        onClose={() => setReminding(false)}
        onSent={selection.clear}
      />
      <AttachmentPreviewDialog key={preview?.id} entry={preview} initialIndex={0} onClose={() => setPreview(null)} />
    </>
  );
}

function waitingWith(count: number, engineer: string | null): string {
  if (!engineer) {
    return "This project has no engineer.";
  }
  return `${count === 1 ? "This is" : count === 2 ? "Both are" : "All are"} with ${engineer}.`;
}

/** "4 photos", or "4 files" when one of them is not a picture. */
function filesOf(entry: ProgressEntry): string {
  const areImages = entry.attachments.every((file) => file.contentType?.startsWith("image/"));
  return plural(entry.attachments.length, areImages ? "photo" : "file");
}

/** The line under the date: how long a request waits, or what was decided and when. */
function Outcome({ entry }: { entry: ProgressEntry }) {
  if (entry.status !== "PENDING") {
    const word = entry.status === "APPROVED" ? "Approved" : "Rejected";
    return (
      <div className={ui.noteText}>
        {word} {formatDayMonth(entry.reviewedAt)}
      </div>
    );
  }
  const days = daysSince(entry.receivedAt);
  return (
    <div className={days >= LONG_WAIT_DAYS ? ui.lateNoteStrong : ui.noteText}>
      {days === 0 ? "Sent today" : `Waiting ${plural(days, "day")}`}
    </div>
  );
}
