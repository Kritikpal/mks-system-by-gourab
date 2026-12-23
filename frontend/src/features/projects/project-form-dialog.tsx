"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Loader2 } from "lucide-react";
import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Field, FieldError, FieldGroup, FieldLabel } from "@/components/ui/field";
import { Input } from "@/components/ui/input";
import { ROUTES } from "@/config/routes";
import { DeleteProjectDialog } from "@/features/projects/delete-project-dialog";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { Project, ProjectStatus } from "@/lib/api/types";
import { errorMessage, formatDate, fromDateInput, toCrore, toDateInput } from "@/lib/format";
import { PROJECT_STATUSES } from "@/lib/labels";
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
  const router = useRouter();
  const [deleting, setDeleting] = useState(false);
  const [title, setTitle] = useState(project?.title ?? "");
  const [startDate, setStartDate] = useState(toDateInput(project?.startDate ?? null));
  const [status, setStatus] = useState<ProjectStatus>(project?.status ?? "PLANNING");
  const [agreementNo, setAgreementNo] = useState(project?.agreementNo ?? "");
  const [agreementAmount, setAgreementAmount] = useState(project?.agreementAmountCr?.toString() ?? "");
  const [executedAmount, setExecutedAmount] = useState(project?.executedAmountCr?.toString() ?? "");
  const [error, setError] = useState<string | null>(null);

  const save = useMutation({
    mutationFn: () => {
      const input = {
        title: title.trim(),
        startDate: fromDateInput(startDate, project?.startDate ?? null),
        status,
        agreementNo: agreementNo.trim() || null,
        agreementAmountCr: toCrore(agreementAmount),
        executedAmountCr: toCrore(executedAmount),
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
    save.mutate();
  }

  return (
    <form onSubmit={handleSubmit} className={ui.formStack}>
      <DialogHeader>
        <DialogTitle>{project ? "Edit project" : "New project"}</DialogTitle>
        <DialogDescription>
          {project
            ? "Changes the title, dates, status, cost and agreement. Tasks and the team stay as they are."
            : "Creates an empty project. You add its tasks and team from the project page."}
        </DialogDescription>
      </DialogHeader>
      <FieldGroup className={ui.dialogFields}>
        <Field>
          <FieldLabel htmlFor="project-title">Title</FieldLabel>
          <Input id="project-title" value={title} onChange={(event) => setTitle(event.target.value)} required />
        </Field>
        <Field>
          <FieldLabel htmlFor="project-start">Date of commencement</FieldLabel>
          <Input id="project-start" type="date" value={startDate} onChange={(event) => setStartDate(event.target.value)} />
          <p className={ui.noteText}>
            {project ? "Moving the start date does not move the tasks." : "Optional. You can set it later."}
          </p>
        </Field>
        <Field>
          <FieldLabel htmlFor="project-status">Status</FieldLabel>
          <select
            id="project-status"
            className={ui.nativeSelect}
            value={status}
            onChange={(event) => setStatus(event.target.value as ProjectStatus)}
          >
            {PROJECT_STATUSES.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </Field>
        <Field>
          <FieldLabel htmlFor="project-agreement">Agreement no.</FieldLabel>
          <Input
            id="project-agreement"
            value={agreementNo}
            maxLength={200}
            placeholder="e.g. 01/EPC/2023-24 Dt: 11.09.2023"
            onChange={(event) => setAgreementNo(event.target.value)}
          />
        </Field>
        <Field>
          <FieldLabel htmlFor="project-agreement-amount">Agreement amount (₹ crore)</FieldLabel>
          <Input
            id="project-agreement-amount"
            type="number"
            inputMode="decimal"
            min="0"
            step="0.01"
            placeholder="e.g. 62.99"
            value={agreementAmount}
            onChange={(event) => setAgreementAmount(event.target.value)}
          />
        </Field>
        <Field>
          <FieldLabel htmlFor="project-executed-amount">Executed amount (₹ crore)</FieldLabel>
          <Input
            id="project-executed-amount"
            type="number"
            inputMode="decimal"
            min="0"
            step="0.01"
            placeholder="e.g. 9.5"
            value={executedAmount}
            onChange={(event) => setExecutedAmount(event.target.value)}
          />
        </Field>
        {project ? (
          <dl className={ui.dialogFacts}>
            <div>
              <dt className={ui.figureLabel}>Finish date</dt>
              <dd className={ui.factValue}>{formatDate(project.finishDate)}</dd>
            </div>
            <div>
              <dt className={ui.figureLabel}>Set by</dt>
              <dd className={ui.factValue}>Latest task finish</dd>
            </div>
          </dl>
        ) : (
          <p className={ui.noteText}>The finish date is not entered here. It follows the latest task finish.</p>
        )}
        {error ? <FieldError>{error}</FieldError> : null}
      </FieldGroup>
      <DialogFooter className={project ? ui.dialogFooterSplit : undefined}>
        {project ? (
          <Button type="button" variant="outline" className={ui.dangerButton} onClick={() => setDeleting(true)}>
            Delete project
          </Button>
        ) : null}
        <div className={ui.tools}>
          <Button type="button" variant="outline" onClick={onDone}>
            Cancel
          </Button>
          <Button type="submit" disabled={save.isPending || !title.trim()}>
            {save.isPending ? <Loader2 className={ui.iconSpin} /> : null}
            {project ? "Save changes" : "Create project"}
          </Button>
        </div>
      </DialogFooter>
      <DeleteProjectDialog
        project={deleting && project ? project : null}
        onClose={() => setDeleting(false)}
        onDeleted={() => {
          onDone();
          router.push(ROUTES.projects);
        }}
      />
    </form>
  );
}
