"use client";

import { useMutation } from "@tanstack/react-query";
import { Download, Loader2 } from "lucide-react";
import Link from "next/link";
import { useState, type ReactNode } from "react";
import { PlanBar } from "@/components/common/plan-bar";
import { Button } from "@/components/ui/button";
import { ROUTES } from "@/config/routes";
import { apiDownload } from "@/lib/api/client";
import type { ChatBlock, ChatDownload, ProgressStatus, Project, ProjectHealth, TaskStatus } from "@/lib/api/types";
import { errorMessage, formatDate, plural } from "@/lib/format";
import { labelOf, TASK_STATUSES } from "@/lib/labels";
import { ui } from "@/styles/classes";

/** Rows shown before "Show all". */
const VISIBLE_ROWS = 6;
/** On-time share from which a vendor reads as good, and from which as a warning. */
const ON_TIME_GOOD = 80;
const ON_TIME_WARN = 50;

type Row = { key: string | number; href: string; name: string; chips: ReactNode; meta: string; extra?: ReactNode };

const HEALTH: Record<ProjectHealth, { label: string; color: string }> = {
  DELAYED: { label: "Delayed", color: ui.chipRed },
  AT_RISK: { label: "At risk", color: ui.chipAmber },
  ON_TRACK: { label: "On track", color: ui.chipGreen },
  NOT_STARTED: { label: "Not started", color: ui.chipGrey },
  COMPLETED: { label: "Completed", color: ui.chipGreen },
};

const TASK_COLOR: Record<TaskStatus, string> = {
  NOT_STARTED: ui.chipGrey,
  IN_PROGRESS: ui.chipBlue,
  COMPLETED: ui.chipGreen,
  BLOCKED: ui.chipRed,
};

const REPORT: Record<ProgressStatus, { label: string; color: string }> = {
  PENDING: { label: "Awaiting approval", color: ui.chipAmber },
  APPROVED: { label: "Approved", color: ui.chipGreen },
  REJECTED: { label: "Rejected", color: ui.chipRed },
};

function Chip({ color, children }: { color: string; children: ReactNode }) {
  return <span className={`${ui.chip} ${color}`}>{children}</span>;
}

function Bar({ percent, planned, text }: { percent: number; planned?: number; text: string }) {
  return (
    <div className={ui.chatBar}>
      <PlanBar percent={percent} planned={planned} />
      <span>{text}</span>
    </div>
  );
}

/** Joins the parts that have a value: "Hirakud · Acme · 03 Jun 2026". */
function meta(...parts: (string | null | false)[]): string {
  return parts.filter(Boolean).join(" · ");
}

function projectRow(project: Project): Row {
  return {
    key: project.id,
    href: ROUTES.project(project.id),
    name: project.title,
    chips: <Chip color={HEALTH[project.health].color}>{HEALTH[project.health].label}</Chip>,
    meta: meta(
      `${plural(project.delayedCount, "task")} late`,
      `${project.pendingCount} awaiting approval`,
      project.engineerName,
      project.finishDate && `finish ${formatDate(project.finishDate)}`,
    ),
    extra: (
      <Bar
        percent={project.percent}
        planned={project.plannedPercent}
        text={`${project.percent}% done · ${project.plannedPercent}% planned`}
      />
    ),
  };
}

function onTimeColor(percent: number | null): string {
  if (percent === null) {
    return ui.chipGrey;
  }
  return percent >= ON_TIME_GOOD ? ui.chipGreen : percent >= ON_TIME_WARN ? ui.chipAmber : ui.chipRed;
}

/** A file the assistant offers. It is built and fetched with the admin's sign-in only when the button is pressed. */
function DownloadCard({ file }: { file: ChatDownload }) {
  const download = useMutation({ mutationFn: () => apiDownload(file.url, file.fileName) });
  return (
    <section className={ui.chatCard} aria-label={file.label}>
      <div className={ui.chatDownload}>
        <span>
          <span className={ui.chatRowName}>{file.label}</span>
          <span className={ui.chatRowMeta}>{file.detail}</span>
        </span>
        <Button type="button" variant="outline" size="sm" disabled={download.isPending} onClick={() => download.mutate()}>
          {download.isPending ? <Loader2 className={ui.iconSpin} /> : <Download className={ui.icon} />}
          Download
        </Button>
      </div>
      {download.isError ? <p className={`${ui.errorText} px-3 pb-2`}>{errorMessage(download.error)}</p> : null}
    </section>
  );
}

/** The card title and one row per record of a block. */
function toCard(block: Exclude<ChatBlock, { type: "download" }>): { title: string; rows: Row[] } {
  switch (block.type) {
    case "project":
      return { title: "Project", rows: [projectRow(block.data)] };
    case "projects":
      return { title: "Projects", rows: block.data.map(projectRow) };
    case "tasks":
      return {
        title: "Tasks",
        rows: block.data.map((task) => ({
          key: task.id,
          href: ROUTES.projectTask(task.projectId, task.id),
          name: `${task.wbs} ${task.name}`,
          chips: <Chip color={TASK_COLOR[task.status]}>{labelOf(TASK_STATUSES, task.status)}</Chip>,
          meta: meta(task.projectTitle, task.vendorName, `${formatDate(task.start)} to ${formatDate(task.finish)}`),
          extra: <Bar percent={task.percentComplete} text={`${Math.round(task.percentComplete)}% done`} />,
        })),
      };
    case "delayedTasks":
      return {
        title: "Delayed tasks",
        rows: block.data.map((task) => ({
          key: task.id,
          href: ROUTES.projectTask(task.projectId, task.id),
          name: `${task.wbs} ${task.name}`,
          chips: <Chip color={ui.chipRed}>{plural(task.daysLate, "day")} late</Chip>,
          meta: meta(
            task.vendor ?? "No vendor",
            `due ${formatDate(task.finish)}`,
            `${Math.round(task.percentComplete)}% done`,
            task.pendingRequest && "request pending",
          ),
        })),
      };
    case "pending":
      return {
        title: "Awaiting approval",
        rows: block.data.map((entry) => ({
          key: entry.id,
          href: ROUTES.project(entry.projectId, "approvals"),
          name: `${entry.wbs} ${entry.taskName}`,
          chips: <Chip color={ui.chipAmber}>{Math.round(entry.percentComplete)}% reported</Chip>,
          meta: meta(entry.projectTitle, entry.updatedBy, `received ${formatDate(entry.receivedAt)}`),
        })),
      };
    case "reports":
      return {
        title: "Progress reports",
        rows: block.data.map((report, index) => ({
          key: index,
          href: ROUTES.projectTask(report.projectId, report.taskId),
          name: `${report.wbs} ${report.taskName}`,
          chips: <Chip color={REPORT[report.status].color}>{REPORT[report.status].label}</Chip>,
          meta: meta(
            formatDate(report.receivedAt),
            report.vendor,
            report.projectTitle,
            `${Math.round(report.percentComplete)}% reported`,
          ),
          extra: (
            <>
              {report.remark ? <p className={ui.chatRowQuote}>Vendor: {report.remark}</p> : null}
              {report.reviewRemark ? <p className={ui.chatRowQuote}>Engineer: {report.reviewRemark}</p> : null}
            </>
          ),
        })),
      };
    case "vendors":
      return {
        title: "Vendor performance",
        rows: block.data.map((vendor) => ({
          key: vendor.id,
          href: ROUTES.vendors,
          name: vendor.name,
          chips: (
            <Chip color={onTimeColor(vendor.onTimePercent)}>
              {vendor.onTimePercent === null ? "No reports due" : `${vendor.onTimePercent}% on time`}
            </Chip>
          ),
          meta: meta(
            plural(vendor.tasks, "task"),
            `${vendor.delayed} late`,
            `${plural(vendor.sent, "report")} sent`,
            `${vendor.rejected} rejected`,
          ),
        })),
      };
  }
}

/** One lookup of the assistant, drawn as a card of rows that each open their screen. */
export function ChatBlockCard({ block, onNavigate }: { block: ChatBlock; onNavigate: () => void }) {
  return block.type === "download" ? <DownloadCard file={block.data} /> : <RowsCard block={block} onNavigate={onNavigate} />;
}

function RowsCard({ block, onNavigate }: { block: Exclude<ChatBlock, { type: "download" }>; onNavigate: () => void }) {
  const [isExpanded, setIsExpanded] = useState(false);
  const { title, rows } = toCard(block);
  const visible = isExpanded ? rows : rows.slice(0, VISIBLE_ROWS);
  return (
    <section className={ui.chatCard} aria-label={title}>
      <h3 className={ui.chatCardTitle}>
        {title}
        {rows.length > 1 ? ` (${rows.length})` : ""}
      </h3>
      {visible.map((row) => (
        <Link key={row.key} href={row.href} onClick={onNavigate} className={ui.chatRow}>
          <span className={ui.chatRowHead}>
            <span className={ui.chatRowName}>{row.name}</span>
            {row.chips}
          </span>
          <span className={ui.chatRowMeta}>{row.meta}</span>
          {row.extra}
        </Link>
      ))}
      {rows.length > VISIBLE_ROWS ? (
        <button type="button" className={ui.chatMore} onClick={() => setIsExpanded(!isExpanded)}>
          {isExpanded ? "Show fewer" : `Show all ${rows.length}`}
        </button>
      ) : null}
    </section>
  );
}
