"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Loader2 } from "lucide-react";
import { useState, type FormEvent } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Field, FieldError, FieldGroup, FieldLabel } from "@/components/ui/field";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { Account, Task } from "@/lib/api/types";
import { errorMessage } from "@/lib/format";
import { ui } from "@/styles/classes";

type Props = {
  projectId: number;
  /** The dialog is closed while this is null. */
  task: Task | null;
  onClose: () => void;
};

/** Picks the one vendor and one engineer of a task, from the project's team. */
export function TaskAssignDialog({ projectId, task, onClose }: Props) {
  return (
    <Dialog open={task !== null} onOpenChange={(open) => (open ? undefined : onClose())}>
      <DialogContent className={ui.dialogNarrow}>
        {task ? <AssignForm key={task.id} projectId={projectId} task={task} onDone={onClose} /> : null}
      </DialogContent>
    </Dialog>
  );
}

function AssignForm({ projectId, task, onDone }: { projectId: number; task: Task; onDone: () => void }) {
  const queryClient = useQueryClient();
  const team = useQuery({ queryKey: queryKeys.assignments(projectId), queryFn: () => projectsApi.assignments(projectId) });
  const [vendorId, setVendorId] = useState(task.assigneeId ? String(task.assigneeId) : "");
  const [engineerId, setEngineerId] = useState(task.engineerId ? String(task.engineerId) : "");
  const [error, setError] = useState<string | null>(null);

  const save = useMutation({
    mutationFn: () =>
      projectsApi.assignTask(projectId, task.id, {
        vendorId: vendorId ? Number(vendorId) : null,
        engineerId: engineerId ? Number(engineerId) : null,
      }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.tasks(projectId) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.project(projectId) }),
      ]);
      toast.success("Assignment saved");
      onDone();
    },
    onError: (failure) => setError(errorMessage(failure)),
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    save.mutate();
  }

  return (
    <form onSubmit={handleSubmit} className={ui.formStack}>
      <DialogHeader>
        <DialogTitle>
          Assign {task.wbs} {task.name}
        </DialogTitle>
        <DialogDescription>Each task has one vendor, who reports progress, and one engineer.</DialogDescription>
      </DialogHeader>
      <FieldGroup className={ui.dialogFields}>
        <PersonSelect
          id="assign-vendor"
          label="Vendor"
          people={team.data?.vendors ?? []}
          value={vendorId}
          current={task.assigneeName}
          onChange={setVendorId}
        />
        <PersonSelect
          id="assign-engineer"
          label="Engineer"
          people={team.data?.engineers ?? []}
          value={engineerId}
          current={task.engineerName}
          onChange={setEngineerId}
        />
        <p className={ui.noteText}>Only this project&apos;s team is listed. Add others from the Team tab.</p>
        {team.isError ? <FieldError>{errorMessage(team.error)}</FieldError> : null}
        {error ? <FieldError>{error}</FieldError> : null}
      </FieldGroup>
      <DialogFooter>
        <Button type="button" variant="outline" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" disabled={save.isPending || team.isPending}>
          {save.isPending ? <Loader2 className={ui.iconSpin} /> : null}
          Save
        </Button>
      </DialogFooter>
    </form>
  );
}

interface PersonSelectProps {
  id: string;
  label: string;
  people: Account[];
  value: string;
  /** Name of the person assigned now, kept as an option if they have left the team. */
  current: string | null;
  onChange: (value: string) => void;
}

function PersonSelect({ id, label, people, value, current, onChange }: PersonSelectProps) {
  const listed = people.some((person) => String(person.id) === value);
  return (
    <Field>
      <FieldLabel htmlFor={id}>{label}</FieldLabel>
      <select id={id} className={ui.nativeSelect} value={value} onChange={(event) => onChange(event.target.value)}>
        <option value="">Nobody</option>
        {people.map((person) => (
          <option key={person.id} value={person.id}>
            {person.name}
          </option>
        ))}
        {value && !listed ? <option value={value}>{current ?? `User ${value}`} (not on the team)</option> : null}
      </select>
    </Field>
  );
}
