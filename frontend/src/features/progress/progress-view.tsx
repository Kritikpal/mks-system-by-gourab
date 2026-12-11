"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { BellRing, Paperclip } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { PageHeader } from "@/components/layout/page-header";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { NotifyEngineerDialog } from "@/features/progress/notify-engineer-dialog";
import { progressApi, queryKeys } from "@/lib/api/endpoints";
import type { ProgressEntry, ProgressStatus } from "@/lib/api/types";
import { errorMessage, formatDateTime } from "@/lib/format";
import { ui } from "@/styles/classes";

const COLUMNS = 7;
const STATUS_STYLE: Record<ProgressStatus, string> = {
  PENDING: ui.statusWarning,
  APPROVED: ui.statusSuccess,
  REJECTED: "bg-destructive/10 text-destructive",
};
const FILTERS: { label: string; value: ProgressStatus | undefined }[] = [
  { label: "All", value: undefined },
  { label: "Pending", value: "PENDING" },
  { label: "Approved", value: "APPROVED" },
  { label: "Rejected", value: "REJECTED" },
];

/** Admins see every vendor progress request and the engineer's decision; they do not decide, but can nudge engineers. */
export function ProgressView() {
  const [status, setStatus] = useState<ProgressStatus | undefined>(undefined);
  const entries = useQuery({ queryKey: queryKeys.progress(status), queryFn: () => progressApi.list(status) });
  const [notifying, setNotifying] = useState<ProgressEntry | null>(null);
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
              <TableHead className={ui.actions}>Actions</TableHead>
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
                  <div>{entry.oldDoneQty != null ? `${entry.oldDoneQty} + ` : "+"}{entry.doneQty} of {entry.taskQty} ({entry.percentComplete}%)</div>
                  {entry.remark ? <div className={ui.tableCellMuted}>{entry.remark}</div> : null}
                  <div className={ui.tableCellMuted}>{formatDateTime(entry.receivedAt)}</div>
                </TableCell>
                <TableCell>
                  <Badge className={STATUS_STYLE[entry.status]}>{entry.status.toLowerCase()}</Badge>
                  {entry.reviewedBy ? (
                    <div className={ui.tableCellMuted}>
                      {entry.reviewedBy}, {formatDateTime(entry.reviewedAt)}
                    </div>
                  ) : null}
                  {entry.reviewRemark ? <div className={ui.tableCellMuted}>{entry.reviewRemark}</div> : null}
                  {entry.lastRemindedAt ? (
                    <div className={ui.tableCellMuted}>Engineers reminded {formatDateTime(entry.lastRemindedAt)}</div>
                  ) : null}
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
                <TableCell>
                  <div className={ui.actions}>
                    {entry.status === "PENDING" ? (
                      <Button variant="outline" size="sm" onClick={() => setNotifying(entry)}>
                        <BellRing className={ui.icon} />
                        Notify engineer
                      </Button>
                    ) : null}
                  </div>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </Card>
      <NotifyEngineerDialog key={notifying?.id} entry={notifying} onClose={() => setNotifying(null)} />
    </div>
  );
}
