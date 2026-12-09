"use client";

import { useQuery } from "@tanstack/react-query";
import { Eye, FileUp, Pencil, Plus, Trash2, Users } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { PageHeader } from "@/components/layout/page-header";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { ImportDialog } from "@/features/imports/import-dialog";
import { ROUTES } from "@/config/routes";
import { AssignDialog } from "@/features/projects/assign-dialog";
import { DeleteProjectDialog } from "@/features/projects/delete-project-dialog";
import { ProjectFormDialog } from "@/features/projects/project-form-dialog";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { Project } from "@/lib/api/types";
import { formatDate } from "@/lib/format";
import { ui } from "@/styles/classes";

const COLUMNS = 5;

export function ProjectsView() {
  const projects = useQuery({ queryKey: queryKeys.projects, queryFn: projectsApi.list });
  const [creating, setCreating] = useState(false);
  const [importing, setImporting] = useState(false);
  const [editing, setEditing] = useState<Project | null>(null);
  const [assigning, setAssigning] = useState<Project | null>(null);
  const [deleting, setDeleting] = useState<Project | null>(null);

  return (
    <div className={ui.page}>
      <PageHeader
        title="Projects"
        description="Create projects, import their schedules and choose who works on them."
        actions={
          <>
            <Button variant="outline" onClick={() => setImporting(true)}>
              <FileUp className={ui.icon} />
              Import schedule
            </Button>
            <Button onClick={() => setCreating(true)}>
              <Plus className={ui.icon} />
              New project
            </Button>
          </>
        }
      />
      <Card className={ui.tableCard}>
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Title</TableHead>
              <TableHead>Start</TableHead>
              <TableHead>Finish</TableHead>
              <TableHead>Tasks</TableHead>
              <TableHead className={ui.actions}>Actions</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {projects.isPending ? <LoadingRows columns={COLUMNS} /> : null}
            {projects.isError ? <ErrorRow columns={COLUMNS} error={projects.error} /> : null}
            {projects.data?.length === 0 ? (
              <EmptyRow columns={COLUMNS} message="No projects yet. Create one, or import a schedule." />
            ) : null}
            {projects.data?.map((project) => (
              <TableRow key={project.id}>
                <TableCell>
                  <Link href={ROUTES.project(project.id)} className={ui.link}>
                    {project.title}
                  </Link>
                </TableCell>
                <TableCell className={ui.tableCellMuted}>{formatDate(project.startDate)}</TableCell>
                <TableCell className={ui.tableCellMuted}>{formatDate(project.finishDate)}</TableCell>
                <TableCell>{project.taskCount}</TableCell>
                <TableCell>
                  <div className={ui.actions}>
                    <Button variant="ghost" size="icon" aria-label="Open project" nativeButton={false} render={<Link href={ROUTES.project(project.id)} />}>
                      <Eye className={ui.icon} />
                    </Button>
                    <Button variant="ghost" size="icon" aria-label="Assign people" onClick={() => setAssigning(project)}>
                      <Users className={ui.icon} />
                    </Button>
                    <Button variant="ghost" size="icon" aria-label="Edit project" onClick={() => setEditing(project)}>
                      <Pencil className={ui.icon} />
                    </Button>
                    <Button variant="ghost" size="icon" aria-label="Delete project" onClick={() => setDeleting(project)}>
                      <Trash2 className={ui.icon} />
                    </Button>
                  </div>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </Card>
      <ImportDialog open={importing} onOpenChange={setImporting} />
      <ProjectFormDialog open={creating} onOpenChange={setCreating} />
      <ProjectFormDialog key={editing?.id} project={editing ?? undefined} open={editing !== null} onOpenChange={(open) => (open ? undefined : setEditing(null))} />
      <AssignDialog project={assigning} onClose={() => setAssigning(null)} />
      <DeleteProjectDialog project={deleting} onClose={() => setDeleting(null)} />
    </div>
  );
}
