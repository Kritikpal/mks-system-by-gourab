"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Loader2, Send } from "lucide-react";
import { useState, type FormEvent } from "react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Field, FieldError, FieldLabel } from "@/components/ui/field";
import { Textarea } from "@/components/ui/textarea";
import { progressApi } from "@/lib/api/endpoints";
import type { ProgressEntry, ReminderResult } from "@/lib/api/types";
import { errorMessage } from "@/lib/format";
import { ui } from "@/styles/classes";

const NOTE_MAX = 500;

type Props = {
  /** The pending request to remind about; the dialog is closed while this is null. */
  entry: ProgressEntry | null;
  onClose: () => void;
  onSent?: (result: ReminderResult) => void;
};

export function NotifyEngineerDialog({ entry, onClose, onSent }: Props) {
  return (
    <Dialog open={entry !== null} onOpenChange={(open) => (open ? undefined : onClose())}>
      <DialogContent className={ui.dialogNarrow}>
        {entry ? <NotifyForm entry={entry} onDone={onClose} onSent={onSent} /> : null}
      </DialogContent>
    </Dialog>
  );
}

function NotifyForm({
  entry,
  onDone,
  onSent,
}: {
  entry: ProgressEntry;
  onDone: () => void;
  onSent?: (result: ReminderResult) => void;
}) {
  const queryClient = useQueryClient();
  const [note, setNote] = useState("");
  const [error, setError] = useState<string | null>(null);

  const send = useMutation({
    mutationFn: () => progressApi.notifyEngineers(entry.id, note),
    onSuccess: async (result) => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ["progress"] }),
        queryClient.invalidateQueries({ queryKey: ["projects"] }),
      ]);
      onSent?.(result);
      onDone();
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
        <DialogTitle>Notify engineer</DialogTitle>
        <DialogDescription>
          Emails the engineers of {entry.projectTitle} to approve or reject {entry.wbs} {entry.taskName}.
        </DialogDescription>
      </DialogHeader>
      <Field>
        <FieldLabel htmlFor="notify-note">Note (optional)</FieldLabel>
        <Textarea
          id="notify-note"
          value={note}
          maxLength={NOTE_MAX}
          placeholder="For example: the vendor is waiting to start the next stage."
          onChange={(event) => setNote(event.target.value)}
        />
      </Field>
      {error ? <FieldError>{error}</FieldError> : null}
      <DialogFooter>
        <Button type="button" variant="outline" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" disabled={send.isPending}>
          {send.isPending ? <Loader2 className={ui.iconSpin} /> : <Send className={ui.icon} />}
          Send reminder
        </Button>
      </DialogFooter>
    </form>
  );
}
