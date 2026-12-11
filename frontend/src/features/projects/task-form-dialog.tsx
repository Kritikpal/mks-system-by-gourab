"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Loader2 } from "lucide-react";
import { useState, type FormEvent } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Field, FieldError, FieldGroup, FieldLabel } from "@/components/ui/field";
import { Input } from "@/components/ui/input";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { Task } from "@/lib/api/types";
import { errorMessage, fromDateInput, toDateInput } from "@/lib/format";
import { ui } from "@/styles/classes";

type Props = {
  projectId: number;
  /** The task being edited; the dialog is closed while this is null. */
  task: Task | null;
  onClose: () => void;
};

export function TaskFormDialog({ projectId, task, onClose }: Props) {
  return (
    <Dialog open={task !== null} onOpenChange={(open) => (open ? undefined : onClose())}>
      <DialogContent className={ui.dialogNarrow}>
        {task ? <TaskForm projectId={projectId} task={task} onDone={onClose} /> : null}
      </DialogContent>
    </Dialog>
  );
}

function TaskForm({ projectId, task, onDone }: { projectId: number; task: Task; onDone: () => void }) {
  const queryClient = useQueryClient();
  const [name, setName] = useState(task.name);
  const [start, setStart] = useState(toDateInput(task.start));
  const [finish, setFinish] = useState(toDateInput(task.finish));
  const [qty, setQty] = useState(String(task.qty));
  const [unit, setUnit] = useState(task.unit);
  const [error, setError] = useState<string | null>(null);

  const save = useMutation({
    mutationFn: () =>
      projectsApi.updateTask(projectId, task.id, {
        name: name.trim(),
        start: fromDateInput(start, task.start),
        finish: fromDateInput(finish, task.finish),
        qty: Number(qty),
        unit: unit.trim(),
      }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.tasks(projectId) });
      toast.success("Task updated");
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
    if (!Number.isFinite(Number(qty)) || Number(qty) < 0) {
      setError("Quantity must be zero or more.");
      return;
    }
    save.mutate();
  }

  return (
    <form onSubmit={handleSubmit} className={ui.formStack}>
      <DialogHeader>
        <DialogTitle>Edit task {task.wbs}</DialogTitle>
        <DialogDescription>
          {task.isSummary
            ? "Phases can only be renamed; their dates and progress come from their subtasks."
            : "Changes the task directly. Importing the schedule file again overwrites these changes."}
        </DialogDescription>
      </DialogHeader>
      <FieldGroup>
        <Field>
          <FieldLabel htmlFor="task-name">Name</FieldLabel>
          <Input id="task-name" value={name} onChange={(event) => setName(event.target.value)} required />
        </Field>
        {task.isSummary ? null : (
          <>
            <Field>
              <FieldLabel htmlFor="task-start">Start date</FieldLabel>
              <Input id="task-start" type="date" value={start} onChange={(event) => setStart(event.target.value)} />
            </Field>
            <Field>
              <FieldLabel htmlFor="task-finish">Finish date</FieldLabel>
              <Input id="task-finish" type="date" value={finish} onChange={(event) => setFinish(event.target.value)} />
            </Field>
            <Field>
              <FieldLabel htmlFor="task-qty">Quantity</FieldLabel>
              <Input id="task-qty" type="number" min="0" step="any" value={qty} onChange={(event) => setQty(event.target.value)} required />
            </Field>
            <Field>
              <FieldLabel htmlFor="task-unit">Unit</FieldLabel>
              <Input id="task-unit" value={unit} maxLength={20} onChange={(event) => setUnit(event.target.value)} />
            </Field>
          </>
        )}
        {error ? <FieldError>{error}</FieldError> : null}
      </FieldGroup>
      <DialogFooter>
        <Button type="button" variant="outline" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" disabled={save.isPending || !name.trim()}>
          {save.isPending ? <Loader2 className={ui.iconSpin} /> : null}
          Save changes
        </Button>
      </DialogFooter>
    </form>
  );
}
