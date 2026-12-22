"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useState } from "react";
import { ColumnHeaders, type Column } from "@/components/common/column-headers";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { FilterMenu } from "@/components/common/filter-menu";
import { PlanBar } from "@/components/common/plan-bar";
import { Button } from "@/components/ui/button";
import { Table, TableBody, TableCell, TableRow } from "@/components/ui/table";
import { ROUTES } from "@/config/routes";
import { NotifyDelayDialog } from "@/features/projects/notify-delay-dialog";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { DelayedTask, Project } from "@/lib/api/types";
import { downloadCsv } from "@/lib/csv";
import { formatDate, formatDayMonth, plural } from "@/lib/format";
import { ALL_VENDORS, vendorOptions } from "@/lib/labels";
import { useSelection } from "@/lib/use-selection";
import { ui } from "@/styles/classes";

const COLUMNS: Column[] = [
  { label: "WBS", width: "6%" },
  { label: "Task", width: "24%" },
  { label: "Assigned to", width: "17%" },
  { label: "Planned finish", width: "10%" },
  { label: "Delay", width: "8%", numeric: true },
  { label: "Progress", width: "15%" },
  { label: "Last report", width: "8%" },
  { label: "Delay notice", width: "8%" },
];
const COLUMN_COUNT = COLUMNS.length + 1;

/** "9 tasks and 2 milestones". */
function describe(tasks: DelayedTask[]): string {
  const milestones = tasks.filter((task) => task.isMilestone).length;
  const work = plural(tasks.length - milestones, "task");
  return milestones > 0 ? `${work} and ${plural(milestones, "milestone")}` : work;
}

/** What to know before sending a notice for these tasks. */
function noticeNote(tasks: DelayedTask[]): string {
  const sent = tasks.filter((task) => task.lastNoticeAt).length;
  return sent === 0
    ? "No delay notice has been sent for these tasks."
    : `A delay notice was already sent for ${sent} of them.`;
}

function exportRows(project: Project, tasks: DelayedTask[]) {
  downloadCsv(`${project.title} delayed tasks.csv`, [
    ["WBS", "Task", "Assigned to", "Planned finish", "Days late", "Progress %", "Last report", "Delay notice"],
    ...tasks.map((task) => [
      task.wbs,
      task.name,
      task.assigneeName,
      formatDate(task.finish),
      task.delayDays,
      Math.round(task.percentComplete),
      task.lastReportAt && formatDate(task.lastReportAt),
      task.lastNoticeAt && formatDate(task.lastNoticeAt),
    ]),
  ]);
}

export function DelayedTasksTable({ project }: { project: Project }) {
  const delayed = useQuery({
    queryKey: queryKeys.delayedTasks(project.id),
    queryFn: () => projectsApi.delayedTasks(project.id),
  });
  const [vendor, setVendor] = useState(ALL_VENDORS);
  const [notifying, setNotifying] = useState(false);

  const all = delayed.data ?? [];
  const shown = all
    .filter((task) => vendor === ALL_VENDORS || task.assigneeName === vendor)
    .sort((a, b) => b.delayDays - a.delayDays);
  // Milestones have no vendor to write to.
  const selectable = shown.filter((task) => !task.isMilestone);
  const selection = useSelection(selectable.map((task) => task.id));
  const selected = selectable.filter((task) => selection.has(task.id));

  return (
    <>
      <div className={ui.panelBar}>
        <p className={ui.muted}>
          Tasks past their planned finish and not yet complete.{" "}
          {all.length > 0 ? (
            <>
              <span className={ui.strongDark}>{describe(all)}</span>, longest slip{" "}
              {plural(Math.max(...all.map((task) => task.delayDays)), "day")}.
            </>
          ) : null}
        </p>
        <div className={ui.tools}>
          <FilterMenu
            text={`Vendor: ${vendor === ALL_VENDORS ? "all" : vendor}`}
            value={vendor}
            options={vendorOptions(all.map((task) => task.assigneeName))}
            onChange={setVendor}
          />
          <Button variant="outline" disabled={shown.length === 0} onClick={() => exportRows(project, shown)}>
            Export
          </Button>
        </div>
      </div>
      {selected.length > 0 ? (
        <div className={ui.panelBarTinted}>
          <span>
            <span className={ui.strongDark}>{selected.length} selected</span>{" "}
            <span className={ui.muted}>{noticeNote(selected)}</span>
          </span>
          <Button size="sm" onClick={() => setNotifying(true)}>
            Notify vendors of delay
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
                  aria-label="Select all delayed tasks"
                  checked={selection.all}
                  onChange={(event) => selection.toggleAll(event.target.checked)}
                />
              ),
            },
            ...COLUMNS,
          ]}
        />
        <TableBody>
          {delayed.isPending ? <LoadingRows columns={COLUMN_COUNT} /> : null}
          {delayed.isError ? <ErrorRow columns={COLUMN_COUNT} error={delayed.error} /> : null}
          {delayed.data && shown.length === 0 ? (
            <EmptyRow
              columns={COLUMN_COUNT}
              message={all.length === 0 ? "No delayed tasks in this project." : "No delayed tasks for this vendor."}
            />
          ) : null}
          {shown.map((task) => (
            <TableRow key={task.id}>
              <TableCell>
                {task.isMilestone ? null : (
                  <input
                    type="checkbox"
                    className={ui.tableCheckbox}
                    aria-label={`Select ${task.name}`}
                    checked={selection.has(task.id)}
                    onChange={() => selection.toggle(task.id)}
                  />
                )}
              </TableCell>
              <TableCell className={ui.mutedCell}>{task.wbs}</TableCell>
              <th scope="row" className={ui.rowHeader}>
                <Link href={ROUTES.projectTask(project.id, task.id)} className={ui.link}>
                  {task.name}
                </Link>
              </th>
              <TableCell className={task.isMilestone ? ui.mutedCell : undefined}>
                {task.isMilestone ? "Milestone" : task.assigneeName}
              </TableCell>
              <TableCell>{formatDayMonth(task.finish)}</TableCell>
              <TableCell className={ui.badNumber}>{plural(task.delayDays, "day")}</TableCell>
              <TableCell>
                {task.isMilestone ? null : (
                  <div className={ui.planCell}>
                    <PlanBar percent={task.percentComplete} />
                    <span className={ui.planText}>{Math.round(task.percentComplete)}%</span>
                  </div>
                )}
              </TableCell>
              <TableCell>{formatDayMonth(task.lastReportAt)}</TableCell>
              <TableCell>
                <Notice task={task} />
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
      <p className={ui.tableNote}>
        {shown.length === all.length ? `Showing all ${all.length}` : `Showing ${shown.length} of ${all.length}`}, longest
        delay first. Milestones have no vendor, so no notice can be sent for them.
      </p>
      <NotifyDelayDialog
        projectId={project.id}
        projectTitle={project.title}
        tasks={selected}
        open={notifying}
        onClose={(sent) => {
          setNotifying(false);
          if (sent) selection.clear();
        }}
      />
    </>
  );
}

function Notice({ task }: { task: DelayedTask }) {
  if (task.lastNoticeAt) {
    return `Sent ${formatDayMonth(task.lastNoticeAt)}`;
  }
  return task.isMilestone ? null : <span className={`${ui.chip} ${ui.chipGrey}`}>Not sent</span>;
}
