"use client";

import Link from "next/link";
import { useState } from "react";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { Input } from "@/components/ui/input";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { ROUTES } from "@/config/routes";
import { ReportFilters, ReportFooter, ReportHeading, usePages } from "@/features/reports/report-parts";
import type { Project, ReportFilter } from "@/lib/api/types";
import { downloadCsv } from "@/lib/csv";
import { formatDate, plural } from "@/lib/format";
import { ui } from "@/styles/classes";

const COLUMNS = 5;
/** A gap this many points behind plan, or more, reads as serious. */
const SERIOUS_GAP = -10;

function gapColor(gap: number): string {
  if (gap <= SERIOUS_GAP) return ui.badNumber;
  return gap < 0 ? ui.warnNumber : ui.goodNumber;
}

/** A project counts when its schedule touches the period; one with a missing date always does. */
function inPeriod(project: Project, filter: ReportFilter): boolean {
  const startsInTime = !filter.to || !project.startDate || project.startDate.slice(0, 10) <= filter.to;
  const endsInTime = !filter.from || !project.finishDate || project.finishDate.slice(0, 10) >= filter.from;
  return startsInTime && endsInTime;
}

function gapText(gap: number): string {
  const sign = gap > 0 ? "+" : "";
  return `${sign}${gap} ${Math.abs(gap) === 1 ? "pt" : "pts"}`;
}

type Props = {
  projects: { data?: Project[]; isPending: boolean; error: Error | null };
  filter: ReportFilter;
  onFilter: (filter: ReportFilter) => void;
};

export function PlannedReport({ projects, filter, onFilter }: Props) {
  const [text, setText] = useState("");
  const all = projects.data ?? [];
  const inScope = all
    .filter((project) => !filter.projectId || String(project.id) === filter.projectId)
    .filter((project) => inPeriod(project, filter));
  const needle = text.trim().toLowerCase();
  const rows = inScope
    .filter((project) => project.title.toLowerCase().includes(needle))
    .sort((a, b) => a.percent - a.plannedPercent - (b.percent - b.plannedPercent));
  const pages = usePages(rows, JSON.stringify([filter, needle]));
  const behind = inScope.filter((project) => project.percent < project.plannedPercent).length;

  function exportRows() {
    downloadCsv("planned-vs-actual.csv", [
      ["Project", "Planned to date %", "Actual %", "Gap (points)", "Planned finish"],
      ...rows.map((p) => [p.title, p.plannedPercent, p.percent, p.percent - p.plannedPercent, formatDate(p.finishDate)]),
    ]);
  }

  return (
    <>
      <ReportFilters filter={filter} onChange={onFilter} projects={all} onExport={exportRows} />
      <section className={ui.panel} aria-label="Planned vs actual">
        <ReportHeading
          title="Planned vs actual"
          description="Percent complete today against the percent the schedule expected by today."
          figure={projects.data ? `${behind} of ${inScope.length}` : undefined}
          sentence={`${inScope.length === 1 ? "project is" : "projects are"} behind plan.`}
        />
        <div className={ui.reportTools}>
          <Input
            type="search"
            className={`${ui.reportSearch} ${ui.printHidden}`}
            aria-label="Filter projects"
            placeholder="Filter by project"
            value={text}
            onChange={(event) => setText(event.target.value)}
          />
          <span className={ui.noteText}>Sorted by gap, furthest behind first</span>
        </div>
        <Table className={ui.reportTable}>
          <TableHeader>
            <TableRow>
              <TableHead>Project</TableHead>
              <TableHead className={ui.numeric}>Planned to date</TableHead>
              <TableHead className={ui.numeric}>Actual</TableHead>
              <TableHead className={ui.numeric}>Gap</TableHead>
              <TableHead className={ui.numeric}>Planned finish</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {projects.isPending ? <LoadingRows columns={COLUMNS} /> : null}
            {projects.error ? <ErrorRow columns={COLUMNS} error={projects.error} /> : null}
            {projects.data && rows.length === 0 ? (
              <EmptyRow columns={COLUMNS} message="No project matches these filters." />
            ) : null}
            {pages.shown.map((project) => {
              const gap = project.percent - project.plannedPercent;
              return (
                <TableRow key={project.id}>
                  <TableCell>
                    <Link href={ROUTES.project(project.id)} className={ui.link}>
                      {project.title}
                    </Link>
                  </TableCell>
                  <TableCell className={ui.numeric}>{project.plannedPercent}%</TableCell>
                  <TableCell className={ui.numericStrong}>{project.percent}%</TableCell>
                  <TableCell className={`${gapColor(gap)} ${ui.noWrap}`}>{gapText(gap)}</TableCell>
                  <TableCell className={`${ui.numeric} ${ui.noWrap}`}>{formatDate(project.finishDate)}</TableCell>
                </TableRow>
              );
            })}
          </TableBody>
        </Table>
        <ReportFooter pages={pages} note="Gap is actual minus planned, in percentage points." />
      </section>
      <p className={ui.srOnly}>{plural(rows.length, "project")} listed.</p>
    </>
  );
}
