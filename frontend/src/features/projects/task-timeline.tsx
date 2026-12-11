"use client";

import { useQuery } from "@tanstack/react-query";
import { ChevronDown, ChevronRight } from "lucide-react";
import { useEffect, useMemo, useRef, useState } from "react";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { Task } from "@/lib/api/types";
import { errorMessage, formatDate } from "@/lib/format";
import { buildTaskTree } from "@/lib/task-tree";
import { ui } from "@/styles/classes";

const DAY_PX = 4;
const TODAY_LEAD_PX = 160; // space left of "today" when the view first opens
const MIN_BAR_PX = 6;
const MS_PER_DAY = 86_400_000;

/** Whole days since 1970 for the date part of an ISO date-time, or null when there is none. */
function dayOf(value: string | null): number | null {
  const ms = value ? Date.parse(value.slice(0, 10)) : Number.NaN;
  return Number.isNaN(ms) ? null : Math.floor(ms / MS_PER_DAY);
}

/** First day of the month containing `day`, moved by `months`. */
function monthStart(day: number, months = 0): number {
  const date = new Date(day * MS_PER_DAY);
  return Date.UTC(date.getUTCFullYear(), date.getUTCMonth() + months, 1) / MS_PER_DAY;
}

interface Month {
  label: string;
  left: number;
  width: number;
}

interface Range {
  first: number;
  months: Month[];
  widthPx: number;
}

function buildRange(tasks: Task[]): Range | null {
  const days = tasks.flatMap((task) => [dayOf(task.start), dayOf(task.finish)]).filter((day) => day !== null);
  if (days.length === 0) {
    return null;
  }
  const first = monthStart(Math.min(...days));
  const end = monthStart(Math.max(...days), 1);
  const months: Month[] = [];
  for (let start = first; start < end; start = monthStart(start, 1)) {
    const next = monthStart(start, 1);
    months.push({
      label: new Date(start * MS_PER_DAY).toLocaleDateString("en", { month: "short", year: "numeric", timeZone: "UTC" }),
      left: (start - first) * DAY_PX,
      width: (next - start) * DAY_PX,
    });
  }
  return { first, months, widthPx: (end - first) * DAY_PX };
}

function Bar({ task, first }: { task: Task; first: number }) {
  const start = dayOf(task.start);
  const finish = dayOf(task.finish) ?? start;
  if (start === null || finish === null) {
    return null;
  }
  const left = (start - first) * DAY_PX;
  const width = Math.max((finish - start + 1) * DAY_PX, MIN_BAR_PX);
  const percent = Math.min(Math.max(task.percentComplete, 0), 100);
  const label = `${task.name} · ${formatDate(task.start)} to ${formatDate(task.finish)} · ${Math.round(percent)}%`;

  if (task.isMilestone) {
    return <span title={label} className={ui.timelineMilestone} style={{ left }} />;
  }
  if (task.isSummary) {
    return <span title={label} className={ui.timelineSummary} style={{ left, width }} />;
  }
  return (
    <span title={label} className={ui.timelineBar} style={{ left, width }}>
      <span className={ui.timelineFill} style={{ width: `${percent}%` }} />
    </span>
  );
}

/** Gantt-style view of a project's tasks: one bar per task from start to finish, filled to its progress. */
export function TaskTimeline({ projectId }: { projectId: number }) {
  const tasks = useQuery({ queryKey: queryKeys.tasks(projectId), queryFn: () => projectsApi.tasks(projectId) });
  const [collapsed, setCollapsed] = useState<ReadonlySet<number>>(new Set());
  const tree = useMemo(() => buildTaskTree(tasks.data ?? [], collapsed), [tasks.data, collapsed]);
  const range = useMemo(() => buildRange(tasks.data ?? []), [tasks.data]);
  const today = dayOf(new Date().toISOString());
  const scroller = useRef<HTMLDivElement>(null);

  // Open on "today" instead of the schedule's first month, which can be years earlier.
  useEffect(() => {
    if (range && today !== null && today >= range.first && scroller.current) {
      scroller.current.scrollLeft = Math.max(0, (today - range.first) * DAY_PX - TODAY_LEAD_PX);
    }
  }, [range]); // eslint-disable-line react-hooks/exhaustive-deps -- only when the schedule changes, not every day tick

  function toggle(id: number) {
    setCollapsed((current) => {
      const next = new Set(current);
      if (!next.delete(id)) {
        next.add(id);
      }
      return next;
    });
  }

  if (tasks.isPending) {
    return <Skeleton className={ui.skeletonBlock} />;
  }
  if (tasks.isError) {
    return <p className={ui.errorText}>{errorMessage(tasks.error)}</p>;
  }
  if (!range) {
    return <p className={ui.timelineEmpty}>No scheduled tasks yet. Import a schedule from the Imports tab.</p>;
  }

  const todayPx = today !== null && today >= range.first ? (today - range.first) * DAY_PX : null;
  return (
    <div ref={scroller} className={ui.timelineScroll}>
      <div className="relative" style={{ width: `calc(var(--spacing-timeline-label) + ${range.widthPx}px)` }}>
        <div className={ui.timelineHeaderRow}>
          <div className={ui.timelineCorner}>Task</div>
          <div className="relative" style={{ width: range.widthPx }}>
            {range.months.map((month) => (
              <span key={month.left} className={ui.timelineMonth} style={{ left: month.left, width: month.width }}>
                {month.label}
              </span>
            ))}
          </div>
        </div>
        {tree.visible.map((task) => {
          const isParent = tree.parents.has(task.id);
          const isCollapsed = collapsed.has(task.id);
          return (
            <div key={task.id} className={ui.timelineRow}>
              <div
                className={ui.timelineLabel}
                style={{ paddingInlineStart: `calc(var(--spacing-indent) * ${task.outlineLevel - 1})` }}
              >
                {isParent ? (
                  <Button
                    variant="ghost"
                    size="icon-xs"
                    aria-label={`${isCollapsed ? "Expand" : "Collapse"} ${task.name}`}
                    aria-expanded={!isCollapsed}
                    onClick={() => toggle(task.id)}
                  >
                    {isCollapsed ? <ChevronRight className={ui.icon} /> : <ChevronDown className={ui.icon} />}
                  </Button>
                ) : (
                  <span className={ui.treeSpacer} />
                )}
                <span className={ui.timelineWbs}>{task.wbs}</span>
                <span className={task.isSummary ? ui.timelineNameStrong : ui.timelineName}>{task.name}</span>
              </div>
              <div className="relative" style={{ width: range.widthPx }}>
                <Bar task={task} first={range.first} />
              </div>
            </div>
          );
        })}
        {todayPx === null ? null : (
          <span
            aria-hidden
            className={ui.timelineToday}
            style={{ left: `calc(var(--spacing-timeline-label) + ${todayPx}px)` }}
          />
        )}
      </div>
    </div>
  );
}
