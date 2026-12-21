"use client";

import { useQuery } from "@tanstack/react-query";
import { BellRing, ChevronDown, ChevronRight, Flag, History, Mail, Pencil } from "lucide-react";
import Link from "next/link";
import { useMemo, useState } from "react";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { SearchInput } from "@/components/common/search-input";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Progress } from "@/components/ui/progress";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { NotifyEngineerDialog } from "@/features/progress/notify-engineer-dialog";
import { PendingRequestDialog } from "@/features/projects/pending-request-dialog";
import { TaskFormDialog } from "@/features/projects/task-form-dialog";
import { ROUTES } from "@/config/routes";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { ProgressEntry, Task } from "@/lib/api/types";
import { formatDate } from "@/lib/format";
import { buildTaskTree } from "@/lib/task-tree";
import { ui } from "@/styles/classes";

const COLUMNS = 8;

type IndicatorKind = "pending" | "pending-below" | "delayed" | "completed" | "in-progress" | "none";

function getIndicator(task: Task, hasPendingBelow: boolean, nowMs: number): IndicatorKind {
  if (task.pendingRequest) {
    return "pending";
  }
  if (hasPendingBelow) {
    return "pending-below";
  }
  if (!task.isSummary) {
    if (task.percentComplete >= 100) {
      return "completed";
    }
    if (task.finish && new Date(task.finish).getTime() < nowMs) {
      return "delayed";
    }
    if (task.percentComplete > 0) {
      return "in-progress";
    }
  }
  return "none";
}

const ROW_STYLE: Record<IndicatorKind, string> = {
  pending: "bg-amber-50/75 hover:bg-amber-50 dark:bg-amber-950/25 dark:hover:bg-amber-950/40 border-l-4 border-l-amber-500",
  "pending-below": "bg-amber-50/45 hover:bg-amber-50/75 dark:bg-amber-950/15 dark:hover:bg-amber-950/30 border-l-4 border-l-amber-400",
  delayed: "bg-rose-50/70 hover:bg-rose-50 dark:bg-rose-950/25 dark:hover:bg-rose-950/40 border-l-4 border-l-rose-500",
  completed: "bg-emerald-50/65 hover:bg-emerald-50 dark:bg-emerald-950/25 dark:hover:bg-emerald-950/40 border-l-4 border-l-emerald-500",
  "in-progress": "bg-sky-50/65 hover:bg-sky-50 dark:bg-sky-950/25 dark:hover:bg-sky-950/40 border-l-4 border-l-sky-500",
  none: "",
};

/** Blank for tasks with no quantity (folders and tasks without QTY in the schedule). */
function quantity(value: number, unit: string, total = value): string {
  return total > 0 ? `${value.toLocaleString()} ${unit}`.trim() : "";
}

export function TaskTable({ projectId }: { projectId: number }) {
  const tasks = useQuery({ queryKey: queryKeys.tasks(projectId), queryFn: () => projectsApi.tasks(projectId) });
  const [search, setSearch] = useState("");
  const [collapsed, setCollapsed] = useState<ReadonlySet<number>>(new Set());
  const [editing, setEditing] = useState<Task | null>(null);
  const [viewing, setViewing] = useState<ProgressEntry | null>(null);
  const [notifying, setNotifying] = useState<ProgressEntry | null>(null);
  const tree = useMemo(() => buildTaskTree(tasks.data ?? [], collapsed), [tasks.data, collapsed]);
  const query = search.trim().toLowerCase();
  const visibleTasks = useMemo(() => {
    if (!query) return tree.visible;
    return (tasks.data ?? []).filter(
      (task) => task.wbs.toLowerCase().includes(query) || task.name.toLowerCase().includes(query),
    );
  }, [query, tasks.data, tree.visible]);
  const nowMs = Date.now();

  function toggle(id: number) {
    setCollapsed((current) => {
      const next = new Set(current);
      if (!next.delete(id)) {
        next.add(id);
      }
      return next;
    });
  }

  return (
    <>
    <div className="flex items-center justify-between gap-3 border-b px-4 py-3">
      <SearchInput
        value={search}
        onChange={setSearch}
        placeholder="Search tasks by WBS or name..."
        className="max-w-sm"
      />
      <span className={ui.mutedSmall}>
        {query
          ? `${visibleTasks.length} matching ${visibleTasks.length === 1 ? "task" : "tasks"}`
          : `${tasks.data?.length ?? 0} tasks`}
      </span>
    </div>
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>WBS</TableHead>
          <TableHead>Task</TableHead>
          <TableHead>Start</TableHead>
          <TableHead>Finish</TableHead>
          <TableHead>Qty</TableHead>
          <TableHead>Done</TableHead>
          <TableHead>Progress</TableHead>
          <TableHead className={ui.actions}>Actions</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {tasks.isPending ? <LoadingRows columns={COLUMNS} /> : null}
        {tasks.isError ? <ErrorRow columns={COLUMNS} error={tasks.error} /> : null}
        {tasks.data?.length === 0 ? (
          <EmptyRow columns={COLUMNS} message="No tasks yet. Import a schedule from the Imports tab to add them." />
        ) : query && visibleTasks.length === 0 ? (
          <EmptyRow columns={COLUMNS} message={`No tasks matching "${search.trim()}".`} />
        ) : null}
        {visibleTasks.map((task) => {
          const isParent = !query && tree.parents.has(task.id);
          const isCollapsed = collapsed.has(task.id);
          const hasPendingBelow = tree.pendingBelow.has(task.id);
          const indicator = getIndicator(task, hasPendingBelow, nowMs);
          return (
            <TableRow key={task.id} className={ROW_STYLE[indicator]}>
              <TableCell className={ui.tableCellMuted}>{task.wbs}</TableCell>
              <TableCell>
                <div className={ui.row} style={{ paddingInlineStart: `calc(var(--spacing-indent) * ${task.outlineLevel - 1})` }}>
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
                  {task.isMilestone ? <Flag className={ui.icon} /> : null}
                  <Link
                    href={ROUTES.projectTask(projectId, task.id)}
                    className={`text-left hover:underline focus-visible:outline-none focus-visible:underline ${task.isSummary ? ui.strong : ""}`}
                  >
                    {task.name}
                  </Link>
                  {(task.notifyCount ?? 0) > 0 ? (
                    <Badge
                      variant="outline"
                      className="gap-1 border-primary/40 bg-primary/5 text-primary"
                      title={`Notified ${task.notifyCount} ${task.notifyCount === 1 ? "time" : "times"}`}
                    >
                      <Mail className="size-3" />
                      Notified {task.notifyCount}×
                    </Badge>
                  ) : null}
                  {task.pendingRequest ? (
                    <button
                      type="button"
                      onClick={() => setViewing(task.pendingRequest ?? null)}
                      aria-label={`Pending progress request on ${task.name}`}
                      className="cursor-pointer"
                    >
                      <Badge className="gap-1 bg-amber-500/15 text-amber-700 hover:bg-amber-500/25 dark:text-amber-300">
                        <BellRing className="size-3" />
                        Pending approval
                      </Badge>
                    </button>
                  ) : hasPendingBelow ? (
                    <Badge
                      variant="outline"
                      className="border-amber-400/60 bg-amber-500/10 text-amber-700 dark:text-amber-300"
                      title="A task under this one has a progress request waiting for an engineer"
                    >
                      Pending review
                    </Badge>
                  ) : indicator === "delayed" ? (
                    <Badge variant="destructive">Delayed</Badge>
                  ) : indicator === "completed" ? (
                    <Badge className="bg-emerald-500/15 text-emerald-700 dark:text-emerald-300">Completed</Badge>
                  ) : indicator === "in-progress" ? (
                    <Badge className="bg-sky-500/15 text-sky-700 dark:text-sky-300">In progress</Badge>
                  ) : null}
                </div>
              </TableCell>
              <TableCell className={ui.tableCellMuted}>{formatDate(task.start)}</TableCell>
              <TableCell className={indicator === "delayed" ? "font-medium text-rose-600 dark:text-rose-400" : ui.tableCellMuted}>
                {formatDate(task.finish)}
              </TableCell>
              <TableCell className={ui.tableCellMuted}>{quantity(task.qty, task.unit)}</TableCell>
              <TableCell className={ui.tableCellMuted}>{quantity(task.qty > 0 ? task.doneQty : 0, task.unit, task.qty)}</TableCell>
              <TableCell>
                <div className={ui.row}>
                  <Progress value={task.percentComplete} className={ui.progressBar} />
                  <span className={ui.mutedSmall}>{Math.round(task.percentComplete)}%</span>
                </div>
              </TableCell>
              <TableCell>
                <div className={ui.actions}>
                  <Button
                    variant="ghost"
                    size="icon"
                    nativeButton={false}
                    aria-label={`History for ${task.name}`}
                    title="View approval history & attachments"
                    render={<Link href={ROUTES.projectTask(projectId, task.id)} />}
                  >
                    <History className={ui.icon} />
                  </Button>
                  <Button variant="ghost" size="icon" aria-label={`Edit ${task.name}`} onClick={() => setEditing(task)}>
                    <Pencil className={ui.icon} />
                  </Button>
                </div>
              </TableCell>
            </TableRow>
          );
        })}
      </TableBody>
    </Table>
    <TaskFormDialog key={editing?.id} projectId={projectId} task={editing} onClose={() => setEditing(null)} />
    <PendingRequestDialog
      entry={viewing}
      onClose={() => setViewing(null)}
      onNotify={(entry) => {
        setViewing(null);
        setNotifying(entry);
      }}
    />
    <NotifyEngineerDialog key={notifying?.id} entry={notifying} onClose={() => setNotifying(null)} />
    </>
  );
}
