"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { AlertTriangle, ArrowLeft, CalendarRange, Download, ListTodo, Pencil, Trash2, Upload, Users } from "lucide-react";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useState } from "react";
import { toast } from "sonner";
import { PageHeader } from "@/components/layout/page-header";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { ROUTES } from "@/config/routes";
import { AssignDialog } from "@/features/projects/assign-dialog";
import { DeleteProjectDialog } from "@/features/projects/delete-project-dialog";
import { DelayedTasksTable } from "@/features/projects/delayed-tasks-table";
import { ImportHistoryTable } from "@/features/imports/import-history-table";
import { ImportUploadForm } from "@/features/imports/import-upload-form";
import { ProjectFormDialog } from "@/features/projects/project-form-dialog";
import { TaskTable } from "@/features/projects/task-table";
import { TaskTimeline } from "@/features/projects/task-timeline";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { Account } from "@/lib/api/types";
import { errorMessage, formatDate } from "@/lib/format";
import { ui } from "@/styles/classes";

export function ProjectDetailView() {
  const params = useParams<{ id: string }>();
  const id = Number(params.id);
  const router = useRouter();
  const project = useQuery({ queryKey: queryKeys.project(id), queryFn: () => projectsApi.get(id), enabled: Number.isFinite(id) });
  const assignments = useQuery({ queryKey: queryKeys.assignments(id), queryFn: () => projectsApi.assignments(id), enabled: Number.isFinite(id) });
  const delayedTasks = useQuery({ queryKey: queryKeys.delayedTasks(id), queryFn: () => projectsApi.delayedTasks(id), enabled: Number.isFinite(id) });
  const exporting = useMutation({
    mutationFn: projectsApi.exportSchedule,
    onError: (failure) => toast.error(errorMessage(failure)),
  });
  const [editing, setEditing] = useState(false);
  const [assigning, setAssigning] = useState(false);
  const [deleting, setDeleting] = useState(false);

  if (project.isPending) {
    return (
      <div className={ui.page}>
        <Skeleton className={ui.skeletonBlock} />
      </div>
    );
  }
  if (project.isError) {
    return (
      <div className={ui.page}>
        <p className={ui.muted}>{errorMessage(project.error)}</p>
        <Button variant="outline" nativeButton={false} render={<Link href={ROUTES.projects} />}>
          <ArrowLeft className={ui.icon} />
          Back to projects
        </Button>
      </div>
    );
  }

  const data = project.data;
  return (
    <div className={ui.page}>
      <PageHeader
        title={data.title}
        description={`${formatDate(data.startDate)} to ${formatDate(data.finishDate)} · ${data.taskCount} tasks`}
        actions={
          <>
            <Button variant="outline" nativeButton={false} render={<Link href={ROUTES.projects} />}>
              <ArrowLeft className={ui.icon} />
              Projects
            </Button>
            <DropdownMenu>
              <DropdownMenuTrigger render={<Button variant="outline" disabled={exporting.isPending} />}>
                <Download className={ui.icon} />
                Export
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end">
                <DropdownMenuItem onClick={() => exporting.mutate({ project: data, format: "xml" })}>
                  MS Project (.xml)
                </DropdownMenuItem>
                <DropdownMenuItem onClick={() => exporting.mutate({ project: data, format: "xlsx" })}>
                  Excel (.xlsx)
                </DropdownMenuItem>
              </DropdownMenuContent>
            </DropdownMenu>
            <Button variant="outline" onClick={() => setEditing(true)}>
              <Pencil className={ui.icon} />
              Edit
            </Button>
            <Button variant="destructive" onClick={() => setDeleting(true)}>
              <Trash2 className={ui.icon} />
              Delete
            </Button>
          </>
        }
      />
      <Tabs defaultValue="tasks" className={ui.tabsFill}>
        <TabsList variant="line" className="w-full justify-start gap-2 rounded-none border-b border-border pb-0">
          <TabsTrigger value="tasks" className="gap-1.5 px-3 py-2">
            <ListTodo className={ui.icon} />
            Tasks
          </TabsTrigger>
          <TabsTrigger value="delayed" className="gap-1.5 px-3 py-2">
            <AlertTriangle className={`${ui.icon} text-rose-500`} />
            Delayed tasks
            {delayedTasks.data && delayedTasks.data.length > 0 ? (
              <Badge variant="destructive" className="ml-0.5 h-5 min-w-5 px-1.5 text-[11px]">
                {delayedTasks.data.length}
              </Badge>
            ) : null}
          </TabsTrigger>
          <TabsTrigger value="timeline" className="gap-1.5 px-3 py-2">
            <CalendarRange className={ui.icon} />
            Timeline
          </TabsTrigger>
          <TabsTrigger value="people" className="gap-1.5 px-3 py-2">
            <Users className={ui.icon} />
            People
          </TabsTrigger>
          <TabsTrigger value="imports" className="gap-1.5 px-3 py-2">
            <Upload className={ui.icon} />
            Imports
          </TabsTrigger>
        </TabsList>
        <TabsContent value="tasks" className={ui.tabPanel}>
          <Card className={ui.tableCard}>
            <TaskTable projectId={id} />
          </Card>
        </TabsContent>
        <TabsContent value="delayed" className={ui.tabPanel}>
          <Card className={ui.tableCard}>
            <DelayedTasksTable projectId={id} projectTitle={data.title} />
          </Card>
        </TabsContent>
        <TabsContent value="timeline" className={ui.tabPanel}>
          <Card className={ui.tableCard}>
            <TaskTimeline projectId={id} />
          </Card>
        </TabsContent>
        <TabsContent value="people" className={ui.tabPanel}>
          <div className={ui.stack}>
            <div>
              <Button variant="outline" onClick={() => setAssigning(true)}>
                <Users className={ui.icon} />
                Assign people
              </Button>
            </div>
            <div className={ui.twoColumns}>
            <PeopleCard title="Vendors" people={assignments.data?.vendors} loading={assignments.isPending} />
            <PeopleCard title="Engineers" people={assignments.data?.engineers} loading={assignments.isPending} />
            </div>
          </div>
        </TabsContent>
        <TabsContent value="imports" className={ui.tabPanel}>
          <div className={ui.stack}>
            <Card>
              <CardHeader>
                <CardTitle>Import schedule</CardTitle>
              </CardHeader>
              <CardContent>
                <ImportUploadForm
                  onUploaded={(result) => (result.projectId === id ? undefined : router.push(ROUTES.project(result.projectId)))}
                />
              </CardContent>
            </Card>
            <Card className={ui.tableCard}>
              <ImportHistoryTable projectId={id} />
            </Card>
          </div>
        </TabsContent>
      </Tabs>
      <ProjectFormDialog project={data} open={editing} onOpenChange={setEditing} />
      <AssignDialog project={assigning ? data : null} onClose={() => setAssigning(false)} />
      <DeleteProjectDialog
        project={deleting ? data : null}
        onClose={() => setDeleting(false)}
        onDeleted={() => router.replace(ROUTES.projects)}
      />
    </div>
  );
}

function PeopleCard({ title, people, loading }: { title: string; people?: Account[]; loading: boolean }) {
  return (
    <Card>
      <CardHeader>
        <CardTitle>{title}</CardTitle>
      </CardHeader>
      <CardContent className={ui.stack}>
        {loading ? <Skeleton className={ui.skeletonLine} /> : null}
        {people?.length === 0 ? <p className={ui.mutedSmall}>Nobody assigned.</p> : null}
        {people?.map((person) => (
          <div key={person.id} className={ui.rowBetween}>
            <div>
              <p>{person.name}</p>
              <p className={ui.mutedSmall}>{person.email ?? person.phone}</p>
            </div>
            {person.active ? null : <Badge variant="secondary">Inactive</Badge>}
          </div>
        ))}
      </CardContent>
    </Card>
  );
}
