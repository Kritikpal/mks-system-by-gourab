"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { MoreHorizontal } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { toast } from "sonner";
import { ColumnHeaders, type Column } from "@/components/common/column-headers";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { FilterMenu } from "@/components/common/filter-menu";
import { PlanBar } from "@/components/common/plan-bar";
import { PageHeader } from "@/components/layout/page-header";
import { Button } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Input } from "@/components/ui/input";
import { Table, TableBody, TableCell, TableRow } from "@/components/ui/table";
import { ROUTES } from "@/config/routes";
import { AssignDialog } from "@/features/projects/assign-dialog";
import { DeleteProjectDialog } from "@/features/projects/delete-project-dialog";
import { StatusChip } from "@/features/projects/project-chips";
import { ProjectFormDialog } from "@/features/projects/project-form-dialog";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { Project, ProjectStatus } from "@/lib/api/types";
import { errorMessage, formatDate, plural } from "@/lib/format";
import { labelOf, PROJECT_STATUSES } from "@/lib/labels";
import { ui } from "@/styles/classes";

const COLUMNS: Column[] = [
  { label: "Project", width: "28%" },
  { label: "Status", width: "13%" },
  { label: "Progress", width: "20%" },
  { label: "Start", width: "9%" },
  { label: "Finish", width: "9%" },
  { label: "Tasks", width: "6%", numeric: true },
  { label: "Engineer", width: "10%" },
  { label: "Actions", width: "5%", numeric: true },
];
const PAGE_SIZE = 9;

type StatusFilter = ProjectStatus | "ALL";
type Sort = "name" | "finish";

const STATUS_TABS: { value: StatusFilter; label: string }[] = [
  { value: "ALL", label: "All" },
  ...["ACTIVE", "PLANNING", "ON_HOLD", "COMPLETED"].map((value) => ({
    value: value as ProjectStatus,
    label: labelOf(PROJECT_STATUSES, value as ProjectStatus),
  })),
];
const SORTS: { value: Sort; label: string }[] = [
  { value: "name", label: "Name" },
  { value: "finish", label: "Finish date" },
];

function compareBy(sort: Sort): (a: Project, b: Project) => number {
  const byName = (a: Project, b: Project) => a.title.localeCompare(b.title);
  if (sort === "name") {
    return byName;
  }
  const valueOf = (p: Project) => (p.finishDate ? Date.parse(p.finishDate) : Number.POSITIVE_INFINITY);
  return (a, b) => {
    const [first, second] = [valueOf(a), valueOf(b)];
    return first === second ? byName(a, b) : first < second ? -1 : 1;
  };
}

export function ProjectsView() {
  const projects = useQuery({ queryKey: queryKeys.projects, queryFn: projectsApi.list });
  const [status, setStatus] = useState<StatusFilter>("ALL");
  const [text, setText] = useState("");
  const [sort, setSort] = useState<Sort>("name");
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [editing, setEditing] = useState<Project | null>(null);
  const [assigning, setAssigning] = useState<Project | null>(null);
  const [deleting, setDeleting] = useState<Project | null>(null);

  const all = projects.data ?? [];
  const query = text.trim().toLowerCase();
  const matching = all
    .filter((project) => status === "ALL" || project.status === status)
    .filter((project) => [project.title, project.engineerName].some((value) => value?.toLowerCase().includes(query)))
    .sort(compareBy(sort));
  // The list can get shorter while a later page is open, e.g. after deleting a project.
  const current = Math.min(page, Math.max(0, Math.ceil(matching.length / PAGE_SIZE) - 1));
  const from = current * PAGE_SIZE;
  const shown = matching.slice(from, from + PAGE_SIZE);
  const taskTotal = all.reduce((sum, project) => sum + project.taskCount, 0);

  /** Any new filter or order starts again from the first page. */
  function change<T>(set: (value: T) => void) {
    return (value: T) => {
      set(value);
      setPage(0);
    };
  }

  const loadingText = projects.isPending ? "Loading…" : undefined;

  return (
    <div className={ui.page}>
      <PageHeader
        title="Projects"
        description={projects.data ? `${plural(all.length, "project")}, ${plural(taskTotal, "task")}.` : loadingText}
        actions={<Button onClick={() => setCreating(true)}>New project</Button>}
      />
      <section className={ui.panel}>
        <div className={ui.listBar}>
          <div className={ui.accountTabList} role="group" aria-label="Filter by status">
            {STATUS_TABS.map((tab) => (
              <button
                key={tab.value}
                type="button"
                className={ui.accountTab}
                aria-current={tab.value === status ? "true" : undefined}
                onClick={() => change(setStatus)(tab.value)}
              >
                {tab.label} {tab.value === "ALL" ? all.length : all.filter((p) => p.status === tab.value).length}
              </button>
            ))}
          </div>
          <div className={ui.listTools}>
            <Input
              type="search"
              className={ui.listFilter}
              aria-label="Filter projects"
              placeholder="Filter by name or engineer"
              value={text}
              onChange={(event) => change(setText)(event.target.value)}
            />
            <FilterMenu
              text={`Sort: ${labelOf(SORTS, sort).toLowerCase()}`}
              value={sort}
              options={SORTS}
              onChange={change(setSort)}
            />
          </div>
        </div>
        <Table className={ui.listTable}>
          <ColumnHeaders columns={COLUMNS} />
          <TableBody>
            {projects.isPending ? <LoadingRows columns={COLUMNS.length} /> : null}
            {projects.isError ? <ErrorRow columns={COLUMNS.length} error={projects.error} /> : null}
            {projects.data && shown.length === 0 ? (
              <EmptyRow
                columns={COLUMNS.length}
                message={all.length === 0 ? "No projects yet. Create one to start planning." : "No projects match the filter."}
              />
            ) : null}
            {shown.map((project) => (
              <TableRow key={project.id}>
                <th scope="row" className={ui.rowHeader}>
                  <Link href={ROUTES.project(project.id)} className={ui.link}>
                    {project.title}
                  </Link>
                </th>
                <TableCell>
                  <StatusChip status={project.status} />
                </TableCell>
                <TableCell>
                  <ProjectProgress project={project} />
                </TableCell>
                <TableCell>{formatDate(project.startDate)}</TableCell>
                <TableCell>{formatDate(project.finishDate)}</TableCell>
                <TableCell className={ui.numeric}>{project.taskCount}</TableCell>
                <TableCell>{project.engineerName}</TableCell>
                <TableCell className={ui.numeric}>
                  <ProjectMenu
                    project={project}
                    onAssign={() => setAssigning(project)}
                    onEdit={() => setEditing(project)}
                    onDelete={() => setDeleting(project)}
                  />
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
        <div className={ui.panelFooter}>
          <span className={ui.noteText}>
            {matching.length > 0 ? `Showing ${from + 1} to ${from + shown.length} of ${matching.length}. ` : ""}
            Bar shows actual, marker shows planned to date.
          </span>
          <div className={ui.tools}>
            <Button variant="outline" size="sm" disabled={current === 0} onClick={() => setPage(current - 1)}>
              Previous
            </Button>
            <Button
              variant="outline"
              size="sm"
              disabled={from + PAGE_SIZE >= matching.length}
              onClick={() => setPage(current + 1)}
            >
              Next
            </Button>
          </div>
        </div>
      </section>
      <ProjectFormDialog open={creating} onOpenChange={setCreating} />
      <ProjectFormDialog
        key={editing?.id}
        project={editing ?? undefined}
        open={editing !== null}
        onOpenChange={(open) => (open ? undefined : setEditing(null))}
      />
      <AssignDialog project={assigning} onClose={() => setAssigning(null)} />
      <DeleteProjectDialog project={deleting} onClose={() => setDeleting(null)} />
    </div>
  );
}

function ProjectProgress({ project }: { project: Project }) {
  const notStarted = project.health === "NOT_STARTED";
  return (
    <div className={ui.planCell}>
      <PlanBar percent={project.percent} planned={notStarted ? undefined : project.plannedPercent} />
      <span className={ui.planText}>
        {notStarted ? "Not started" : `${project.percent}% of ${project.plannedPercent}%`}
      </span>
    </div>
  );
}

interface MenuProps {
  project: Project;
  onAssign: () => void;
  onEdit: () => void;
  onDelete: () => void;
}

function ProjectMenu({ project, onAssign, onEdit, onDelete }: MenuProps) {
  const exporting = useMutation({
    mutationFn: projectsApi.exportSchedule,
    onError: (failure) => toast.error(errorMessage(failure)),
  });
  return (
    <DropdownMenu>
      <DropdownMenuTrigger
        render={<Button variant="outline" size="sm" aria-label={`More actions for ${project.title}`} />}
      >
        <MoreHorizontal className={ui.icon} />
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className={ui.menuAuto}>
        <DropdownMenuItem onClick={onAssign}>Assign team</DropdownMenuItem>
        <DropdownMenuItem onClick={onEdit}>Edit project</DropdownMenuItem>
        <DropdownMenuSeparator />
        <DropdownMenuItem disabled={exporting.isPending} onClick={() => exporting.mutate({ project, format: "xlsx" })}>
          Export to Excel
        </DropdownMenuItem>
        <DropdownMenuItem disabled={exporting.isPending} onClick={() => exporting.mutate({ project, format: "xml" })}>
          Export to MS Project
        </DropdownMenuItem>
        <DropdownMenuSeparator />
        <DropdownMenuItem variant="destructive" onClick={onDelete}>
          Delete project
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
