"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Loader2, Send } from "lucide-react";
import { useState, type FormEvent } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Field, FieldError, FieldLabel } from "@/components/ui/field";
import { Textarea } from "@/components/ui/textarea";
import { progressApi } from "@/lib/api/endpoints";
import type { ProgressEntry } from "@/lib/api/types";
import { errorMessage, plural } from "@/lib/format";
import { ui } from "@/styles/classes";

const NOTE_MAX = 500;

type Props = {
  /** The pending requests to remind about; the dialog is closed while there are none. */
  entries: ProgressEntry[];
  onClose: () => void;
  onSent?: () => void;
};

export function NotifyEngineerDialog({ entries, onClose, onSent }: Props) {
  return (
    <Dialog open={entries.length > 0} onOpenChange={(open) => (open ? undefined : onClose())}>
      <DialogContent className={ui.dialogNarrow}>
        {entries.length > 0 ? <NotifyForm entries={entries} onDone={onClose} onSent={onSent} /> : null}
      </DialogContent>
    </Dialog>
  );
}

function NotifyForm({
  entries,
  onDone,
  onSent,
}: {
  entries: ProgressEntry[];
  onDone: () => void;
  onSent?: () => void;
}) {
  const queryClient = useQueryClient();
  const [note, setNote] = useState("");
  /** Reminders that went out before one failed; trying again skips them. */
  const [sentIds, setSentIds] = useState<ReadonlySet<number>>(new Set());
  const [error, setError] = useState<string | null>(null);

  const send = useMutation({
    mutationFn: async () => {
      let recipients = 0;
      for (const entry of entries.filter((each) => !sentIds.has(each.id))) {
        recipients += (await progressApi.notifyEngineers(entry.id, note)).sent;
        setSentIds((current) => new Set([...current, entry.id]));
      }
      return recipients;
    },
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: ["progress"] }),
        queryClient.invalidateQueries({ queryKey: ["projects"] }),
      ]),
    onSuccess: (recipients) => {
      if (recipients > 0) {
        toast.success(`Reminder sent for ${plural(entries.length, "request")}.`);
      } else {
        toast.warning("The reminder was recorded, but no email was sent.");
      }
      onSent?.();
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
          Emails the engineers of {entries[0].projectTitle} to approve or reject{" "}
          {entries.length === 1 ? `${entries[0].wbs} ${entries[0].taskName}` : `the ${entries.length} selected requests`}.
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
