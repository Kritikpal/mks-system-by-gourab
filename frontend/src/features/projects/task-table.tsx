"use client";

import { useQuery } from "@tanstack/react-query";
import { ChevronDown, ChevronRight, Flag } from "lucide-react";
import { useMemo, useState } from "react";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { Button } from "@/components/ui/button";
import { Progress } from "@/components/ui/progress";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import { formatDate } from "@/lib/format";
import { buildTaskTree } from "@/lib/task-tree";
import { ui } from "@/styles/classes";

const COLUMNS = 7;

/** Blank for tasks with no quantity (folders and tasks without QTY in the schedule). */
function quantity(value: number, unit: string, total = value): string {
  return total > 0 ? `${value.toLocaleString()} ${unit}`.trim() : "";
}

export function TaskTable({ projectId }: { projectId: number }) {
  const tasks = useQuery({ queryKey: queryKeys.tasks(projectId), queryFn: () => projectsApi.tasks(projectId) });
  const [collapsed, setCollapsed] = useState<ReadonlySet<number>>(new Set());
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
            </TableRow>
          );
        })}
      </TableBody>
    </Table>
  );
}
