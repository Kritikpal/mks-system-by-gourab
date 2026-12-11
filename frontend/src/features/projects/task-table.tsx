"use client";

import { useQuery } from "@tanstack/react-query";
import { BellRing, ChevronDown, ChevronRight, Flag, Pencil } from "lucide-react";
import { useMemo, useState } from "react";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { Button } from "@/components/ui/button";
import { Progress } from "@/components/ui/progress";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { NotifyEngineerDialog } from "@/features/progress/notify-engineer-dialog";
import { PendingRequestDialog } from "@/features/projects/pending-request-dialog";
import { TaskFormDialog } from "@/features/projects/task-form-dialog";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { ProgressEntry, Task } from "@/lib/api/types";
import { formatDate } from "@/lib/format";
import { buildTaskTree } from "@/lib/task-tree";
import { ui } from "@/styles/classes";

const COLUMNS = 8;

/** Blank for tasks with no quantity (folders and tasks without QTY in the schedule). */
function quantity(value: number, unit: string, total = value): string {
  return total > 0 ? `${value.toLocaleString()} ${unit}`.trim() : "";
}

export function TaskTable({ projectId }: { projectId: number }) {
  const tasks = useQuery({ queryKey: queryKeys.tasks(projectId), queryFn: () => projectsApi.tasks(projectId) });
  const [collapsed, setCollapsed] = useState<ReadonlySet<number>>(new Set());
  const [editing, setEditing] = useState<Task | null>(null);
  const [viewing, setViewing] = useState<ProgressEntry | null>(null);
  const [notifying, setNotifying] = useState<ProgressEntry | null>(null);
  const tree = useMemo(() => buildTaskTree(tasks.data ?? [], collapsed), [tasks.data, collapsed]);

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
        ) : null}
        {tree.visible.map((task) => {
          const isParent = tree.parents.has(task.id);
          const isCollapsed = collapsed.has(task.id);
          return (
            <TableRow key={task.id}>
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
                  <span className={task.isSummary ? ui.strong : undefined}>{task.name}</span>
                  {tree.pendingBelow.has(task.id) ? (
                    <span
                      className="size-2 rounded-full bg-destructive"
                      role="img"
                      aria-label="Has tasks with a pending progress request"
                      title="A task under this one has a progress request waiting for an engineer"
                    />
                  ) : null}
                  {task.pendingRequest ? (
                    <Button
                      variant="ghost"
                      size="icon-xs"
                      aria-label={`Pending progress request on ${task.name}`}
                      title="Progress request waiting for an engineer"
                      onClick={() => setViewing(task.pendingRequest ?? null)}
                    >
                      <span className="relative">
                        <BellRing className={ui.icon} />
                        <span className="absolute -right-0.5 -top-0.5 size-2 rounded-full bg-destructive" />
                      </span>
                    </Button>
                  ) : null}
                </div>
              </TableCell>
              <TableCell className={ui.tableCellMuted}>{formatDate(task.start)}</TableCell>
              <TableCell className={ui.tableCellMuted}>{formatDate(task.finish)}</TableCell>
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
