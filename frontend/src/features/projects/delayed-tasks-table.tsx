"use client";

import { useQuery } from "@tanstack/react-query";
import { Mail } from "lucide-react";
import { useMemo, useState } from "react";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { SearchInput } from "@/components/common/search-input";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Progress } from "@/components/ui/progress";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { NotifyDelayDialog } from "@/features/projects/notify-delay-dialog";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import { formatDate } from "@/lib/format";
import { ui } from "@/styles/classes";

const COLUMNS = 6;

export function DelayedTasksTable({ projectId, projectTitle }: { projectId: number; projectTitle: string }) {
  const delayed = useQuery({
    queryKey: queryKeys.delayedTasks(projectId),
    queryFn: () => projectsApi.delayedTasks(projectId),
  });
  const [search, setSearch] = useState("");
  const [selectedIds, setSelectedIds] = useState<ReadonlySet<number>>(new Set());
  const [dialogOpen, setDialogOpen] = useState(false);

  const allItems = delayed.data ?? [];
  const query = search.trim().toLowerCase();
  const items = useMemo(() => {
    if (!query) return allItems;
    return allItems.filter(
      (task) => task.wbs.toLowerCase().includes(query) || task.name.toLowerCase().includes(query),
    );
  }, [allItems, query]);
  const selectedTasks = useMemo(() => allItems.filter((task) => selectedIds.has(task.id)), [allItems, selectedIds]);
  const allSelected = items.length > 0 && items.every((task) => selectedIds.has(task.id));
  const someSelected = items.some((task) => selectedIds.has(task.id)) && !allSelected;

  function toggleOne(id: number, checked: boolean) {
    setSelectedIds((current) => {
      const next = new Set(current);
      if (checked) {
        next.add(id);
      } else {
        next.delete(id);
      }
      return next;
    });
  }

  function toggleAll(checked: boolean) {
    setSelectedIds((current) => {
      const next = new Set(current);
      for (const task of items) {
        if (checked) {
          next.add(task.id);
        } else {
          next.delete(task.id);
        }
      }
      return next;
    });
  }

  return (
    <>
      <div className="flex flex-wrap items-center justify-between gap-3 border-b px-4 py-3">
        <SearchInput
          value={search}
          onChange={setSearch}
          placeholder="Search delayed tasks by WBS or name..."
          className="max-w-sm"
        />
        <div className="flex items-center gap-3">
          <span className={ui.mutedSmall}>
            {selectedTasks.length > 0
              ? `${selectedTasks.length} of ${allItems.length} selected`
              : `${items.length} delayed ${items.length === 1 ? "task" : "tasks"}`}
          </span>
          <Button
            size="sm"
            disabled={selectedTasks.length === 0}
            onClick={() => setDialogOpen(true)}
          >
            <Mail className={ui.icon} />
            {selectedTasks.length > 0 ? `Notify (${selectedTasks.length})` : "Notify"}
          </Button>
        </div>
      </div>
      <Table>
        <TableHeader>
          <TableRow>
            <TableHead className="w-10">
              <Checkbox
                aria-label="Select all delayed tasks"
                checked={allSelected}
                indeterminate={someSelected}
                disabled={items.length === 0}
                onCheckedChange={(checked) => toggleAll(checked === true)}
              />
            </TableHead>
            <TableHead>WBS</TableHead>
            <TableHead>Task</TableHead>
            <TableHead>Planned finish</TableHead>
            <TableHead>Delay</TableHead>
            <TableHead>Progress</TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          {delayed.isPending ? <LoadingRows columns={COLUMNS} /> : null}
          {delayed.isError ? <ErrorRow columns={COLUMNS} error={delayed.error} /> : null}
          {delayed.data?.length === 0 ? (
            <EmptyRow columns={COLUMNS} message="No delayed tasks in this project." />
          ) : query && items.length === 0 ? (
            <EmptyRow columns={COLUMNS} message={`No delayed tasks matching "${search.trim()}".`} />
          ) : null}
          {items.map((task) => {
            const checked = selectedIds.has(task.id);
            return (
              <TableRow key={task.id} data-state={checked ? "selected" : undefined}>
                <TableCell>
                  <Checkbox
                    aria-label={`Select ${task.name}`}
                    checked={checked}
                    onCheckedChange={(next) => toggleOne(task.id, next === true)}
                  />
                </TableCell>
                <TableCell className={ui.tableCellMuted}>{task.wbs}</TableCell>
                <TableCell>{task.name}</TableCell>
                <TableCell className={ui.tableCellMuted}>{formatDate(task.finish)}</TableCell>
                <TableCell>
                  <Badge variant="destructive">
                    {task.delayDays} {task.delayDays === 1 ? "day" : "days"}
                  </Badge>
                </TableCell>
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
      <NotifyDelayDialog
        projectId={projectId}
        projectTitle={projectTitle}
        tasks={selectedTasks}
        open={dialogOpen}
        onClose={(sent) => {
          setDialogOpen(false);
          if (sent) {
            setSelectedIds(new Set());
          }
        }}
      />
    </>
  );
}
