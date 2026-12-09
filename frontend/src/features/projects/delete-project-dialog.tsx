"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Loader2 } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { Button } from "@/components/ui/button";
import { ApiError } from "@/lib/api/client";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { Project } from "@/lib/api/types";
import { errorMessage } from "@/lib/format";
import { ui } from "@/styles/classes";

type Props = {
  project: Project | null;
  onClose: () => void;
  onDeleted?: () => void;
};

const HISTORY_CONFLICT = 409;

export function DeleteProjectDialog({ project, onClose, onDeleted }: Props) {
  return (
    <AlertDialog open={project !== null} onOpenChange={(open) => (open ? undefined : onClose())}>
      <AlertDialogContent>
        {project ? <DeleteBody key={project.id} project={project} onClose={onClose} onDeleted={onDeleted} /> : null}
      </AlertDialogContent>
    </AlertDialog>
  );
}

function DeleteBody({ project, onClose, onDeleted }: { project: Project; onClose: () => void; onDeleted?: () => void }) {
  const queryClient = useQueryClient();
  const [historyWarning, setHistoryWarning] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const remove = useMutation({
    mutationFn: (force: boolean) => projectsApi.remove(project.id, force),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.projects });
      toast.success("Project deleted");
      onClose();
      onDeleted?.();
    },
    onError: (failure) => {
      if (failure instanceof ApiError && failure.status === HISTORY_CONFLICT) {
        setHistoryWarning(failure.message);
      } else {
        setError(errorMessage(failure));
      }
    },
  });

  return (
    <>
      <AlertDialogHeader>
        <AlertDialogTitle>Delete “{project.title}”?</AlertDialogTitle>
        <AlertDialogDescription>
          This permanently removes the project with its tasks, uploaded files and assignments. It cannot be undone.
        </AlertDialogDescription>
      </AlertDialogHeader>
      {historyWarning ? <p className={ui.errorText}>{historyWarning}. Delete it all anyway?</p> : null}
      {error ? <p className={ui.errorText}>{error}</p> : null}
      <AlertDialogFooter>
        <AlertDialogCancel>Cancel</AlertDialogCancel>
        <Button variant="destructive" disabled={remove.isPending} onClick={() => remove.mutate(historyWarning !== null)}>
          {remove.isPending ? <Loader2 className={ui.iconSpin} /> : null}
          {historyWarning ? "Delete everything" : "Delete project"}
        </Button>
      </AlertDialogFooter>
    </>
  );
}
