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
import type { Project } from "@/lib/api/types";
import { errorMessage, fromDateInput, toDateInput } from "@/lib/format";
import { ui } from "@/styles/classes";

type Props = {
  /** The project to edit; leave out to create a new one. */
  project?: Project;
  open: boolean;
  onOpenChange: (open: boolean) => void;
};

export function ProjectFormDialog({ project, open, onOpenChange }: Props) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className={ui.dialogNarrow}>
        <ProjectForm project={project} onDone={() => onOpenChange(false)} />
      </DialogContent>
    </Dialog>
  );
}

function ProjectForm({ project, onDone }: { project?: Project; onDone: () => void }) {
  const queryClient = useQueryClient();
  const [title, setTitle] = useState(project?.title ?? "");
  const [startDate, setStartDate] = useState(toDateInput(project?.startDate ?? null));
  const [finishDate, setFinishDate] = useState(toDateInput(project?.finishDate ?? null));
  const [error, setError] = useState<string | null>(null);

  const save = useMutation({
    mutationFn: () => {
      const input = {
        title: title.trim(),
        startDate: fromDateInput(startDate, project?.startDate ?? null),
        finishDate: fromDateInput(finishDate, project?.finishDate ?? null),
      };
      return project ? projectsApi.update(project.id, input) : projectsApi.create(input);
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.projects });
      toast.success(project ? "Project updated" : "Project created");
      onDone();
    },
    onError: (failure) => setError(errorMessage(failure)),
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    if (finishDate && startDate && finishDate < startDate) {
      setError("The finish date is before the start date.");
      return;
    }
    save.mutate();
  }

  return (
    <form onSubmit={handleSubmit} className={ui.formStack}>
      <DialogHeader>
        <DialogTitle>{project ? "Edit project" : "New project"}</DialogTitle>
        <DialogDescription>
          {project
            ? "Changes the title and dates. Tasks and assigned people stay as they are."
            : "Creates an empty project. Upload a schedule file under Imports to add its tasks."}
        </DialogDescription>
      </DialogHeader>
      <FieldGroup>
        <Field>
          <FieldLabel htmlFor="project-title">Title</FieldLabel>
          <Input id="project-title" value={title} onChange={(event) => setTitle(event.target.value)} required />
        </Field>
        <Field>
          <FieldLabel htmlFor="project-start">Start date</FieldLabel>
          <Input id="project-start" type="date" value={startDate} onChange={(event) => setStartDate(event.target.value)} />
        </Field>
        <Field>
          <FieldLabel htmlFor="project-finish">Finish date</FieldLabel>
          <Input id="project-finish" type="date" value={finishDate} onChange={(event) => setFinishDate(event.target.value)} />
        </Field>
        {error ? <FieldError>{error}</FieldError> : null}
      </FieldGroup>
      <DialogFooter>
        <Button type="button" variant="outline" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" disabled={save.isPending || !title.trim()}>
          {save.isPending ? <Loader2 className={ui.iconSpin} /> : null}
          {project ? "Save changes" : "Create project"}
        </Button>
      </DialogFooter>
    </form>
  );
}
