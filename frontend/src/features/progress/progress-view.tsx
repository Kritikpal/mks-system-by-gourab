"use client";

import { useQuery } from "@tanstack/react-query";
import { BellRing, CheckCircle2, ClipboardCheck, Clock, XCircle } from "lucide-react";
import { useState } from "react";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { PageHeader } from "@/components/layout/page-header";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Tabs, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { AttachmentAvatarGroup } from "@/features/progress/attachment-avatar-group";
import { AttachmentPreviewDialog } from "@/features/progress/attachment-preview-dialog";
import { NotifyEngineerDialog } from "@/features/progress/notify-engineer-dialog";
import { progressApi, queryKeys } from "@/lib/api/endpoints";
import type { ProgressEntry, ProgressStatus } from "@/lib/api/types";
import { formatDateTime } from "@/lib/format";
import { ui } from "@/styles/classes";

const COLUMNS = 7;
const STATUS_STYLE: Record<ProgressStatus, string> = {
  PENDING: ui.statusWarning,
  APPROVED: ui.statusSuccess,
  REJECTED: "bg-destructive/10 text-destructive",
};

/** Admins see every vendor progress request and the engineer's decision; they do not decide, but can nudge engineers. */
export function ProgressView() {
  const [status, setStatus] = useState<ProgressStatus | undefined>(undefined);
  const entries = useQuery({ queryKey: queryKeys.progress(status), queryFn: () => progressApi.list(status) });
  const [notifying, setNotifying] = useState<ProgressEntry | null>(null);
  const [preview, setPreview] = useState<{ entry: ProgressEntry; index: number } | null>(null);

  return (
    <div className={ui.page}>
      <PageHeader title="Approval History" description="Progress vendors sent to engineers, and what each engineer decided." />
      <Tabs
        value={status ?? "ALL"}
        onValueChange={(value) => setStatus(value === "ALL" ? undefined : (value as ProgressStatus))}
      >
        <TabsList variant="line" className="w-full justify-start border-b border-border pb-0">
          <TabsTrigger value="ALL" className="gap-1.5 px-3 py-2">
            <ClipboardCheck className={ui.icon} />
            All
          </TabsTrigger>
          <TabsTrigger value="PENDING" className="gap-1.5 px-3 py-2">
            <Clock className={ui.icon} />
            Pending
          </TabsTrigger>
          <TabsTrigger value="APPROVED" className="gap-1.5 px-3 py-2">
            <CheckCircle2 className={ui.icon} />
            Approved
          </TabsTrigger>
          <TabsTrigger value="REJECTED" className="gap-1.5 px-3 py-2">
            <XCircle className={ui.icon} />
            Rejected
          </TabsTrigger>
        </TabsList>
      </Tabs>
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
            {entries.data?.length === 0 ? <EmptyRow columns={COLUMNS} message="No approval history yet." /> : null}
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
                  <AttachmentAvatarGroup
                    entry={entry}
                    onSelect={(index) => setPreview({ entry, index })}
                  />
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
      <NotifyEngineerDialog key={notifying?.id} entries={notifying ? [notifying] : []} onClose={() => setNotifying(null)} />
      <AttachmentPreviewDialog
        key={preview ? `${preview.entry.id}-${preview.index}` : "closed"}
        entry={preview?.entry ?? null}
        initialIndex={preview?.index ?? 0}
        onClose={() => setPreview(null)}
      />
    </div>
  );
}
