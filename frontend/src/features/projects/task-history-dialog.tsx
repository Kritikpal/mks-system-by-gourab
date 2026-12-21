"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { BellRing, ChevronLeft, ChevronRight, Download, FileIcon, History, Images, Loader2 } from "lucide-react";
import { useEffect, useMemo, useState } from "react";
import { toast } from "sonner";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Skeleton } from "@/components/ui/skeleton";
import { progressApi, queryKeys } from "@/lib/api/endpoints";
import type { ProgressEntry, ProgressStatus, Task } from "@/lib/api/types";
import { errorMessage, formatDateTime } from "@/lib/format";
import { ui } from "@/styles/classes";

type GalleryItem = {
  entryId: number;
  entryLabel: string;
  file: ProgressEntry["attachments"][number];
};

const STATUS_STYLE: Record<ProgressStatus, string> = {
  PENDING: ui.statusWarning,
  APPROVED: ui.statusSuccess,
  REJECTED: "bg-destructive/10 text-destructive",
};

const TIMELINE_DOT: Record<ProgressStatus, string> = {
  PENDING: "bg-amber-500",
  APPROVED: "bg-emerald-500",
  REJECTED: "bg-rose-500",
};

function isImageAttachment(file: ProgressEntry["attachments"][number]): boolean {
  if (file.contentType?.startsWith("image/")) return true;
  return /\.(png|jpe?g|gif|webp|bmp|svg)$/i.test(file.fileName);
}

function GalleryThumb({ item, onOpen }: { item: GalleryItem; onOpen: () => void }) {
  const [src, setSrc] = useState<string | null>(null);
  const isImage = isImageAttachment(item.file);

  useEffect(() => {
    if (!isImage) {
      setSrc(null);
      return;
    }
    let cancelled = false;
    let objectUrl: string | null = null;
    progressApi
      .fetchAttachmentBlob(item.entryId, item.file.id)
      .then((blob) => {
        if (cancelled) return;
        objectUrl = URL.createObjectURL(blob);
        setSrc(objectUrl);
      })
      .catch(() => {
        if (!cancelled) setSrc(null);
      });
    return () => {
      cancelled = true;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [item.entryId, item.file.id, isImage]);

  return (
    <button
      type="button"
      onClick={onOpen}
      className="group relative flex aspect-square cursor-pointer flex-col items-center justify-center overflow-hidden rounded-lg border bg-muted/40 text-left transition hover:ring-2 hover:ring-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
      title={`${item.file.fileName} · ${item.entryLabel}`}
    >
      {isImage && src ? (
        // eslint-disable-next-line @next/next/no-img-element
        <img src={src} alt={item.file.fileName} className="size-full object-cover transition-transform group-hover:scale-105" />
      ) : (
        <div className="flex flex-col items-center gap-1 p-2 text-center text-xs text-muted-foreground">
          <FileIcon className="size-6" />
          <span className="line-clamp-2 break-all">{item.file.fileName}</span>
        </div>
      )}
      <div className="absolute inset-x-0 bottom-0 truncate bg-black/55 px-1.5 py-0.5 text-[10px] text-white">
        {item.file.fileName}
      </div>
    </button>
  );
}

function Lightbox({
  items,
  index,
  onIndexChange,
  onClose,
}: {
  items: GalleryItem[];
  index: number;
  onIndexChange: (next: number) => void;
  onClose: () => void;
}) {
  const active = items[index];
  const isImage = active ? isImageAttachment(active.file) : false;
  const [src, setSrc] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  const download = useMutation({
    mutationFn: (item: GalleryItem) => progressApi.download(item.entryId, item.file),
    onError: (failure) => toast.error(errorMessage(failure)),
  });

  useEffect(() => {
    if (!active || !isImage) {
      setSrc(null);
      setLoading(false);
      return;
    }
    let cancelled = false;
    let objectUrl: string | null = null;
    setLoading(true);
    setSrc(null);
    progressApi
      .fetchAttachmentBlob(active.entryId, active.file.id)
      .then((blob) => {
        if (cancelled) return;
        objectUrl = URL.createObjectURL(blob);
        setSrc(objectUrl);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [active, isImage]);

  if (!active) return null;

  return (
    <div className="space-y-3 rounded-lg border bg-muted/30 p-3">
      <div className="flex items-center justify-between gap-2">
        <div className="min-w-0">
          <div className="truncate text-sm font-medium">{active.file.fileName}</div>
          <div className={ui.mutedSmall}>
            {active.entryLabel} · {index + 1} of {items.length}
          </div>
        </div>
        <div className="flex items-center gap-1.5">
          <Button
            type="button"
            variant="outline"
            size="sm"
            disabled={download.isPending}
            onClick={() => download.mutate(active)}
          >
            <Download className={ui.icon} />
            Download
          </Button>
          <Button type="button" variant="ghost" size="sm" onClick={onClose}>
            Back to gallery
          </Button>
        </div>
      </div>

      <div className="relative flex min-h-[260px] max-h-[50vh] items-center justify-center overflow-hidden rounded-md border bg-background p-2">
        {items.length > 1 ? (
          <Button
            type="button"
            variant="secondary"
            size="icon"
            className="absolute left-2 z-10 rounded-full shadow-sm"
            aria-label="Previous attachment"
            onClick={() => onIndexChange((index - 1 + items.length) % items.length)}
          >
            <ChevronLeft className={ui.icon} />
          </Button>
        ) : null}

        {loading ? (
          <Loader2 className="size-6 animate-spin text-muted-foreground" />
        ) : isImage && src ? (
          // eslint-disable-next-line @next/next/no-img-element
          <img src={src} alt={active.file.fileName} className="max-h-[46vh] max-w-full rounded object-contain" />
        ) : (
          <div className="flex flex-col items-center gap-2 text-sm text-muted-foreground">
            <FileIcon className="size-8" />
            <span>Preview not available for this file.</span>
          </div>
        )}

        {items.length > 1 ? (
          <Button
            type="button"
            variant="secondary"
            size="icon"
            className="absolute right-2 z-10 rounded-full shadow-sm"
            aria-label="Next attachment"
            onClick={() => onIndexChange((index + 1) % items.length)}
          >
            <ChevronRight className={ui.icon} />
          </Button>
        ) : null}
      </div>
    </div>
  );
}

type Props = {
  projectId: number;
  task: Task | null;
  onClose: () => void;
  onNotify?: (entry: ProgressEntry) => void;
};

export function TaskHistoryDialog({ projectId, task, onClose, onNotify }: Props) {
  return (
    <Dialog open={task !== null} onOpenChange={(open) => (open ? undefined : onClose())}>
      <DialogContent className="sm:max-w-5xl max-h-[85vh] overflow-y-auto">
        {task ? (
          <TaskHistoryBody
            projectId={projectId}
            task={task}
            onNotify={onNotify}
          />
        ) : null}
      </DialogContent>
    </Dialog>
  );
}

function TaskHistoryBody({
  projectId,
  task,
  onNotify,
}: {
  projectId: number;
  task: Task;
  onNotify?: (entry: ProgressEntry) => void;
}) {
  const progress = useQuery({
    queryKey: queryKeys.progress(undefined, projectId),
    queryFn: () => progressApi.list(undefined, projectId),
  });
  const [selectedEntryId, setSelectedEntryId] = useState<number | null>(null);
  const [lightboxIndex, setLightboxIndex] = useState<number | null>(null);

  const taskHistory = useMemo(
    () => (progress.data ?? []).filter((entry) => entry.taskId === task.id),
    [progress.data, task.id],
  );

  const galleryItems = useMemo<GalleryItem[]>(() => {
    const source =
      selectedEntryId !== null
        ? taskHistory.filter((entry) => entry.id === selectedEntryId)
        : taskHistory;
    return source.flatMap((entry) =>
      entry.attachments.map((file) => ({
        entryId: entry.id,
        entryLabel: `${entry.updatedBy} · ${formatDateTime(entry.receivedAt)}`,
        file,
      })),
    );
  }, [taskHistory, selectedEntryId]);

  return (
    <>
      <DialogHeader>
        <DialogTitle className="flex items-center gap-2">
          <History className={ui.icon} />
          <span>
            {task.wbs} {task.name}
          </span>
        </DialogTitle>
        <DialogDescription>
          Approval timeline and attachment gallery ({taskHistory.length}{" "}
          {taskHistory.length === 1 ? "update" : "updates"})
        </DialogDescription>
      </DialogHeader>

      {progress.isPending ? (
        <Skeleton className={ui.skeletonBlock} />
      ) : progress.isError ? (
        <p className="text-sm text-destructive">{errorMessage(progress.error)}</p>
      ) : taskHistory.length === 0 ? (
        <div className="rounded-lg border border-dashed py-10 text-center text-sm text-muted-foreground">
          No approval or progress history recorded for this task yet.
        </div>
      ) : (
        <div className="grid gap-6 md:grid-cols-2">
          {/* Left: Timeline View */}
          <div className="space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-semibold">History Timeline</h3>
              {selectedEntryId !== null ? (
                <Button variant="ghost" size="sm" onClick={() => { setSelectedEntryId(null); setLightboxIndex(null); }}>
                  Show all attachments
                </Button>
              ) : null}
            </div>

            <div className="relative space-y-4 border-l-2 border-border pl-5 ml-2">
              {taskHistory.map((entry) => {
                const isSelected = selectedEntryId === entry.id;
                return (
                  <div
                    key={entry.id}
                    onClick={() => {
                      setSelectedEntryId((current) => (current === entry.id ? null : entry.id));
                      setLightboxIndex(null);
                    }}
                    role="button"
                    tabIndex={0}
                    onKeyDown={(event) => {
                      if (event.key === "Enter" || event.key === " ") {
                        event.preventDefault();
                        setSelectedEntryId((current) => (current === entry.id ? null : entry.id));
                        setLightboxIndex(null);
                      }
                    }}
                    className={`relative cursor-pointer rounded-lg border p-3 transition ${
                      isSelected ? "border-primary bg-primary/5 ring-1 ring-primary" : "hover:bg-muted/50"
                    }`}
                  >
                    <span
                      className={`absolute -left-[27px] top-4 size-3 rounded-full ring-4 ring-background ${TIMELINE_DOT[entry.status]}`}
                    />
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div className="flex items-center gap-2">
                        <Badge className={STATUS_STYLE[entry.status]}>{entry.status.toLowerCase()}</Badge>
                        <span className="text-sm font-medium">{entry.updatedBy}</span>
                      </div>
                      <span className={ui.mutedSmall}>{formatDateTime(entry.receivedAt)}</span>
                    </div>

                    <div className="mt-1.5 text-sm">
                      {entry.oldDoneQty != null ? `${entry.oldDoneQty} + ` : "+"}
                      {entry.doneQty} of {entry.taskQty} ({entry.percentComplete}%)
                    </div>
                    {entry.remark ? <p className={`mt-1 text-xs ${ui.muted}`}>{entry.remark}</p> : null}

                    {entry.reviewedBy ? (
                      <div className="mt-2 rounded bg-muted/60 px-2 py-1 text-xs text-muted-foreground">
                        Reviewed by <strong>{entry.reviewedBy}</strong> · {formatDateTime(entry.reviewedAt)}
                        {entry.reviewRemark ? ` — "${entry.reviewRemark}"` : ""}
                      </div>
                    ) : null}

                    <div className="mt-2 flex flex-wrap items-center justify-between gap-2">
                      <span className={ui.mutedSmall}>
                        {entry.attachments.length}{" "}
                        {entry.attachments.length === 1 ? "attachment" : "attachments"}
                      </span>
                      {entry.status === "PENDING" && onNotify ? (
                        <Button
                          type="button"
                          variant="outline"
                          size="sm"
                          onClick={(event) => {
                            event.stopPropagation();
                            onNotify(entry);
                          }}
                        >
                          <BellRing className={ui.icon} />
                          Notify engineer
                        </Button>
                      ) : null}
                    </div>
                  </div>
                );
              })}
            </div>
          </div>

          {/* Right: Attachment Gallery */}
          <div className="space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="flex items-center gap-1.5 text-sm font-semibold">
                <Images className={ui.icon} />
                {selectedEntryId !== null ? "Selected Update Attachments" : "All Attachments"} ({galleryItems.length})
              </h3>
            </div>

            {lightboxIndex !== null && galleryItems[lightboxIndex] ? (
              <Lightbox
                items={galleryItems}
                index={lightboxIndex}
                onIndexChange={setLightboxIndex}
                onClose={() => setLightboxIndex(null)}
              />
            ) : galleryItems.length === 0 ? (
              <div className="rounded-lg border border-dashed py-10 text-center text-sm text-muted-foreground">
                No attachments for {selectedEntryId !== null ? "this update" : "this task"}.
              </div>
            ) : (
              <div className="grid grid-cols-2 gap-3 sm:grid-cols-3">
                {galleryItems.map((item, idx) => (
                  <GalleryThumb
                    key={`${item.entryId}-${item.file.id}`}
                    item={item}
                    onOpen={() => setLightboxIndex(idx)}
                  />
                ))}
              </div>
            )}
          </div>
        </div>
      )}
    </>
  );
}
