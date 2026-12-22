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
import type { Task } from "@/lib/api/types";
import { errorMessage } from "@/lib/format";
import { ui } from "@/styles/classes";

type Props = {
  projectId: number;
  task: Task | null;
  /** How many tasks sit under it (shown so the admin knows what else goes). */
  subtaskCount: number;
  onClose: () => void;
};

const HISTORY_CONFLICT = 409;

export function DeleteTaskDialog({ projectId, task, subtaskCount, onClose }: Props) {
  return (
    <AlertDialog open={task !== null} onOpenChange={(open) => (open ? undefined : onClose())}>
      <AlertDialogContent>
        {task ? <DeleteBody key={task.id} projectId={projectId} task={task} subtaskCount={subtaskCount} onClose={onClose} /> : null}
      </AlertDialogContent>
    </AlertDialog>
  );
}

function DeleteBody({ projectId, task, subtaskCount, onClose }: { projectId: number; task: Task; subtaskCount: number; onClose: () => void }) {
  const queryClient = useQueryClient();
  const [historyWarning, setHistoryWarning] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const remove = useMutation({
    mutationFn: (force: boolean) => projectsApi.deleteTask(projectId, task.id, force),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.tasks(projectId) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.project(projectId) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.projects }),
        queryClient.invalidateQueries({ queryKey: queryKeys.delayedTasks(projectId) }),
      ]);
      toast.success("Task deleted");
      onClose();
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
        <AlertDialogTitle>
          Delete {task.wbs} “{task.name}”?
        </AlertDialogTitle>
        <AlertDialogDescription>
          {subtaskCount > 0
            ? `This permanently removes the task and its ${subtaskCount} ${subtaskCount === 1 ? "subtask" : "subtasks"}. `
            : "This permanently removes the task. "}
          It cannot be undone.
        </AlertDialogDescription>
      </AlertDialogHeader>
      {historyWarning ? <p className={ui.errorText}>{historyWarning}. Delete it all anyway?</p> : null}
      {error ? <p className={ui.errorText}>{error}</p> : null}
      <AlertDialogFooter>
        <AlertDialogCancel>Cancel</AlertDialogCancel>
        <Button variant="destructive" disabled={remove.isPending} onClick={() => remove.mutate(historyWarning !== null)}>
          {remove.isPending ? <Loader2 className={ui.iconSpin} /> : null}
          {historyWarning ? "Delete everything" : "Delete task"}
        </Button>
      </AlertDialogFooter>
    </>
  );
}
