"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Loader2 } from "lucide-react";
import { useState, type FormEvent } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Field, FieldError, FieldGroup, FieldLabel } from "@/components/ui/field";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { Task, TaskInput, TaskPriority, TaskStatus } from "@/lib/api/types";
import { errorMessage, fromDateInput, plural, toDateInput } from "@/lib/format";
import { TASK_PRIORITIES, TASK_STATUSES } from "@/lib/labels";
import { ui } from "@/styles/classes";
import { TaskCombobox } from "@/features/projects/task-combobox";

const MS_PER_DAY = 86_400_000;

/** What the dialog is for: changing a task, or adding one under a parent (null = top level). */
export type TaskFormTarget = { mode: "edit"; task: Task } | { mode: "create"; parent: Task | null };

type Props = {
  projectId: number;
  /** The dialog is closed while this is null. */
  target: TaskFormTarget | null;
  onClose: () => void;
};

export function TaskFormDialog({ projectId, target, onClose }: Props) {
  return (
    <Dialog open={target !== null} onOpenChange={(open) => (open ? undefined : onClose())}>
      <DialogContent className={ui.dialogWide}>
        {target ? <TaskForm projectId={projectId} target={target} onDone={onClose} /> : null}
      </DialogContent>
    </Dialog>
  );
}

function TaskForm({ projectId, target, onDone }: { projectId: number; target: TaskFormTarget; onDone: () => void }) {
  const queryClient = useQueryClient();
  const task = target.mode === "edit" ? target.task : null;
  const summary = task?.isSummary ?? false;
  // Both are on screen already, so these come from the cache.
  const project = useQuery({
    queryKey: queryKeys.project(projectId),
    queryFn: () => projectsApi.get(projectId),
  });
  const tasks = useQuery({
    queryKey: queryKeys.tasks(projectId),
    queryFn: () => projectsApi.tasks(projectId),
  });
  const [parentId, setParentId] = useState(target.mode === "create" && target.parent ? String(target.parent.id) : "");

  const [name, setName] = useState(task?.name ?? "");
  const [notes, setNotes] = useState(task?.notes ?? "");
  // A new subtask starts with its parent's dates.
  const startingDates = task ?? (target.mode === "create" ? target.parent : null);
  const [start, setStart] = useState(toDateInput(startingDates?.start ?? null));
  const [finish, setFinish] = useState(toDateInput(startingDates?.finish ?? null));
  const [actualStart, setActualStart] = useState(toDateInput(task?.actualStart ?? null));
  const [actualFinish, setActualFinish] = useState(toDateInput(task?.actualFinish ?? null));
  const [qty, setQty] = useState(String(task?.qty ?? 0));
  const [unit, setUnit] = useState(task?.unit ?? "");
  const [priority, setPriority] = useState<TaskPriority>(task?.priority ?? "NORMAL");
  const [status, setStatus] = useState<TaskStatus>(task?.status ?? "NOT_STARTED");
  const [predecessorId, setPredecessorId] = useState(task?.predecessorId ? String(task.predecessorId) : "");
  const [error, setError] = useState<string | null>(null);

  const save = useMutation({
    mutationFn: () => {
      const input: TaskInput = {
        name: name.trim(),
        notes: notes.trim() || null,
        start: fromDateInput(start, task?.start ?? null),
        finish: fromDateInput(finish, task?.finish ?? null),
        qty: Number(qty),
        unit: unit.trim(),
        priority,
        status,
        predecessorId: summary || !predecessorId ? null : Number(predecessorId),
      };
      return target.mode === "edit"
        ? projectsApi.updateTask(projectId, target.task.id, {
            ...input,
            actualStart: fromDateInput(actualStart, task?.actualStart ?? null),
            actualFinish: fromDateInput(actualFinish, task?.actualFinish ?? null),
          })
        : projectsApi.createTask(projectId, {
            ...input,
            parentId: parentId ? Number(parentId) : null,
            position: null,
          });
    },
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.tasks(projectId) }),
        queryClient.invalidateQueries({
          queryKey: queryKeys.project(projectId),
        }),
        queryClient.invalidateQueries({ queryKey: queryKeys.projects }),
      ]);
      toast.success(target.mode === "edit" ? "Task updated" : "Task added");
      onDone();
    },
    onError: (failure) => setError(errorMessage(failure)),
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    if (start && finish && finish < start) {
      setError("The finish date is before the start date.");
      return;
    }
    if (actualStart && actualFinish && actualFinish < actualStart) {
      setError("The actual finish is before the actual start.");
      return;
    }
    if (!Number.isFinite(Number(qty)) || Number(qty) < 0) {
      setError("Quantity must be zero or more.");
      return;
    }
    const chosen = (tasks.data ?? []).find((each) => String(each.id) === predecessorId);
    const chosenFinish = chosen?.finish ? toDateInput(chosen.finish) : "";
    if (chosen && start && chosenFinish && start < chosenFinish) {
      setError(`The start date cannot be before ${chosen.name} finishes on ${chosenFinish}.`);
      return;
    }
    save.mutate();
  }

  const all = tasks.data ?? [];
  const parent = all.find((each) => String(each.id) === parentId) ?? null;
  const siblings = all.filter((each) => each.parentId === (parent?.id ?? null)).length;
  const newWbs = parent ? `${parent.wbs}.${siblings + 1}` : String(siblings + 1);
  const predecessorTask = all.find((each) => String(each.id) === predecessorId) ?? null;
  const days =
    start && finish && finish >= start ? (Date.parse(finish) - Date.parse(start)) / MS_PER_DAY + 1 : null;

  return (
    <form onSubmit={handleSubmit} className={ui.formStack}>
      <DialogHeader>
        <DialogTitle>
          {task ? `Edit task ${task.wbs}` : "Add task"}
        </DialogTitle>
        <DialogDescription>
          {project.data ? `${project.data.title}. ` : ""}
          {summary
            ? "A task with subtasks takes its dates, quantity and progress from them."
            : "Outline numbers and the project finish date update on their own."}
          {task ? "" : " A new task goes to the team's first vendor and engineer; change that with Assign."}
        </DialogDescription>
      </DialogHeader>
      <FieldGroup className={ui.dialogFields}>
        <Field>
          <FieldLabel htmlFor="task-name">Name</FieldLabel>
          <Input id="task-name" value={name} onChange={(event) => setName(event.target.value)} required />
        </Field>
        {target.mode === "create" ? (
          <Field>
            <FieldLabel htmlFor="task-parent">Under</FieldLabel>
            <TaskCombobox
              id="task-parent"
              projectId={projectId}
              value={parentId}
              selectedLabel={parent ? `${parent.wbs} ${parent.name}` : ""}
              onChange={setParentId}
              placeholder="Top level. Type to search a task."
            />
            <p className={ui.noteText}>
              {parent
                ? `The new task becomes ${newWbs}, the last subtask of ${parent.name}.`
                : `The new task becomes ${newWbs}, the last top-level task.`}
            </p>
          </Field>
        ) : null}
        {summary ? null : (
          <>
            <div className={ui.twoFields}>
              <Field>
                <FieldLabel htmlFor="task-start">Start date</FieldLabel>
                <Input id="task-start" type="date" value={start} onChange={(event) => setStart(event.target.value)} />
              </Field>
              <Field>
                <FieldLabel htmlFor="task-finish">Finish date</FieldLabel>
                <Input
                  id="task-finish"
                  type="date"
                  value={finish}
                  min={start || undefined}
                  onChange={(event) => setFinish(event.target.value)}
                />
                {days ? <p className={ui.noteText}>{plural(days, "calendar day")}.</p> : null}
              </Field>
            </div>
            {target.mode === "edit" ? (
              <div className={ui.twoFields}>
                <Field>
                  <FieldLabel htmlFor="task-actual-start">Actual start</FieldLabel>
                  <Input
                    id="task-actual-start"
                    type="date"
                    value={actualStart}
                    onChange={(event) => setActualStart(event.target.value)}
                  />
                </Field>
                <Field>
                  <FieldLabel htmlFor="task-actual-finish">Actual finish</FieldLabel>
                  <Input
                    id="task-actual-finish"
                    type="date"
                    value={actualFinish}
                    min={actualStart || undefined}
                    onChange={(event) => setActualFinish(event.target.value)}
                  />
                </Field>
              </div>
            ) : null}
            <Field>
              <FieldLabel htmlFor="task-predecessor">Predecessor</FieldLabel>
              <TaskCombobox
                id="task-predecessor"
                projectId={projectId}
                value={predecessorId}
                selectedLabel={predecessorTask ? `${predecessorTask.wbs} ${predecessorTask.name}` : ""}
                onChange={setPredecessorId}
                leafOnly
                excludeId={task?.id}
                placeholder="None. Type to search a task."
              />
              <p className={ui.noteText}>Optional. This task cannot start before its predecessor finishes.</p>
            </Field>
            <div className={ui.twoFields}>
                <Field>
                  <FieldLabel htmlFor="task-qty">Quantity</FieldLabel>
                  <Input
                    id="task-qty"
                    type="number"
                    min="0"
                    step="any"
                    value={qty}
                    onChange={(event) => setQty(event.target.value)}
                    required
                  />
                  <p className={ui.noteText}>Enter 0 if progress is not measured by quantity.</p>
                </Field>
                <Field>
                  <FieldLabel htmlFor="task-unit">Unit</FieldLabel>
                  <Input id="task-unit" value={unit} maxLength={20} onChange={(event) => setUnit(event.target.value)} />
                </Field>
              </div>
          </>
        )}
        <div className={ui.twoFields}>
          <Field>
            <FieldLabel htmlFor="task-priority">Priority</FieldLabel>
            <select
              id="task-priority"
              className={ui.nativeSelect}
              value={priority}
              onChange={(event) => setPriority(event.target.value as TaskPriority)}
            >
              {TASK_PRIORITIES.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
          </Field>
          {summary ? null : (
            <Field>
              <FieldLabel htmlFor="task-status">Status</FieldLabel>
              <select
                id="task-status"
                className={ui.nativeSelect}
                value={status}
                onChange={(event) => setStatus(event.target.value as TaskStatus)}
              >
                {TASK_STATUSES.map((option) => (
                  <option key={option.value} value={option.value}>
                    {option.label}
                  </option>
                ))}
              </select>
            </Field>
          )}
        </div>
        <Field>
          <FieldLabel htmlFor="task-notes">Notes</FieldLabel>
          <Textarea id="task-notes" value={notes} onChange={(event) => setNotes(event.target.value)} maxLength={4000} />
        </Field>
        {error ? <FieldError>{error}</FieldError> : null}
      </FieldGroup>
      <DialogFooter>
        <Button type="button" variant="outline" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" disabled={save.isPending || !name.trim()}>
          {save.isPending ? <Loader2 className={ui.iconSpin} /> : null}
          {task ? "Save changes" : "Add task"}
        </Button>
      </DialogFooter>
    </form>
  );
}
