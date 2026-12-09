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
import { accountsApi, importsApi, projectsApi, queryKeys } from "@/lib/api/endpoints";
import { formatCount, formatDateTime } from "@/lib/format";
import { useAuth } from "@/providers/auth-provider";
import { ui } from "@/styles/classes";

const RECENT_IMPORTS = 5;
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
  const imports = useQuery({ queryKey: queryKeys.allImports, queryFn: () => importsApi.list() });

  return (
    <div className={ui.page}>
      <PageHeader title={`Welcome${user ? `, ${user.name}` : ""}`} description="An overview of your projects, people and schedule uploads." />
      <div className={ui.statGrid}>
        <StatCard label="Projects" value={projects.data?.length} icon={FolderKanban} href={ROUTES.projects} />
        <StatCard label="Vendors" value={vendors.data?.length} icon={Truck} href={ROUTES.vendors} />
        <StatCard label="Engineers" value={engineers.data?.length} icon={HardHat} href={ROUTES.engineers} />
      </div>
      <Card>
        <CardHeader>
          <CardTitle>Recent uploads</CardTitle>
        </CardHeader>
        <CardContent>
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>File</TableHead>
                <TableHead>Project</TableHead>
                <TableHead>Uploaded</TableHead>
                <TableHead>Tasks added</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {imports.isPending ? <LoadingRows columns={COLUMNS} /> : null}
              {imports.isError ? <ErrorRow columns={COLUMNS} error={imports.error} /> : null}
              {imports.data?.length === 0 ? <EmptyRow columns={COLUMNS} message="Nothing uploaded yet." /> : null}
              {imports.data?.slice(0, RECENT_IMPORTS).map((item) => (
                <TableRow key={item.id}>
                  <TableCell>{item.fileName}</TableCell>
                  <TableCell>
                    <Link href={ROUTES.project(item.projectId)} className={ui.link}>
                      {item.projectTitle}
                    </Link>
                  </TableCell>
                  <TableCell className={ui.tableCellMuted}>{formatDateTime(item.uploadedAt)}</TableCell>
                  <TableCell>{formatCount(item.tasksAdded)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </CardContent>
      </Card>
    </div>
  );
}
