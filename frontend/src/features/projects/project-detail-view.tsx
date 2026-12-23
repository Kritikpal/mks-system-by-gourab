"use client";

import { useQuery } from "@tanstack/react-query";
import { ChevronDown, Info } from "lucide-react";
import Link from "next/link";
import { useParams, useSearchParams } from "next/navigation";
import { useState, type ReactNode } from "react";
import { PlanBar } from "@/components/common/plan-bar";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import { ROUTES } from "@/config/routes";
import { AssignDialog } from "@/features/projects/assign-dialog";
import { DelayedTasksTable } from "@/features/projects/delayed-tasks-table";
import { ProjectApprovals } from "@/features/projects/project-approvals";
import { StatusChip } from "@/features/projects/project-chips";
import { ProjectFormDialog } from "@/features/projects/project-form-dialog";
import { ProjectTeam } from "@/features/projects/project-team";
import { TaskFormDialog } from "@/features/projects/task-form-dialog";
import { TaskTable } from "@/features/projects/task-table";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { Project } from "@/lib/api/types";
import { crore, errorMessage, formatDate } from "@/lib/format";
import { ui } from "@/styles/classes";

type Tab = "tasks" | "delayed" | "approvals" | "team";

function tabsOf(project: Project): { value: Tab; label: string; count: number }[] {
  return [
    { value: "tasks", label: "Tasks", count: project.taskCount },
    { value: "delayed", label: "Delayed", count: project.delayedCount },
    { value: "approvals", label: "Approvals", count: project.pendingCount },
    { value: "team", label: "Team", count: project.memberCount },
  ];
}

export function ProjectDetailView() {
  const id = Number(useParams<{ id: string }>().id);
  const requestedTab = useSearchParams().get("tab");
  const enabled = Number.isFinite(id);
  const project = useQuery({ queryKey: queryKeys.project(id), queryFn: () => projectsApi.get(id), enabled });
  // The Tasks tab shows this list; the other tabs read units from it.
  const tasks = useQuery({ queryKey: queryKeys.tasks(id), queryFn: () => projectsApi.tasks(id), enabled });
  const [assigning, setAssigning] = useState(false);
  const [editing, setEditing] = useState(false);
  const [addingTask, setAddingTask] = useState(false);

  if (project.isError || !enabled) {
    return (
      <div className={ui.page}>
        <p className={ui.muted}>{project.error ? errorMessage(project.error) : "Project not found."}</p>
        <div>
          <Link href={ROUTES.projects} className={ui.link}>
            Back to projects
          </Link>
        </div>
      </div>
    );
  }
  if (project.isPending) {
    return (
      <div className={ui.page}>
        <Skeleton className={ui.skeletonBlock} />
      </div>
    );
  }

  const data = project.data;
  const tabs = tabsOf(data);
  const current = tabs.find((tab) => tab.value === requestedTab)?.value ?? "tasks";
  return (
    <div className={ui.page}>
      <header>
        <nav aria-label="Breadcrumb" className={ui.breadcrumb}>
          <Link href={ROUTES.projects} className={ui.link}>
            Projects
          </Link>{" "}
          / {data.title}
        </nav>
        <div className={ui.detailHeader}>
          <div className={ui.detailTitle}>
            <h1 className={ui.pageTitle}>{data.title}</h1>
            <StatusChip status={data.status} />
          </div>
          {data.agreementNo || data.startDate ? (
            <p className={ui.muted}>
              {data.agreementNo ? `Agreement ${data.agreementNo}` : null}
              {data.agreementNo && data.startDate ? " · " : null}
              {data.startDate ? `Commenced ${formatDate(data.startDate)}` : null}
            </p>
          ) : null}
          <div className={ui.tools}>
            <Button variant="outline" onClick={() => setEditing(true)}>
              Edit project
            </Button>
            <Button onClick={() => setAddingTask(true)}>Add task</Button>
          </div>
        </div>
      </header>
      <ProjectFigures project={data} />
      <section className={ui.panel}>
        <nav aria-label="Project" className={ui.panelTabs}>
          {tabs.map((tab) => (
            <Link
              key={tab.value}
              href={ROUTES.project(id, tab.value)}
              scroll={false}
              className={ui.accountTab}
              aria-current={tab.value === current ? "page" : undefined}
            >
              {tab.label} {tab.count}
            </Link>
          ))}
        </nav>
        {current === "tasks" ? <TaskTable projectId={id} /> : null}
        {current === "delayed" ? <DelayedTasksTable project={data} /> : null}
        {current === "approvals" ? <ProjectApprovals project={data} tasks={tasks.data ?? []} /> : null}
        {current === "team" ? (
          <ProjectTeam projectId={id} tasks={tasks.data ?? []} onChangeTeam={() => setAssigning(true)} />
        ) : null}
      </section>
      <AssignDialog project={assigning ? data : null} onClose={() => setAssigning(false)} />
      <ProjectFormDialog project={data} open={editing} onOpenChange={setEditing} />
      <TaskFormDialog
        projectId={id}
        target={addingTask ? { mode: "create", parent: null } : null}
        onClose={() => setAddingTask(false)}
      />
    </div>
  );
}

/** Explains the two progress figures, with this project's own numbers. */
function ProgressHelp({ project }: { project: Project }) {
  return (
    <Tooltip>
      <TooltipTrigger className={ui.helpButton} aria-label="How progress is worked out">
        <Info aria-hidden="true" />
      </TooltipTrigger>
      <TooltipContent side="bottom" className={ui.helpTip}>
        <strong>Done {project.percent}%</strong>
        <code className={ui.helpFormula}>Σ (each task's done qty ÷ qty) ÷ number of tasks</code>
        <span>Quantity based. Days do not count. A task without a quantity is 100% once completed.</span>
      </TooltipContent>
    </Tooltip>
  );
}

function ProjectFigures({ project }: { project: Project }) {
  const [isOpen, setOpen] = useState(false);
  return (
    <section className={ui.panel} aria-label="Summary">
      <div className={ui.summaryHead}>
        <div className={ui.summaryProgress}>
          <div className={ui.figureLabelRow}>
            Progress
            <ProgressHelp project={project} />
          </div>
          <p className={ui.figureValue}>{project.percent}%</p>
          <div className={ui.figureBar}>
            <PlanBar percent={project.percent} />
          </div>
        </div>
        <Button
          variant="outline"
          size="sm"
          aria-expanded={isOpen}
          aria-controls="project-figures"
          onClick={() => setOpen((open) => !open)}
        >
          {isOpen ? "Hide details" : "Show details"}
          <ChevronDown aria-hidden="true" className={isOpen ? ui.chevronOpen : undefined} />
        </Button>
      </div>
      {isOpen ? (
        <dl id="project-figures" className={`${ui.figures} border-t`}>
          <Figure label="Delayed tasks">
            {project.delayedCount} <span className={ui.figureNote}>of {project.taskCount}</span>
          </Figure>
          <Figure label="Planned finish">{formatDate(project.finishDate)}</Figure>
          <Figure label="Agreement amount">{crore(project.agreementAmountCr)}</Figure>
          <Figure label="Executed amount">{crore(project.executedAmountCr)}</Figure>
        </dl>
      ) : null}
    </section>
  );
}

function Figure({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div>
      <dt className={ui.figureLabel}>{label}</dt>
      <dd className={ui.figureValue}>{children}</dd>
    </div>
  );
}
