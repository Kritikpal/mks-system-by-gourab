"use client";

import { useState, type ReactNode } from "react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import type { Project, ReportFilter } from "@/lib/api/types";
import { ui } from "@/styles/classes";

const PAGE_SIZE = 10;

type FiltersProps = {
  filter: ReportFilter;
  onChange: (filter: ReportFilter) => void;
  projects: Project[];
  onExport: () => void;
};

/** The bar above every report: which project, which period, and the export and print buttons. */
export function ReportFilters({ filter, onChange, projects, onExport }: FiltersProps) {
  return (
    <div className={`${ui.reportBar} ${ui.printHidden}`}>
      <div className={ui.reportBarFields}>
        <label className={ui.reportField}>
          <span className={ui.reportLabel}>Project</span>
          <select
            className={`${ui.nativeSelect} ${ui.reportProject}`}
            value={filter.projectId}
            onChange={(event) => onChange({ ...filter, projectId: event.target.value })}
          >
            <option value="">All projects ({projects.length})</option>
            {projects.map((project) => (
              <option key={project.id} value={project.id}>
                {project.title}
              </option>
            ))}
          </select>
        </label>
        <span className={ui.reportField}>
          <span className={ui.reportLabel}>Period</span>
          <Input
            type="date"
            className={ui.reportDate}
            aria-label="Period from"
            value={filter.from}
            max={filter.to || undefined}
            onChange={(event) => onChange({ ...filter, from: event.target.value })}
          />
          <span className={ui.muted}>to</span>
          <Input
            type="date"
            className={ui.reportDate}
            aria-label="Period to"
            value={filter.to}
            min={filter.from || undefined}
            onChange={(event) => onChange({ ...filter, to: event.target.value })}
          />
        </span>
      </div>
      <div className={ui.tools}>
        <Button variant="outline" onClick={onExport}>
          Export to Excel
        </Button>
        <Button variant="outline" onClick={() => window.print()}>
          Print or PDF
        </Button>
      </div>
    </div>
  );
}

type HeadingProps = {
  title: string;
  description: string;
  /** The big figure, then the sentence that explains it. */
  figure?: string;
  sentence?: string;
  children?: ReactNode;
};

export function ReportHeading({ title, description, figure, sentence, children }: HeadingProps) {
  return (
    <div className={ui.reportHeading}>
      <h2 className={ui.sectionTitle}>{title}</h2>
      <p className={ui.pageSubtitle}>{description}</p>
      {figure ? (
        <p className={ui.reportHeadline}>
          <span className={ui.reportFigure}>{figure}</span> <span className={ui.muted}>{sentence}</span>
        </p>
      ) : null}
      {children}
    </div>
  );
}

/** Ten rows at a time. Starts again from the first page whenever `resetKey` changes. */
export function usePages<T>(rows: T[], resetKey: string) {
  const [state, setState] = useState({ page: 0, key: resetKey });
  if (state.key !== resetKey) setState({ page: 0, key: resetKey }); // new filters start from page one
  const page = state.key === resetKey ? state.page : 0;
  const current = Math.min(page, Math.max(0, Math.ceil(rows.length / PAGE_SIZE) - 1));
  const from = current * PAGE_SIZE;
  return {
    shown: rows.slice(from, from + PAGE_SIZE),
    from,
    total: rows.length,
    hasPrevious: current > 0,
    hasNext: from + PAGE_SIZE < rows.length,
    go: (next: number) => setState({ page: current + next, key: resetKey }),
  };
}

type FooterProps = {
  pages: ReturnType<typeof usePages<unknown>>;
  note: string;
};

export function ReportFooter({ pages, note }: FooterProps) {
  return (
    <div className={ui.panelFooter}>
      <span className={ui.noteText}>
        {pages.total > 0 ? `Showing ${pages.from + 1} to ${pages.from + pages.shown.length} of ${pages.total}. ` : ""}
        {note}
      </span>
      <div className={`${ui.tools} ${ui.printHidden}`}>
        <Button variant="outline" size="sm" disabled={!pages.hasPrevious} onClick={() => pages.go(-1)}>
          Previous
        </Button>
        <Button variant="outline" size="sm" disabled={!pages.hasNext} onClick={() => pages.go(1)}>
          Next
        </Button>
      </div>
    </div>
  );
}
