"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Loader2, Send } from "lucide-react";
import { useState, type FormEvent } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Field, FieldError, FieldLabel } from "@/components/ui/field";
import { Textarea } from "@/components/ui/textarea";
import { projectsApi } from "@/lib/api/endpoints";
import type { DelayedTask } from "@/lib/api/types";
import { errorMessage } from "@/lib/format";
import { ui } from "@/styles/classes";

const NOTE_MAX = 500;

type Props = {
  projectId: number;
  projectTitle: string;
  tasks: DelayedTask[];
  open: boolean;
  onClose: (sent?: boolean) => void;
};

export function NotifyDelayDialog({ projectId, projectTitle, tasks, open, onClose }: Props) {
  return (
    <Dialog open={open && tasks.length > 0} onOpenChange={(next) => (next ? undefined : onClose(false))}>
      <DialogContent className={ui.dialogNarrow}>
        {open && tasks.length > 0 ? (
          <NotifyDelayForm
            projectId={projectId}
            projectTitle={projectTitle}
            tasks={tasks}
            onDone={onClose}
          />
        ) : null}
      </DialogContent>
    </Dialog>
  );
}

function NotifyDelayForm({
  projectId,
  projectTitle,
  tasks,
  onDone,
}: {
  projectId: number;
  projectTitle: string;
  tasks: DelayedTask[];
  onDone: (sent?: boolean) => void;
}) {
  const queryClient = useQueryClient();
  const [note, setNote] = useState("");
  const [error, setError] = useState<string | null>(null);

  const send = useMutation({
    mutationFn: () =>
      projectsApi.notifyDelayedTasks(
        projectId,
        tasks.map((t) => t.id),
        note,
      ),
    onSuccess: async (result) => {
      await queryClient.invalidateQueries({ queryKey: ["projects"] });
      toast.success(
        result.sent === 1
          ? "Delay notification sent to 1 recipient"
          : `Delay notification sent to ${result.sent} recipients`,
      );
      onDone(true);
    },
    onError: (failure) => setError(errorMessage(failure)),
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    send.mutate();
  }

  return (
    <form onSubmit={handleSubmit} className={ui.formStack}>
      <DialogHeader>
        <DialogTitle>
          {tasks.length === 1 ? "Notify about delayed task" : `Notify about ${tasks.length} delayed tasks`}
        </DialogTitle>
        <DialogDescription>
          {tasks.length === 1
            ? `Emails all assigned vendors and engineers on ${projectTitle} about ${tasks[0].wbs} ${tasks[0].name} (delayed by ${tasks[0].delayDays} ${tasks[0].delayDays === 1 ? "day" : "days"}).`
            : `Emails all assigned vendors and engineers on ${projectTitle} with a combined alert for the ${tasks.length} selected delayed tasks.`}
        </DialogDescription>
      </DialogHeader>
      <Field>
        <FieldLabel htmlFor="delay-notify-note">Note (optional)</FieldLabel>
        <Textarea
          id="delay-notify-note"
          value={note}
          maxLength={NOTE_MAX}
          placeholder="For example: please share a recovery plan or update progress today."
          onChange={(event) => setNote(event.target.value)}
        />
      </Field>
      {error ? <FieldError>{error}</FieldError> : null}
      <DialogFooter>
        <Button type="button" variant="outline" onClick={() => onDone(false)}>
          Cancel
        </Button>
        <Button type="submit" disabled={send.isPending}>
          {send.isPending ? <Loader2 className={ui.iconSpin} /> : <Send className={ui.icon} />}
          Send email
        </Button>
      </DialogFooter>
    </form>
  );
}
