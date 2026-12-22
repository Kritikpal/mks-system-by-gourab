"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ChevronDown, ChevronRight, Diamond } from "lucide-react";
import Link from "next/link";
import { useMemo, useState, type ReactNode } from "react";
import { toast } from "sonner";
import { ColumnHeaders, type Column } from "@/components/common/column-headers";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Table, TableBody, TableCell, TableRow } from "@/components/ui/table";
import { ROUTES } from "@/config/routes";
import { NotifyEngineerDialog } from "@/features/progress/notify-engineer-dialog";
import { DeleteTaskDialog } from "@/features/projects/delete-task-dialog";
import { GanttBar, GanttMonths } from "@/features/projects/gantt";
import { PendingRequestDialog } from "@/features/projects/pending-request-dialog";
import { TaskAssignDialog } from "@/features/projects/task-assign-dialog";
import { TaskFormDialog, type TaskFormTarget } from "@/features/projects/task-form-dialog";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { ProgressEntry, Task } from "@/lib/api/types";
import { errorMessage, formatDayMonth, plural } from "@/lib/format";
import { dayOf, type ScheduleWindow, scheduleWindow, todayInIndia } from "@/lib/schedule";
import { buildTaskTree } from "@/lib/task-tree";
import { ui } from "@/styles/classes";

const COLUMNS = 7;
const MONTHS_PER_STEP = 3;

function columnsOf(schedule: ScheduleWindow): Column[] {
  return [
    { label: "WBS", width: "5%" },
    { label: "Task", width: "22%" },
    { label: "Vendor / Engineer", width: "16%" },
    { label: "Start", width: "6%" },
    { label: "Finish", width: "9%" },
    { label: "Quantity", width: "12%" },
    { label: <GanttMonths schedule={schedule} />, width: "30%" },
  ];
}

/** A selected row shows as selected; otherwise a late task is tinted red and a finished one green. */
function rowClass(task: Task, selectedId: number | null, isLate: boolean): string | undefined {
  if (task.id === selectedId) return ui.rowSelected;
  if (isLate) return ui.rowLate;
  return task.status === "COMPLETED" || task.percentComplete >= 100 ? ui.rowDone : undefined;
}

export function TaskTable({ projectId }: { projectId: number }) {
  const tasks = useQuery({
    queryKey: queryKeys.tasks(projectId),
    queryFn: () => projectsApi.tasks(projectId),
  });
  const delayed = useQuery({
    queryKey: queryKeys.delayedTasks(projectId),
    queryFn: () => projectsApi.delayedTasks(projectId),
  });
  const [filter, setFilter] = useState("");
  const [collapsed, setCollapsed] = useState<ReadonlySet<number>>(new Set());
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [monthShift, setMonthShift] = useState(0);
  const [viewing, setViewing] = useState<ProgressEntry | null>(null);
  const [notifying, setNotifying] = useState<ProgressEntry | null>(null);

  const all = useMemo(() => tasks.data ?? [], [tasks.data]);
  const tree = useMemo(() => buildTaskTree(all, collapsed), [all, collapsed]);
  const daysLate = useMemo(() => new Map(delayed.data?.map((task) => [task.id, task.delayDays])), [delayed.data]);
  const todayText = todayInIndia();
  const today = dayOf(todayText) ?? 0;
  const schedule = scheduleWindow(all, today, monthShift);
  // A task that was collapsed may have lost its subtasks since.
  const hasCollapsed = [...collapsed].some((id) => tree.parents.has(id));
  const query = filter.trim().toLowerCase();
  const shown = query
    ? all.filter((task) => [task.wbs, task.name].some((value) => value.toLowerCase().includes(query)))
    : tree.visible;

  function toggle(id: number) {
    setCollapsed(
      (current) => new Set(current.has(id) ? [...current].filter((other) => other !== id) : [...current, id]),
    );
  }

  return (
    <>
      <TaskActions projectId={projectId} tasks={all} selected={shown.find((task) => task.id === selectedId) ?? null}>
        <Button
          variant="outline"
          size="sm"
          onClick={() => setCollapsed(hasCollapsed ? new Set() : new Set(tree.parents))}
        >
          {hasCollapsed ? "Expand all" : "Collapse all"}
        </Button>
        <Input
          type="search"
          className={ui.toolFilter}
          aria-label="Filter tasks"
          placeholder="Filter tasks"
          value={filter}
          onChange={(event) => setFilter(event.target.value)}
        />
        <div className={ui.legend}>
          {schedule.hasEarlier ? (
            <button
              type="button"
              className={ui.plainButton}
              onClick={() => setMonthShift(monthShift - MONTHS_PER_STEP)}
            >
              Earlier months
            </button>
          ) : null}
          {schedule.hasLater ? (
            <button
              type="button"
              className={ui.plainButton}
              onClick={() => setMonthShift(monthShift + MONTHS_PER_STEP)}
            >
              Later months
            </button>
          ) : null}
          <span className={ui.legendItem}>
            <span className={ui.legendDone} />
            Done
          </span>
          <span className={ui.legendItem}>
            <span className={ui.legendRest} />
            Remaining
          </span>
          <span className={ui.legendItem}>
            <span className={ui.legendToday} />
            Today, {formatDayMonth(`${todayText}T00:00:00`)}
          </span>
        </div>
      </TaskActions>
      <Table className={ui.taskTable}>
        <ColumnHeaders columns={columnsOf(schedule)} />
        <TableBody>
          {tasks.isPending ? <LoadingRows columns={COLUMNS} /> : null}
          {tasks.isError ? <ErrorRow columns={COLUMNS} error={tasks.error} /> : null}
          {tasks.data && shown.length === 0 ? (
            <EmptyRow
              columns={COLUMNS}
              message={
                all.length === 0 ? "No tasks yet. Use Add task to start the plan." : "No tasks match the filter."
              }
            />
          ) : null}
          {shown.map((task) => (
            <TableRow key={task.id} className={rowClass(task, selectedId, daysLate.has(task.id))}>
              <TableCell>
                <button
                  type="button"
                  className={ui.wbsButton}
                  aria-pressed={task.id === selectedId}
                  aria-label={`Select ${task.wbs} ${task.name}`}
                  title="Select to edit, move or delete"
                  onClick={() => setSelectedId(task.id === selectedId ? null : task.id)}
                >
                  {task.wbs}
                </button>
              </TableCell>
              <th scope="row" className={task.isSummary ? ui.summaryRowHeader : ui.rowHeader}>
                <div
                  className={ui.taskName}
                  style={{
                    paddingInlineStart: `calc(var(--spacing-indent) * ${task.outlineLevel - 1})`,
                  }}
                >
                  <TaskName
                    projectId={projectId}
                    task={task}
                    isCollapsed={collapsed.has(task.id)}
                    onToggle={tree.parents.has(task.id) && !query ? () => toggle(task.id) : undefined}
                  />
                  <PendingChip
                    task={task}
                    below={collapsed.has(task.id) && tree.pendingBelow.has(task.id)}
                    onView={setViewing}
                  />
                </div>
              </th>
              <TableCell className={task.isMilestone ? ui.mutedCell : undefined}>
                {task.isMilestone ? "Milestone" : task.isSummary ? null : <Assignees task={task} />}
              </TableCell>
              <TableCell>{formatDayMonth(task.start)}</TableCell>
              <TableCell>
                <Finish task={task} late={daysLate.get(task.id)} />
              </TableCell>
              <TableCell>{quantityOf(task)}</TableCell>
              <TableCell className={ui.ganttCell}>
                <GanttBar task={task} schedule={schedule} today={today} />
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
      <p className={ui.tableNote}>
        Showing {shown.length} of {plural(all.length, "task")}. Dates and percent on summary rows are worked out from
        their subtasks.
        {delayed.isError ? " Days late could not be loaded." : ""}
      </p>
      <PendingRequestDialog
        entry={viewing}
        onClose={() => setViewing(null)}
        onNotify={(entry) => {
          setViewing(null);
          setNotifying(entry);
        }}
      />
      <NotifyEngineerDialog
        key={notifying?.id}
        entries={notifying ? [notifying] : []}
        onClose={() => setNotifying(null)}
      />
    </>
  );
}

interface ActionsProps {
  projectId: number;
  tasks: Task[];
  selected: Task | null;
  /** Expand button, filter box and legend, placed around Indent and Outdent. */
  children: [ReactNode, ReactNode, ReactNode];
}

/** The bar above the table, and under it everything that can be done with the selected task. */
function TaskActions({ projectId, tasks, selected, children }: ActionsProps) {
  const queryClient = useQueryClient();
  const [formTarget, setFormTarget] = useState<TaskFormTarget | null>(null);
  const [deleting, setDeleting] = useState<Task | null>(null);
  const [assigning, setAssigning] = useState<Task | null>(null);
  const siblings = selected ? tasks.filter((task) => task.parentId === selected.parentId) : [];
  const place = siblings.findIndex((task) => task.id === selected?.id);
  const restructure = useMutation({
    mutationFn: (change: () => Promise<Task>) => change(),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: queryKeys.project(projectId) }),
    onError: (failure) => toast.error(errorMessage(failure)),
  });
  const [expand, filter, legend] = children;

  /** A button that changes where the selected task is; disabled when that is not possible. */
  function moveButton(label: string, isPossible: boolean, change: (task: Task) => Promise<Task>) {
    return (
      <Button
        variant="outline"
        size="sm"
        disabled={!selected || !isPossible || restructure.isPending}
        onClick={() => selected && restructure.mutate(() => change(selected))}
      >
        {label}
      </Button>
    );
  }

  return (
    <>
      <div className={ui.panelBar}>
        <div className={ui.tools}>
          {expand}
          {moveButton("Indent", place > 0, (task) => projectsApi.indentTask(projectId, task.id))}
          {moveButton("Outdent", selected?.parentId != null, (task) => projectsApi.outdentTask(projectId, task.id))}
          {filter}
        </div>
        {legend}
      </div>
      {selected ? (
        <div className={ui.panelBarTinted}>
          <span className={ui.strongDark}>
            {selected.wbs} {selected.name}
          </span>
          <div className={ui.tools}>
            <Button
              variant="outline"
              size="sm"
              nativeButton={false}
              render={<Link href={ROUTES.projectTask(projectId, selected.id)} />}
            >
              Open
            </Button>
            <Button variant="outline" size="sm" onClick={() => setFormTarget({ mode: "edit", task: selected })}>
              Edit
            </Button>
            <Button
              variant="outline"
              size="sm"
              disabled={selected.isMilestone || selected.isSummary}
              title={selected.isSummary ? "Assign its subtasks instead" : undefined}
              onClick={() => setAssigning(selected)}
            >
              Assign
            </Button>
            <Button
              variant="outline"
              size="sm"
              disabled={selected.isMilestone}
              onClick={() => setFormTarget({ mode: "create", parent: selected })}
            >
              Add subtask
            </Button>
            {moveButton("Move up", place > 0, (task) =>
              projectsApi.moveTask(projectId, task.id, task.parentId, place - 1),
            )}
            {moveButton("Move down", place < siblings.length - 1, (task) =>
              projectsApi.moveTask(projectId, task.id, task.parentId, place + 1),
            )}
            <Button variant="outline" size="sm" className={ui.errorText} onClick={() => setDeleting(selected)}>
              Delete
            </Button>
          </div>
        </div>
      ) : null}
      <TaskFormDialog
        key={formTarget ? `${formTarget.mode}-${selected?.id}` : "closed"}
        projectId={projectId}
        target={formTarget}
        onClose={() => setFormTarget(null)}
      />
      <TaskAssignDialog projectId={projectId} task={assigning} onClose={() => setAssigning(null)} />
      <DeleteTaskDialog
        projectId={projectId}
        task={deleting}
        subtaskCount={deleting ? countBelow(tasks, deleting) : 0}
        onClose={() => setDeleting(null)}
      />
    </>
  );
}

/** The vendor over the engineer; an unassigned one shows as a muted dash. */
function Assignees({ task }: { task: Task }) {
  return (
    <div className={ui.stackTight}>
      <span className={task.assigneeName ? undefined : ui.mutedSmall}>{task.assigneeName ?? "No vendor"}</span>
      <span className={ui.mutedSmall}>{task.engineerName ?? "No engineer"}</span>
    </div>
  );
}

function countBelow(tasks: Task[], task: Task): number {
  const under = new Set([task.id]);
  // Tasks come in outline order, so a parent is always seen before its children.
  for (const other of tasks) {
    if (other.parentId !== null && under.has(other.parentId)) {
      under.add(other.id);
    }
  }
  return under.size - 1;
}

/** "1,150 of 2,600 m³"; blank for tasks without a quantity. */
function quantityOf(task: Task): string {
  return task.qty > 0 ? `${task.doneQty.toLocaleString()} of ${task.qty.toLocaleString()} ${task.unit}`.trim() : "";
}

interface NameProps {
  projectId: number;
  task: Task;
  isCollapsed: boolean;
  /** Set for a task with subtasks: its name shows or hides them. */
  onToggle?: () => void;
}

/** The name always opens the task; a task with subtasks also gets an arrow that shows or hides them. */
function TaskName({ projectId, task, isCollapsed, onToggle }: NameProps) {
  const Arrow = isCollapsed ? ChevronRight : ChevronDown;
  return (
    <>
      {onToggle ? (
        <button
          type="button"
          className={ui.toggleButton}
          aria-expanded={!isCollapsed}
          aria-label={`${isCollapsed ? "Show" : "Hide"} subtasks of ${task.name}`}
          onClick={onToggle}
        >
          <Arrow className={ui.iconSm} />
        </button>
      ) : null}
      {task.isMilestone ? <Diamond className={ui.milestoneIcon} aria-label="Milestone" /> : null}
      <Link href={ROUTES.projectTask(projectId, task.id)} className={ui.link}>
        {task.name}
      </Link>
      {isCollapsed ? <span className={ui.noteText}>Subtasks hidden</span> : null}
    </>
  );
}

/** Opens the task's waiting request. On a collapsed summary it only says that a task below has one. */
function PendingChip({ task, below, onView }: { task: Task; below: boolean; onView: (entry: ProgressEntry) => void }) {
  const chip = <span className={`${ui.chip} ${ui.chipAmber}`}>Request pending</span>;
  const request = task.pendingRequest;
  if (!request) {
    return below ? chip : null;
  }
  return (
    <button
      type="button"
      className={ui.chipButton}
      aria-label={`Request pending on ${task.name}`}
      onClick={() => onView(request)}
    >
      {chip}
    </button>
  );
}

function Finish({ task, late }: { task: Task; late?: number }) {
  if (late === undefined) {
    return formatDayMonth(task.finish);
  }
  return (
    <>
      <span className={ui.late}>{formatDayMonth(task.finish)}</span>
      <div className={ui.lateNote}>{plural(late, "day")} late</div>
    </>
  );
}
