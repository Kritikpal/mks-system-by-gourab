"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useState } from "react";
import { PlanBar } from "@/components/common/plan-bar";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { Input } from "@/components/ui/input";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { ROUTES } from "@/config/routes";
import { ReportFilters, ReportFooter, ReportHeading, usePages } from "@/features/reports/report-parts";
import { queryKeys, reportsApi } from "@/lib/api/endpoints";
import type { DelayedReportRow, Project, ReportFilter } from "@/lib/api/types";
import { downloadCsv } from "@/lib/csv";
import { formatDate, plural } from "@/lib/format";
import { ui } from "@/styles/classes";

const COLUMNS = 7;
/** At or past this many days late a delay reads as serious. */
const SERIOUS_DAYS = 7;

function headline(rows: DelayedReportRow[]): string {
  if (rows.length === 0) return "No task is past its finish date.";
  const projects = new Set(rows.map((row) => row.projectId)).size;
  const longest = Math.max(...rows.map((row) => row.delayDays));
  return `delayed ${rows.length === 1 ? "task" : "tasks"} in ${plural(projects, "project")}. The longest has been late for ${plural(longest, "day")}.`;
}

type Props = {
  projects: Project[];
  filter: ReportFilter;
  onFilter: (filter: ReportFilter) => void;
};

export function DelayedReport({ projects, filter, onFilter }: Props) {
  const report = useQuery({ queryKey: queryKeys.report("delayed", filter), queryFn: () => reportsApi.delayed(filter) });
  const [text, setText] = useState("");
  const all = report.data ?? [];
  const needle = text.trim().toLowerCase();
  const rows = all.filter((row) =>
    [row.name, row.projectTitle, row.vendor].some((value) => value?.toLowerCase().includes(needle)),
  );
  const pages = usePages(rows, JSON.stringify([filter, needle]));

  function exportRows() {
    downloadCsv("delayed-tasks.csv", [
      ["WBS", "Task", "Project", "Vendor", "Planned finish", "Delay (days)", "Progress %"],
      ...rows.map((r) => [r.wbs, r.name, r.projectTitle, r.vendor, formatDate(r.finish), r.delayDays, r.percent]),
    ]);
  }

  return (
    <>
      <ReportFilters filter={filter} onChange={onFilter} projects={projects} onExport={exportRows} />
      <section className={ui.panel} aria-label="Delayed tasks">
        <ReportHeading
          title="Delayed tasks"
          description="Every task past its finish date and not completed, across all projects."
          figure={report.data && all.length > 0 ? String(all.length) : undefined}
          sentence={headline(all)}
        >
          {report.data && all.length === 0 ? <p className={ui.reportHeadline}>{headline(all)}</p> : null}
        </ReportHeading>
        <div className={ui.reportTools}>
          <Input
            type="search"
            className={`${ui.reportSearch} ${ui.printHidden}`}
            aria-label="Filter delayed tasks"
            placeholder="Filter by task, project or vendor"
            value={text}
            onChange={(event) => setText(event.target.value)}
          />
          <span className={ui.noteText}>Sorted by delay, longest first</span>
        </div>
        <Table className={ui.reportTableWide}>
          <TableHeader>
            <TableRow>
              <TableHead>WBS</TableHead>
              <TableHead>Task</TableHead>
              <TableHead>Project</TableHead>
              <TableHead>Vendor</TableHead>
              <TableHead>Planned finish</TableHead>
              <TableHead className={ui.numeric}>Delay</TableHead>
              <TableHead className={ui.reportProgress}>Progress</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {report.isPending ? <LoadingRows columns={COLUMNS} /> : null}
            {report.error ? <ErrorRow columns={COLUMNS} error={report.error} /> : null}
            {report.data && rows.length === 0 ? (
              <EmptyRow columns={COLUMNS} message="No delayed task matches these filters." />
            ) : null}
            {pages.shown.map((row) => (
              <TableRow key={row.taskId}>
                <TableCell className={ui.muted}>{row.wbs}</TableCell>
                <TableCell>
                  <Link href={ROUTES.projectTask(row.projectId, row.taskId)} className={ui.link}>
                    {row.name}
                  </Link>
                </TableCell>
                <TableCell>
                  <Link href={ROUTES.project(row.projectId)} className={ui.link}>
                    {row.projectTitle}
                  </Link>
                </TableCell>
                <TableCell className={row.vendor ? undefined : ui.muted}>{row.vendor ?? "Unassigned"}</TableCell>
                <TableCell className={ui.noWrap}>{formatDate(row.finish)}</TableCell>
                <TableCell className={`${row.delayDays >= SERIOUS_DAYS ? ui.badNumber : ui.warnNumber} ${ui.noWrap}`}>
                  {plural(row.delayDays, "day")}
                </TableCell>
                <TableCell>
                  <div className={ui.planCell}>
                    <PlanBar percent={row.percent} />
                    <span className={ui.planText}>{row.percent}%</span>
                  </div>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
        <ReportFooter
          pages={pages}
          note="A task is delayed when its finish date has passed and it is under 100% done."
        />
      </section>
    </>
  );
}
