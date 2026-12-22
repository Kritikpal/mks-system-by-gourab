"use client";

import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { Button } from "@/components/ui/button";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { onTimeColor } from "@/features/projects/project-team";
import { ReportFilters, ReportHeading } from "@/features/reports/report-parts";
import { queryKeys, reportsApi } from "@/lib/api/endpoints";
import type { Project, ReportFilter, VendorReportRow } from "@/lib/api/types";
import { downloadCsv } from "@/lib/csv";
import { ui } from "@/styles/classes";

const COLUMNS = 6;
/** Chart geometry, in viewBox units: the plot starts at LEFT and runs from TOP (100%) down to BASE (0%). */
const LEFT = 60;
/** Room per vendor; past about eight vendors the chart grows wider and scrolls sideways. */
const GROUP = 102.5;
const MIN_WIDTH = 900;
const TOP = 30;
const BASE = 290;
const BAR = 28;
const GAP = 2;
const TICKS = [0, 25, 50, 75, 100];

const SERIES = [
  { key: "onTime", label: "reports sent on time", fill: ui.barOnTime },
  { key: "delayed", label: "tasks delayed", fill: ui.barDelayed },
  { key: "rejected", label: "requests rejected", fill: ui.barRejected },
] as const;

function share(part: number, whole: number): number {
  return whole > 0 ? Math.round((100 * part) / whole) : 0;
}

/** The three bars of one vendor, as percents; on time is null when no report had a due date. */
function measures(row: VendorReportRow) {
  return { onTime: row.onTimePercent, delayed: share(row.delayed, row.tasks), rejected: share(row.rejected, row.sent) };
}

/** Splits a name over two lines at the space nearest its middle. */
function nameLines(name: string): string[] {
  const words = name.split(" ");
  if (words.length < 2) return [name];
  const cut = Math.ceil(words.length / 2);
  return [words.slice(0, cut).join(" "), words.slice(cut).join(" ")];
}

function y(percent: number): number {
  return BASE - ((BASE - TOP) * percent) / 100;
}

function VendorChart({ rows }: { rows: VendorReportRow[] }) {
  const width = Math.max(MIN_WIDTH, LEFT + 20 + rows.length * GROUP);
  const right = width - 20;
  const step = (right - LEFT) / rows.length;
  const summary = rows
    .filter((row) => row.onTimePercent !== null)
    .map((row) => `${row.name} ${row.onTimePercent} percent on time`)
    .join(", ");
  return (
    <svg
      viewBox={`0 0 ${width} 350`}
      style={{ minWidth: width }}
      className={ui.chartSvg}
      role="img"
      aria-label={`Grouped bar chart for ${rows.length} vendors: percent of reports on time, tasks delayed and requests rejected. ${summary}.`}
    >
      {TICKS.map((tick) => (
        <g key={tick}>
          <line x1={LEFT} x2={right} y1={y(tick)} y2={y(tick)} className={tick === 0 ? ui.chartBase : ui.chartGrid} />
          <text x={LEFT - 10} y={y(tick) + 4} textAnchor="end">
            {tick}%
          </text>
        </g>
      ))}
      {rows.map((row, index) => {
        const center = LEFT + step * (index + 0.5);
        const values = measures(row);
        return (
          <g key={row.id}>
            {SERIES.map((series, s) => {
              const value = values[series.key];
              const x = center - BAR * 1.5 - GAP + s * (BAR + GAP);
              if (value === null) return null;
              return (
                <g key={series.key}>
                  <rect x={x} y={y(value)} width={BAR} height={BASE - y(value)} rx={3} className={series.fill}>
                    <title>{`${row.name}: ${value}% ${series.label}`}</title>
                  </rect>
                  <text x={x + BAR / 2} y={y(value) - 5} textAnchor="middle" className={ui.chartName}>
                    {value}%
                  </text>
                </g>
              );
            })}
            {nameLines(row.name).map((line, l) => (
              <text key={l} x={center} y={310 + l * 16} textAnchor="middle" className={ui.chartName}>
                {line}
              </text>
            ))}
          </g>
        );
      })}
    </svg>
  );
}

function headline(rows: VendorReportRow[]): { figure?: string; sentence: string } {
  const rated = rows.filter((row) => row.onTimePercent !== null);
  if (rated.length === 0) return { sentence: "No report with a due date was received in this period." };
  const lowest = rated[0]; // the server sorts lowest on-time rate first
  const others = rated.slice(1);
  const floor = Math.min(...others.map((row) => row.onTimePercent ?? 100));
  const rest = others.length === 0 ? "" : ` The other ${others.length === 1 ? "vendor is" : `${others.length} vendors are`} at ${floor}% or above.`;
  return { figure: `${lowest.onTimePercent}%`, sentence: `is the lowest on-time rate, for ${lowest.name}.${rest}` };
}

type Props = {
  projects: Project[];
  filter: ReportFilter;
  onFilter: (filter: ReportFilter) => void;
};

export function VendorReport({ projects, filter, onFilter }: Props) {
  const report = useQuery({ queryKey: queryKeys.report("vendors", filter), queryFn: () => reportsApi.vendors(filter) });
  const [showData, setShowData] = useState(false);
  const rows = report.data ?? [];
  const top = headline(rows);

  function exportRows() {
    downloadCsv("vendor-performance.csv", [
      ["Vendor", "Tasks", "Delayed", "On time %", "Requests sent", "Rejected"],
      ...rows.map((r) => [r.name, r.tasks, r.delayed, r.onTimePercent, r.sent, r.rejected]),
    ]);
  }

  return (
    <>
      <ReportFilters filter={filter} onChange={onFilter} projects={projects} onExport={exportRows} />
      <section className={ui.panel} aria-label="Vendor performance">
        <ReportHeading
          title="Vendor performance"
          description="Three measures per vendor, each as a percent: reports sent on time, tasks delayed, and progress requests rejected."
          figure={report.data ? top.figure : undefined}
          sentence={top.sentence}
        >
          {report.data && !top.figure ? <p className={ui.reportHeadline}>{top.sentence}</p> : null}
          <div className={ui.reportLegend}>
            <span className={ui.legendItem}>
              <span className={ui.keyOnTime} />
              On time
            </span>
            <span className={ui.legendItem}>
              <span className={ui.keyDelayed} />
              Delayed
            </span>
            <span className={ui.legendItem}>
              <span className={ui.keyRejected} />
              Rejected
            </span>
          </div>
        </ReportHeading>
        {rows.length > 0 ? (
          <div className={ui.reportChart}>
            <VendorChart rows={rows} />
          </div>
        ) : null}
        <Button
          variant="outline"
          className={`${ui.dataToggle} ${ui.printHidden}`}
          aria-expanded={showData}
          onClick={() => setShowData(!showData)}
        >
          {showData ? "Hide data" : "Show data"}
        </Button>
        {showData || rows.length === 0 ? (
          <>
            <Table className={ui.reportTable}>
              <TableHeader>
                <TableRow>
                  <TableHead>Vendor</TableHead>
                  <TableHead className={ui.numeric}>Tasks</TableHead>
                  <TableHead className={ui.numeric}>Delayed</TableHead>
                  <TableHead className={ui.numeric}>On time</TableHead>
                  <TableHead className={ui.numeric}>Requests sent</TableHead>
                  <TableHead className={ui.numeric}>Rejected</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {report.isPending ? <LoadingRows columns={COLUMNS} /> : null}
                {report.error ? <ErrorRow columns={COLUMNS} error={report.error} /> : null}
                {report.data && rows.length === 0 ? (
                  <EmptyRow columns={COLUMNS} message="No vendor has a task in this period." />
                ) : null}
                {rows.map((row) => (
                  <TableRow key={row.id}>
                    <TableCell className={ui.strong}>{row.name}</TableCell>
                    <TableCell className={ui.numeric}>{row.tasks}</TableCell>
                    <TableCell className={row.delayed > 0 ? ui.badNumber : ui.numeric}>{row.delayed}</TableCell>
                    <TableCell className={row.onTimePercent === null ? ui.numeric : onTimeColor(row.onTimePercent)}>
                      {row.onTimePercent === null ? "No reports" : `${row.onTimePercent}%`}
                    </TableCell>
                    <TableCell className={ui.numeric}>{row.sent}</TableCell>
                    <TableCell className={ui.numeric}>{row.rejected}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
            <p className={ui.tableNote}>Vendors with no tasks in the period are left out.</p>
          </>
        ) : null}
      </section>
    </>
  );
}
