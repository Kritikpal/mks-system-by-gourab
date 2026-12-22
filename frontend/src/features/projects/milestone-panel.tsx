"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Loader2 } from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { Task, TaskInput } from "@/lib/api/types";
import { errorMessage, formatDate } from "@/lib/format";
import { ui } from "@/styles/classes";

/** A milestone is a date to reach, not work to report: it is either reached or not. */
export function MilestonePanel({ projectId, task, isLate }: { projectId: number; task: Task; isLate: boolean }) {
  const queryClient = useQueryClient();
  const reached = task.status === "COMPLETED";
  const toggle = useMutation({
    mutationFn: () => {
      const input: TaskInput = {
        name: task.name,
        notes: task.notes,
        milestone: true,
        start: task.start,
        finish: task.finish,
        qty: 0,
        unit: "",
        priority: task.priority,
        status: reached ? "NOT_STARTED" : "COMPLETED",
      };
      return projectsApi.updateTask(projectId, task.id, input);
    },
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.tasks(projectId) }),
        queryClient.invalidateQueries({
          queryKey: queryKeys.project(projectId),
        }),
        queryClient.invalidateQueries({
          queryKey: queryKeys.delayedTasks(projectId),
        }),
      ]);
      toast.success(reached ? "Milestone marked as not reached" : "Milestone reached");
    },
    onError: (failure) => toast.error(errorMessage(failure)),
  });

  const reachedText = task.actualFinish ? `Reached on ${formatDate(task.actualFinish)}` : "Reached";
  const state = reached ? reachedText : isLate ? "Not reached, date has passed" : "Not reached yet";
  return (
    <section className={ui.sidePanel}>
      <div className={ui.rowBaseline}>
        <h2 className={ui.sectionTitle}>Milestone</h2>
        <span className={ui.noteText}>A key date. It does not count towards progress.</span>
      </div>
      <div className={ui.progressFigures}>
        <span className={ui.bigNumber}>{formatDate(task.start)}</span>
        <span className={reached ? ui.successText : isLate ? ui.errorText : ui.muted}>{state}</span>
      </div>
      <div className={ui.milestoneActions}>
        <Button variant={reached ? "outline" : "default"} disabled={toggle.isPending} onClick={() => toggle.mutate()}>
          {toggle.isPending ? <Loader2 className={ui.iconSpin} /> : null}
          {reached ? "Mark as not reached" : "Mark as reached"}
        </Button>
      </div>
    </section>
  );
}
