"use client";

import { useQuery } from "@tanstack/react-query";
import { FolderKanban, HardHat, Truck, type LucideIcon } from "lucide-react";
import Link from "next/link";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { PageHeader } from "@/components/layout/page-header";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { ROUTES } from "@/config/routes";
import { accountsApi, projectsApi, queryKeys } from "@/lib/api/endpoints";
import { formatDate } from "@/lib/format";
import { labelOf, PROJECT_STATUSES } from "@/lib/labels";
import { useAuth } from "@/providers/auth-provider";
import { ui } from "@/styles/classes";

const RECENT_PROJECTS = 5;
const COLUMNS = 4;

interface StatProps {
  label: string;
  value: number | undefined;
  icon: LucideIcon;
  href: string;
}

function StatCard({ label, value, icon: Icon, href }: StatProps) {
  return (
    <Link href={href} className={ui.cardLink}>
      <Card>
        <CardHeader>
          <CardDescription className={ui.rowBetween}>
            {label}
            <Icon className={ui.icon} />
          </CardDescription>
        </CardHeader>
        <CardContent>
          {value === undefined ? <Skeleton className={ui.skeletonLine} /> : <p className={ui.statValue}>{value}</p>}
        </CardContent>
      </Card>
    </Link>
  );
}

export function DashboardView() {
  const { user } = useAuth();
  const projects = useQuery({ queryKey: queryKeys.projects, queryFn: projectsApi.list });
  const vendors = useQuery({ queryKey: queryKeys.accounts("vendors"), queryFn: () => accountsApi.list("vendors") });
  const engineers = useQuery({ queryKey: queryKeys.accounts("engineers"), queryFn: () => accountsApi.list("engineers") });

  return (
    <div className={ui.page}>
      <PageHeader title={`Welcome${user ? `, ${user.name}` : ""}`} description="An overview of your projects and people." />
      <div className={ui.statGrid}>
        <StatCard label="Projects" value={projects.data?.length} icon={FolderKanban} href={ROUTES.projects} />
        <StatCard label="Vendors" value={vendors.data?.length} icon={Truck} href={ROUTES.vendors} />
        <StatCard label="Engineers" value={engineers.data?.length} icon={HardHat} href={ROUTES.engineers} />
      </div>
      <Card>
        <CardHeader>
          <CardTitle>Recent projects</CardTitle>
        </CardHeader>
        <CardContent>
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Project</TableHead>
                <TableHead>Status</TableHead>
                <TableHead>Finish</TableHead>
                <TableHead>Tasks</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {projects.isPending ? <LoadingRows columns={COLUMNS} /> : null}
              {projects.isError ? <ErrorRow columns={COLUMNS} error={projects.error} /> : null}
              {projects.data?.length === 0 ? <EmptyRow columns={COLUMNS} message="No projects yet." /> : null}
              {projects.data?.slice(-RECENT_PROJECTS).reverse().map((project) => (
                <TableRow key={project.id}>
                  <TableCell>
                    <Link href={ROUTES.project(project.id)} className={ui.link}>
                      {project.title}
                    </Link>
                  </TableCell>
                  <TableCell className={ui.tableCellMuted}>{labelOf(PROJECT_STATUSES, project.status)}</TableCell>
                  <TableCell className={ui.tableCellMuted}>{formatDate(project.finishDate)}</TableCell>
                  <TableCell>{project.taskCount}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </CardContent>
      </Card>
    </div>
  );
}
