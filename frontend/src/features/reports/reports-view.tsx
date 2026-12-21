"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { BarChart3, FileSpreadsheet, FileText } from "lucide-react";
import Link from "next/link";
import { useMemo, useState } from "react";
import { toast } from "sonner";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { PageHeader } from "@/components/layout/page-header";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { ROUTES } from "@/config/routes";
import { progressApi, projectsApi, queryKeys } from "@/lib/api/endpoints";
import { errorMessage, formatDate } from "@/lib/format";
import { ui } from "@/styles/classes";

const DELAYED_COLUMNS = 5;

function TaskStatusDonut({
  completed,
  inProgress,
  notStarted,
}: {
  completed: number;
  inProgress: number;
  notStarted: number;
}) {
  const total = completed + inProgress + notStarted;
  const radius = 52;
  const circumference = 2 * Math.PI * radius;

  const segments = [
    { label: "Completed", value: completed, stroke: "stroke-emerald-500", dot: "bg-emerald-500" },
    { label: "In progress", value: inProgress, stroke: "stroke-sky-500", dot: "bg-sky-500" },
    { label: "Not started", value: notStarted, stroke: "stroke-slate-400", dot: "bg-slate-400" },
  ];

  let offset = 0;

  return (
    <div className="flex flex-col items-center gap-6 sm:flex-row">
      <div className="relative flex size-36 shrink-0 items-center justify-center">
        <svg viewBox="0 0 132 132" className="size-full -rotate-90" role="img" aria-label="Task progress breakdown">
          <circle cx="66" cy="66" r={radius} fill="none" strokeWidth="16" className="stroke-muted" />
          {total > 0
            ? segments.map((seg) => {
                if (seg.value === 0) return null;
                const length = (seg.value / total) * circumference;
                const dashArray = `${length} ${circumference - length}`;
                const dashOffset = -offset;
                offset += length;
                return (
                  <circle
                    key={seg.label}
                    cx="66"
                    cy="66"
                    r={radius}
                    fill="none"
                    strokeWidth="16"
                    strokeDasharray={dashArray}
                    strokeDashoffset={dashOffset}
                    className={seg.stroke}
                  />
                );
              })
            : null}
        </svg>
        <div className="absolute inset-0 flex flex-col items-center justify-center text-center">
          <span className="text-2xl font-semibold">{total}</span>
          <span className="text-xs text-muted-foreground">Tasks</span>
        </div>
      </div>

      <div className="w-full space-y-3">
        {segments.map((seg) => {
          const pct = total > 0 ? Math.round((seg.value / total) * 100) : 0;
          return (
            <div key={seg.label} className="space-y-1">
              <div className="flex items-center justify-between text-sm">
                <span className="flex items-center gap-2 font-medium">
                  <span className={`size-2.5 rounded-full ${seg.dot}`} />
                  {seg.label}
                </span>
                <span className="text-muted-foreground">
                  {seg.value} ({pct}%)
                </span>
              </div>
              <div className="h-1.5 w-full overflow-hidden rounded-full bg-muted">
                <div className={`h-full rounded-full ${seg.dot}`} style={{ width: `${pct}%` }} />
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
}

function ApprovalBarChart({
  approved,
  pending,
  rejected,
}: {
  approved: number;
  pending: number;
  rejected: number;
}) {
  const total = approved + pending + rejected;
  const rows = [
    { label: "Approved", value: approved, bar: "bg-emerald-500" },
    { label: "Pending", value: pending, bar: "bg-amber-500" },
    { label: "Rejected", value: rejected, bar: "bg-rose-500" },
  ];

  return (
    <div className="space-y-4">
      {rows.map((row) => {
        const pct = total > 0 ? Math.round((row.value / total) * 100) : 0;
        return (
          <div key={row.label} className="space-y-1.5">
            <div className="flex items-center justify-between text-sm">
              <span className="font-medium">{row.label}</span>
              <span className="text-muted-foreground">
                {row.value} ({pct}%)
              </span>
            </div>
            <div className="h-3 w-full overflow-hidden rounded-full bg-muted">
              <div className={`h-full rounded-full transition-all ${row.bar}`} style={{ width: `${pct}%` }} />
            </div>
          </div>
        );
      })}
    </div>
  );
}

export function ReportsView() {
  const projects = useQuery({ queryKey: queryKeys.projects, queryFn: projectsApi.list });
  const [selectedId, setSelectedId] = useState<string>("");

  const projectId = selectedId ? Number(selectedId) : undefined;
  const selectedProject = useMemo(
    () => projects.data?.find((p) => p.id === projectId) ?? null,
    [projects.data, projectId],
  );

  const tasks = useQuery({
    queryKey: queryKeys.tasks(projectId ?? 0),
    queryFn: () => projectsApi.tasks(projectId!),
    enabled: projectId !== undefined,
  });
  const delayed = useQuery({
    queryKey: queryKeys.delayedTasks(projectId ?? 0),
    queryFn: () => projectsApi.delayedTasks(projectId!),
    enabled: projectId !== undefined,
  });
  const approvals = useQuery({
    queryKey: queryKeys.progress(undefined, projectId),
    queryFn: () => progressApi.list(undefined, projectId),
    enabled: projectId !== undefined,
  });

  const exporting = useMutation({
    mutationFn: projectsApi.exportSchedule,
    onError: (failure) => toast.error(errorMessage(failure)),
  });

  const taskStats = useMemo(() => {
    const workTasks = (tasks.data ?? []).filter((t) => !t.isSummary);
    const completed = workTasks.filter((t) => t.percentComplete >= 100).length;
    const inProgress = workTasks.filter((t) => t.percentComplete > 0 && t.percentComplete < 100).length;
    const notStarted = workTasks.filter((t) => t.percentComplete <= 0).length;
    return { total: workTasks.length, completed, inProgress, notStarted };
  }, [tasks.data]);

  const approvalStats = useMemo(() => {
    const list = approvals.data ?? [];
    return {
      approved: list.filter((e) => e.status === "APPROVED").length,
      pending: list.filter((e) => e.status === "PENDING").length,
      rejected: list.filter((e) => e.status === "REJECTED").length,
    };
  }, [approvals.data]);

  return (
    <div className={ui.page}>
      <PageHeader
        title="Reports"
        description="Select a project to view its schedule report, charts, and exports."
      />

      <Card>
        <CardContent className="flex flex-wrap items-center justify-between gap-4 pt-6">
          <div className="flex flex-wrap items-center gap-3">
            <span className="text-sm font-medium">Project</span>
            <Select value={selectedId} onValueChange={(val) => setSelectedId(val ?? "")}>
              <SelectTrigger className="w-72">
                <SelectValue placeholder={projects.isPending ? "Loading projects..." : "Select a project"}>
                  {selectedProject ? selectedProject.title : undefined}
                </SelectValue>
              </SelectTrigger>
              <SelectContent>
                {projects.data?.map((project) => (
                  <SelectItem key={project.id} value={String(project.id)}>
                    {project.title}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>

          {selectedProject ? (
            <div className="flex flex-wrap items-center gap-2">
              <Button
                variant="outline"
                size="sm"
                disabled={exporting.isPending}
                onClick={() => exporting.mutate({ project: selectedProject, format: "xlsx" })}
              >
                <FileSpreadsheet className={ui.icon} />
                Export Excel (.xlsx)
              </Button>
              <Button
                variant="outline"
                size="sm"
                disabled={exporting.isPending}
                onClick={() => exporting.mutate({ project: selectedProject, format: "xml" })}
              >
                <FileText className={ui.icon} />
                Export MS Project (.xml)
              </Button>
            </div>
          ) : null}
        </CardContent>
      </Card>

      {!selectedProject ? (
        <Card>
          <CardContent className="flex flex-col items-center justify-center gap-2 py-14 text-center">
            <BarChart3 className="size-10 text-muted-foreground/60" />
            <div className="text-base font-medium">No project selected</div>
            <p className={ui.mutedSmall}>Choose a project from the dropdown above to view its report.</p>
          </CardContent>
        </Card>
      ) : tasks.isPending || delayed.isPending || approvals.isPending ? (
        <Skeleton className={ui.skeletonBlock} />
      ) : (
        <>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <Card>
              <CardHeader className="pb-2">
                <CardDescription>Work tasks</CardDescription>
                <CardTitle className="text-2xl">{taskStats.total}</CardTitle>
              </CardHeader>
              <CardContent className={ui.mutedSmall}>
                {formatDate(selectedProject.startDate)} to {formatDate(selectedProject.finishDate)}
              </CardContent>
            </Card>
            <Card>
              <CardHeader className="pb-2">
                <CardDescription>Completed</CardDescription>
                <CardTitle className="text-2xl">{taskStats.completed}</CardTitle>
              </CardHeader>
              <CardContent className={ui.mutedSmall}>
                {taskStats.total > 0 ? Math.round((taskStats.completed / taskStats.total) * 100) : 0}% of work tasks
              </CardContent>
            </Card>
            <Card>
              <CardHeader className="pb-2">
                <CardDescription>Delayed tasks</CardDescription>
                <CardTitle className="text-2xl">{delayed.data?.length ?? 0}</CardTitle>
              </CardHeader>
              <CardContent className={ui.mutedSmall}>Past planned finish date</CardContent>
            </Card>
            <Card>
              <CardHeader className="pb-2">
                <CardDescription>Pending approvals</CardDescription>
                <CardTitle className="text-2xl">{approvalStats.pending}</CardTitle>
              </CardHeader>
              <CardContent className={ui.mutedSmall}>Waiting for engineer review</CardContent>
            </Card>
          </div>

          <div className="grid gap-4 lg:grid-cols-2">
            <Card>
              <CardHeader>
                <CardTitle>Task progress breakdown</CardTitle>
                <CardDescription>Completion status across work tasks in {selectedProject.title}.</CardDescription>
              </CardHeader>
              <CardContent>
                <TaskStatusDonut
                  completed={taskStats.completed}
                  inProgress={taskStats.inProgress}
                  notStarted={taskStats.notStarted}
                />
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <CardTitle>Approval history breakdown</CardTitle>
                <CardDescription>Progress updates reviewed for {selectedProject.title}.</CardDescription>
              </CardHeader>
              <CardContent>
                <ApprovalBarChart
                  approved={approvalStats.approved}
                  pending={approvalStats.pending}
                  rejected={approvalStats.rejected}
                />
              </CardContent>
            </Card>
          </div>

          <Card className={ui.tableCard}>
            <CardHeader className="flex flex-row items-center justify-between border-b">
              <div>
                <CardTitle>Delayed tasks</CardTitle>
                <CardDescription>Overdue tasks in {selectedProject.title}</CardDescription>
              </div>
              <Button variant="outline" size="sm" nativeButton={false} render={<Link href={ROUTES.project(selectedProject.id)} />}>
                Open project
              </Button>
            </CardHeader>
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>WBS</TableHead>
                  <TableHead>Task</TableHead>
                  <TableHead>Planned finish</TableHead>
                  <TableHead>Delay</TableHead>
                  <TableHead>Progress</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {delayed.isPending ? <LoadingRows columns={DELAYED_COLUMNS} /> : null}
                {delayed.isError ? <ErrorRow columns={DELAYED_COLUMNS} error={delayed.error} /> : null}
                {delayed.data?.length === 0 ? (
                  <EmptyRow columns={DELAYED_COLUMNS} message="No delayed tasks for this project." />
                ) : null}
                {delayed.data?.map((task) => (
                  <TableRow key={task.id}>
                    <TableCell className={ui.tableCellMuted}>{task.wbs}</TableCell>
                    <TableCell>{task.name}</TableCell>
                    <TableCell className={ui.tableCellMuted}>{formatDate(task.finish)}</TableCell>
                    <TableCell>
                      <Badge variant="destructive">
                        {task.delayDays} {task.delayDays === 1 ? "day" : "days"}
                      </Badge>
                    </TableCell>
                    <TableCell className={ui.tableCellMuted}>{Math.round(task.percentComplete)}%</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Card>
        </>
      )}
    </div>
  );
}
