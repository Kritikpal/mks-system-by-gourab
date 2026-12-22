"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useParams } from "next/navigation";
import { useState } from "react";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { ROUTES } from "@/config/routes";
import { NotifyEngineerDialog } from "@/features/progress/notify-engineer-dialog";
import { MilestonePanel } from "@/features/projects/milestone-panel";
import { NotifyDelayDialog } from "@/features/projects/notify-delay-dialog";
import { PendingRequestDialog } from "@/features/projects/pending-request-dialog";
import { TaskAssignDialog } from "@/features/projects/task-assign-dialog";
import { TaskFormDialog, type TaskFormTarget } from "@/features/projects/task-form-dialog";
import { TaskHistory } from "@/features/projects/task-history";
import { progressApi, projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { ProgressEntry, Task } from "@/lib/api/types";
import { errorMessage, formatDate, formatDayMonth, plural } from "@/lib/format";
import { TASK_PRIORITIES, TASK_STATUSES, labelOf } from "@/lib/labels";
import { daysSince } from "@/lib/schedule";
import { ui } from "@/styles/classes";

export function TaskDetailView() {
  const params = useParams<{ id: string; taskId: string }>();
  const projectId = Number(params.id);
  const taskId = Number(params.taskId);
  const enabled = Number.isFinite(projectId) && Number.isFinite(taskId);

  const project = useQuery({
    queryKey: queryKeys.project(projectId),
    queryFn: () => projectsApi.get(projectId),
    enabled,
  });
  const tasks = useQuery({
    queryKey: queryKeys.tasks(projectId),
    queryFn: () => projectsApi.tasks(projectId),
    enabled,
  });
  const progress = useQuery({
    queryKey: queryKeys.progress(undefined, projectId),
    queryFn: () => progressApi.list(undefined, projectId),
    enabled,
  });
  const notices = useQuery({
    queryKey: queryKeys.taskNotifications(projectId, taskId),
    queryFn: () => projectsApi.taskNotifications(projectId, taskId),
    enabled,
  });
  const delayed = useQuery({
    queryKey: queryKeys.delayedTasks(projectId),
    queryFn: () => projectsApi.delayedTasks(projectId),
    enabled,
  });

  const [form, setForm] = useState<TaskFormTarget | null>(null);
  const [assigning, setAssigning] = useState(false);
  const [notifyingDelay, setNotifyingDelay] = useState(false);
  const [viewing, setViewing] = useState<ProgressEntry | null>(null);
  const [reminding, setReminding] = useState<ProgressEntry | null>(null);

  const failure = project.error ?? tasks.error;
  if (failure || !enabled) {
    return (
      <div className={ui.page}>
        <p className={ui.muted}>{failure ? errorMessage(failure) : "Task not found."}</p>
      </div>
    );
  }
  if (!project.data || !tasks.data) {
    return (
      <div className={ui.page}>
        <Skeleton className={ui.skeletonBlock} />
      </div>
    );
  }

  const task = tasks.data.find((each) => each.id === taskId);
  if (!task) {
    return (
      <div className={ui.page}>
        <p className={ui.muted}>Task not found.</p>
        <div>
          <Link href={ROUTES.project(projectId)} className={ui.link}>
            Back to {project.data.title}
          </Link>
        </div>
      </div>
    );
  }

  const parent = tasks.data.find((each) => each.id === task.parentId);
  const late = delayed.data?.find((each) => each.id === task.id);
  const entries = (progress.data ?? []).filter((entry) => entry.taskId === task.id);
  const pending = task.pendingRequest ?? entries.find((entry) => entry.status === "PENDING") ?? null;

  return (
    <div className={ui.page}>
      <header>
        <nav aria-label="Breadcrumb" className={ui.breadcrumb}>
          <Link href={ROUTES.projects} className={ui.link}>
            Projects
          </Link>{" "}
          /{" "}
          <Link href={ROUTES.project(projectId)} className={ui.link}>
            {project.data.title}
          </Link>{" "}
          / {parent ? `${parent.name} / ` : ""}
          {task.wbs}
        </nav>
        <div className={ui.detailHeader}>
          <div className={ui.detailTitle}>
            <h1 className={ui.pageTitle}>{task.name}</h1>
            {task.isMilestone ? <span className={`${ui.chip} ${ui.chipGrey}`}>Milestone</span> : null}
            {late ? <span className={`${ui.chip} ${ui.chipRed}`}>{plural(late.delayDays, "day")} late</span> : null}
            {task.priority === "NORMAL" ? null : (
              <span className={`${ui.chip} ${ui.chipGrey}`}>{labelOf(TASK_PRIORITIES, task.priority)} priority</span>
            )}
          </div>
          <div className={ui.tools}>
            {late && task.assigneeId ? (
              <Button variant="outline" onClick={() => setNotifyingDelay(true)}>
                Notify vendor of delay
              </Button>
            ) : null}
            {task.isMilestone || task.isSummary ? null : (
              <Button variant="outline" onClick={() => setAssigning(true)}>
                Assign
              </Button>
            )}
            {task.isMilestone ? null : (
              <Button variant="outline" onClick={() => setForm({ mode: "create", parent: task })}>
                Add subtask
              </Button>
            )}
            <Button onClick={() => setForm({ mode: "edit", task })}>Edit task</Button>
          </div>
        </div>
      </header>
      <div className={ui.detailColumns}>
        <div className={ui.detailMain}>
          {task.isMilestone ? (
            <MilestonePanel projectId={projectId} task={task} isLate={late !== undefined} />
          ) : (
            <TaskProgress task={task} pending={pending} />
          )}
          {task.isMilestone ? null : task.isSummary ? (
            <Subtasks projectId={projectId} task={task} all={tasks.data} />
          ) : progress.isError ? (
            <p className={ui.errorText}>{errorMessage(progress.error)}</p>
          ) : progress.isPending ? (
            <Skeleton className={ui.skeletonBlock} />
          ) : (
            <TaskHistory task={task} entries={entries} notices={notices.data ?? []} />
          )}
        </div>
        <div className={ui.detailSide}>
          {pending ? (
            <section className={`${ui.sidePanel} ${ui.pendingPanel}`}>
              <h2 className={ui.sectionTitle}>Request awaiting approval</h2>
              <p className={ui.sideText}>
                {task.qty > 0 ? `${pending.doneQty.toLocaleString()} ${task.unit}`.trim() : "An update"} reported by{" "}
                {pending.updatedBy} on {formatDayMonth(pending.receivedAt)}
                {pending.attachments.length > 0 ? `, with ${plural(pending.attachments.length, "file")}` : ""}.
              </p>
              <p className={ui.sideNote}>
                Waiting {plural(daysSince(pending.receivedAt), "day")}.
                {pending.lastRemindedAt ? ` Last reminder sent on ${formatDayMonth(pending.lastRemindedAt)}.` : ""}
              </p>
              <div className={ui.sideActions}>
                <Button onClick={() => setReminding(pending)}>Remind engineer</Button>
                <Button variant="outline" onClick={() => setViewing(pending)}>
                  View request
                </Button>
              </div>
            </section>
          ) : null}
          <section className={ui.sidePanel}>
            <h2 className={ui.sectionTitle}>Details</h2>
            <dl className={ui.detailFacts}>
              {task.isMilestone || task.isSummary ? null : (
                <>
                  <Fact label="Vendor" value={task.assigneeName ?? "Not assigned"} />
                  <Fact label="Engineer" value={task.engineerName ?? "Not assigned"} />
                </>
              )}
              <Fact label={task.isMilestone ? "Date" : "Start"} value={formatDate(task.start)} />
              {task.isMilestone ? null : (
                <Fact label="Planned finish" value={formatDate(task.finish)} bad={late !== undefined} />
              )}
              {task.durationDays !== null && !task.isMilestone ? (
                <Fact label="Duration" value={plural(task.durationDays, "day")} />
              ) : null}
              {task.qty > 0 ? (
                <Fact label="Quantity" value={`${task.qty.toLocaleString()} ${task.unit}`.trim()} />
              ) : null}
              <Fact label="Status" value={labelOf(TASK_STATUSES, task.status)} />
              <Fact label="WBS" value={task.wbs} />
            </dl>
          </section>
          {task.notes ? (
            <section className={ui.sidePanel}>
              <h2 className={ui.sectionTitle}>Notes</h2>
              <p className={ui.sideTextPre}>{task.notes}</p>
            </section>
          ) : null}
        </div>
      </div>
      <TaskFormDialog
        key={form?.mode ?? "closed"}
        projectId={projectId}
        target={form}
        onClose={() => setForm(null)}
      />
      <TaskAssignDialog projectId={projectId} task={assigning ? task : null} onClose={() => setAssigning(false)} />
      <NotifyDelayDialog
        projectId={projectId}
        projectTitle={project.data.title}
        tasks={late ? [late] : []}
        open={notifyingDelay}
        onClose={() => setNotifyingDelay(false)}
      />
      <PendingRequestDialog
        entry={viewing}
        onClose={() => setViewing(null)}
        onNotify={(entry) => {
          setViewing(null);
          setReminding(entry);
        }}
      />
      <NotifyEngineerDialog
        key={reminding?.id}
        entries={reminding ? [reminding] : []}
        onClose={() => setReminding(null)}
      />
    </div>
  );
}

function Fact({ label, value, bad }: { label: string; value: string; bad?: boolean }) {
  return (
    <div>
      <dt className={ui.figureLabel}>{label}</dt>
      <dd className={bad ? ui.factBad : ui.factValue}>{value}</dd>
    </div>
  );
}

function TaskProgress({ task, pending }: { task: Task; pending: ProgressEntry | null }) {
  const measured = task.qty > 0;
  const amount = (value: number) => `${value.toLocaleString()} ${task.unit}`.trim();
  const done = measured ? Math.min(100, (task.doneQty / task.qty) * 100) : task.percentComplete;
  const waiting = measured && pending ? Math.min(100 - done, (pending.doneQty / task.qty) * 100) : 0;
  return (
    <section className={ui.sidePanel}>
      <div className={ui.rowBaseline}>
        <h2 className={ui.sectionTitle}>Progress</h2>
        <span className={ui.noteText}>
          {task.isSummary ? "Worked out from its subtasks" : "Counts approved reports only"}
        </span>
      </div>
      <div className={ui.progressFigures}>
        <span className={ui.bigNumber}>{Math.round(task.percentComplete)}%</span>
        {measured ? (
          <>
            <span>
              {amount(task.doneQty)} of {amount(task.qty)} done
            </span>
            <span className={ui.muted}>
              {amount(Math.max(0, task.qty - task.doneQty))} remaining
              {pending ? `, ${amount(pending.doneQty)} awaiting approval` : ""}
            </span>
          </>
        ) : null}
      </div>
      <div
        className={ui.progressTrack}
        role="img"
        aria-label={`${Math.round(done)} percent approved${waiting ? `, ${Math.round(waiting)} percent awaiting approval` : ""}`}
      >
        <div className={ui.progressDone} style={{ width: `${done}%` }} />
        {waiting > 0 ? <div className={ui.progressWaiting} style={{ width: `${waiting}%` }} /> : null}
      </div>
      {measured ? (
        <div className={ui.progressLegend}>
          <span className={ui.legendItem}>
            <span className={ui.legendDone} />
            Approved {amount(task.doneQty)}
          </span>
          {pending ? (
            <span className={ui.legendItem}>
              <span className={ui.legendWaiting} />
              Awaiting approval {amount(pending.doneQty)}
            </span>
          ) : null}
        </div>
      ) : null}
    </section>
  );
}

function Subtasks({ projectId, task, all }: { projectId: number; task: Task; all: Task[] }) {
  const children = all.filter((each) => each.parentId === task.id);
  return (
    <section className={ui.panel}>
      <div className={ui.panelHeading}>
        <h2 className={ui.sectionTitle}>Subtasks</h2>
      </div>
      <ol className={ui.historyList}>
        {children.map((child) => (
          <li key={child.id} className={ui.historyItem}>
            <div className={ui.historyDate}>{child.wbs}</div>
            <div className={ui.historyBody}>
              <div className={ui.historyHead}>
                <Link href={ROUTES.projectTask(projectId, child.id)} className={ui.link}>
                  {child.name}
                </Link>
                <span className={ui.muted}>
                  {child.isMilestone
                    ? child.status === "COMPLETED"
                      ? "Reached"
                      : "Not reached"
                    : `${Math.round(child.percentComplete)}%`}
                </span>
              </div>
              <p className={ui.historyLine}>
                {child.isMilestone
                  ? `Milestone on ${formatDate(child.start)}`
                  : `${formatDate(child.start)} to ${formatDate(child.finish)}`}
                {child.assigneeName ? `, ${child.assigneeName}` : ""}
              </p>
            </div>
          </li>
        ))}
      </ol>
    </section>
  );
}
