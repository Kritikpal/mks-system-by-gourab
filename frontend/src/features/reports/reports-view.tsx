"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useState } from "react";
import { PageHeader } from "@/components/layout/page-header";
import { ROUTES } from "@/config/routes";
import { DelayedReport } from "@/features/reports/delayed-report";
import { PlannedReport } from "@/features/reports/planned-report";
import { VendorReport } from "@/features/reports/vendor-report";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { ReportFilter } from "@/lib/api/types";
import { ui } from "@/styles/classes";

const REPORTS = [
  { value: "planned", label: "Planned vs actual" },
  { value: "delayed", label: "Delayed tasks" },
  { value: "vendors", label: "Vendor performance" },
] as const;

/** Picks a report from ?report=, then lets the admin narrow it by project and period. */
export function ReportsView() {
  const requested = useSearchParams().get("report");
  const current = REPORTS.find((report) => report.value === requested)?.value ?? "planned";
  const projects = useQuery({ queryKey: queryKeys.projects, queryFn: projectsApi.list });
  // Shared by all three reports, so switching keeps the chosen project and period.
  const [filter, setFilter] = useState<ReportFilter>({ projectId: "", from: "", to: "" });
  const list = projects.data ?? [];

  return (
    <div className={ui.page}>
      <PageHeader title="Reports" description="Figures across projects. Pick a report, then narrow it by project and period." />
      <nav aria-label="Reports" className={ui.pageTabs}>
        {REPORTS.map((report) => (
          <Link
            key={report.value}
            href={`${ROUTES.reports}?report=${report.value}`}
            scroll={false}
            className={ui.accountTab}
            aria-current={report.value === current ? "page" : undefined}
          >
            {report.label}
          </Link>
        ))}
      </nav>
      {current === "planned" ? <PlannedReport projects={projects} filter={filter} onFilter={setFilter} /> : null}
      {current === "delayed" ? <DelayedReport projects={list} filter={filter} onFilter={setFilter} /> : null}
      {current === "vendors" ? <VendorReport projects={list} filter={filter} onFilter={setFilter} /> : null}
    </div>
  );
}
