"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { Download } from "lucide-react";
import { toast } from "sonner";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { Button } from "@/components/ui/button";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { importsApi, queryKeys } from "@/lib/api/endpoints";
import { errorMessage, formatCount, formatDateTime } from "@/lib/format";
import { ui } from "@/styles/classes";

const COLUMNS = 5;

export function ImportHistoryTable({ projectId }: { projectId: number }) {
  const imports = useQuery({ queryKey: queryKeys.imports(projectId), queryFn: () => importsApi.list(projectId) });
  const download = useMutation({
    mutationFn: importsApi.download,
    onError: (failure) => toast.error(errorMessage(failure)),
  });

  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>File</TableHead>
          <TableHead>Uploaded</TableHead>
          <TableHead>Added / updated / removed</TableHead>
          <TableHead>Progress replaced</TableHead>
          <TableHead className={ui.actions}>File</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {imports.isPending ? <LoadingRows columns={COLUMNS} /> : null}
        {imports.isError ? <ErrorRow columns={COLUMNS} error={imports.error} /> : null}
        {imports.data?.length === 0 ? <EmptyRow columns={COLUMNS} message="Nothing uploaded for this project yet." /> : null}
        {imports.data?.map((item) => (
          <TableRow key={item.id}>
            <TableCell>{item.fileName}</TableCell>
            <TableCell className={ui.tableCellMuted}>{formatDateTime(item.uploadedAt)}</TableCell>
            <TableCell>
              {formatCount(item.tasksAdded)} / {formatCount(item.tasksUpdated)} / {formatCount(item.tasksRemoved)}
            </TableCell>
            <TableCell>{formatCount(item.progressOverwritten)}</TableCell>
            <TableCell>
              <div className={ui.actions}>
                <Button
                  variant="ghost"
                  size="icon"
                  aria-label={`Download ${item.fileName}`}
                  disabled={download.isPending}
                  onClick={() => download.mutate(item)}
                >
                  <Download className={ui.icon} />
                </Button>
              </div>
            </TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}
