"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { Paperclip } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { PageHeader } from "@/components/layout/page-header";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { progressApi, queryKeys } from "@/lib/api/endpoints";
import type { ProgressStatus } from "@/lib/api/types";
import { errorMessage, formatDateTime } from "@/lib/format";
import { ui } from "@/styles/classes";

const COLUMNS = 6;
const FILTERS: { label: string; value: ProgressStatus | undefined }[] = [
  { label: "All", value: undefined },
  { label: "Pending", value: "PENDING" },
  { label: "Approved", value: "APPROVED" },
  { label: "Rejected", value: "REJECTED" },
];

/** Read-only: admins see every vendor progress request and the engineer's decision, but do not decide. */
export function ProgressView() {
  const [status, setStatus] = useState<ProgressStatus | undefined>(undefined);
  const entries = useQuery({ queryKey: queryKeys.progress(status), queryFn: () => progressApi.list(status) });
  const download = useMutation({
    mutationFn: ({ entryId, file }: { entryId: number; file: { id: number; fileName: string } }) =>
      progressApi.download(entryId, file),
    onError: (failure) => toast.error(errorMessage(failure)),
  });

  return (
    <div className={ui.page}>
      <PageHeader title="Progress requests" description="Progress vendors sent to engineers, and what each engineer decided." />
      <div className="flex gap-2">
        {FILTERS.map((filter) => (
          <Button
            key={filter.label}
            variant={filter.value === status ? "default" : "outline"}
            size="sm"
            onClick={() => setStatus(filter.value)}
          >
            {filter.label}
          </Button>
        ))}
      </div>
      <Card className={ui.tableCard}>
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>WBS</TableHead>
              <TableHead>Project / task</TableHead>
              <TableHead>Vendor</TableHead>
              <TableHead>Reported</TableHead>
              <TableHead>Status</TableHead>
              <TableHead>Files</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {entries.isPending ? <LoadingRows columns={COLUMNS} /> : null}
            {entries.isError ? <ErrorRow columns={COLUMNS} error={entries.error} /> : null}
            {entries.data?.length === 0 ? <EmptyRow columns={COLUMNS} message="No progress requests." /> : null}
            {entries.data?.map((entry) => (
              <TableRow key={entry.id}>
                <TableCell className="font-mono">{entry.wbs}</TableCell>
                <TableCell>
                  <div>{entry.taskName}</div>
                  <div className={ui.tableCellMuted}>{entry.projectTitle}</div>
                </TableCell>
                <TableCell>{entry.updatedBy}</TableCell>
                <TableCell>
                  <div>{entry.percentComplete}% ({entry.doneQty})</div>
                  {entry.remark ? <div className={ui.tableCellMuted}>{entry.remark}</div> : null}
                  <div className={ui.tableCellMuted}>{formatDateTime(entry.receivedAt)}</div>
                </TableCell>
                <TableCell>
                  <div>{entry.status}</div>
                  {entry.reviewedBy ? (
                    <div className={ui.tableCellMuted}>
                      {entry.reviewedBy}, {formatDateTime(entry.reviewedAt)}
                    </div>
                  ) : null}
                  {entry.reviewRemark ? <div className={ui.tableCellMuted}>{entry.reviewRemark}</div> : null}
                </TableCell>
                <TableCell>
                  {entry.attachments.map((file) => (
                    <Button
                      key={file.id}
                      variant="ghost"
                      size="sm"
                      disabled={download.isPending}
                      onClick={() => download.mutate({ entryId: entry.id, file })}
                    >
                      <Paperclip className={ui.icon} />
                      {file.fileName}
                    </Button>
                  ))}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </Card>
    </div>
  );
}
