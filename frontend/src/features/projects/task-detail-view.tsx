"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { ArrowLeft, BellRing, ChevronLeft, ChevronRight, Download, FileIcon, Images, Loader2, Mail } from "lucide-react";
import Link from "next/link";
import { useParams } from "next/navigation";
import { useEffect, useMemo, useState } from "react";
import { toast } from "sonner";
import { SearchInput } from "@/components/common/search-input";
import { PageHeader } from "@/components/layout/page-header";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { Skeleton } from "@/components/ui/skeleton";
import { ROUTES } from "@/config/routes";
import { NotifyEngineerDialog } from "@/features/progress/notify-engineer-dialog";
import { progressApi, projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { ProgressEntry, ProgressStatus, Task } from "@/lib/api/types";
import { errorMessage, formatDate, formatDateTime } from "@/lib/format";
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

function collectDescendants(rootId: number, allTasks: Task[]): Task[] {
  const byParent = new Map<number, Task[]>();
  for (const t of allTasks) {
    if (t.parentId != null) {
      const list = byParent.get(t.parentId) ?? [];
      list.push(t);
      byParent.set(t.parentId, list);
    }
  }
  const result: Task[] = [];
  const queue: number[] = [rootId];
  while (queue.length > 0) {
    const current = queue.shift()!;
    for (const child of byParent.get(current) ?? []) {
      result.push(child);
      queue.push(child.id);
    }
  }
  return result;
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

      <div className="relative flex min-h-[300px] max-h-[55vh] items-center justify-center overflow-hidden rounded-md border bg-background p-2">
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
          <img src={src} alt={active.file.fileName} className="max-h-[50vh] max-w-full rounded object-contain" />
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

export function TaskDetailView() {
  const params = useParams<{ id: string; taskId: string }>();
  const projectId = Number(params.id);
  const taskId = Number(params.taskId);

  const project = useQuery({
    queryKey: queryKeys.project(projectId),
    queryFn: () => projectsApi.get(projectId),
    enabled: Number.isFinite(projectId),
  });
  const tasks = useQuery({
    queryKey: queryKeys.tasks(projectId),
    queryFn: () => projectsApi.tasks(projectId),
    enabled: Number.isFinite(projectId),
  });
  const progress = useQuery({
    queryKey: queryKeys.progress(undefined, projectId),
    queryFn: () => progressApi.list(undefined, projectId),
    enabled: Number.isFinite(projectId),
  });
  const notifications = useQuery({
    queryKey: queryKeys.taskNotifications(projectId, taskId),
    queryFn: () => projectsApi.taskNotifications(projectId, taskId),
    enabled: Number.isFinite(projectId) && Number.isFinite(taskId),
  });

  const [selectedEntryId, setSelectedEntryId] = useState<number | null>(null);
  const [lightboxIndex, setLightboxIndex] = useState<number | null>(null);
  const [notifying, setNotifying] = useState<ProgressEntry | null>(null);
  const [taskFilter, setTaskFilter] = useState<"ALL" | "DELAYED" | "PENDING">("ALL");
  const [taskSearch, setTaskSearch] = useState("");

  const allTasks = tasks.data ?? [];
  const task = useMemo(() => allTasks.find((t) => t.id === taskId) ?? null, [allTasks, taskId]);
  const isGroupOrMilestone = Boolean(task && (task.isSummary || task.isMilestone));
  const nowMs = Date.now();

  const relatedTasks = useMemo(() => {
    if (!task || !isGroupOrMilestone) return [];
    const descendants = collectDescendants(task.id, allTasks).filter((t) => !t.isSummary);
    const pool = descendants.length > 0 ? descendants : allTasks.filter((t) => !t.isSummary);
    return pool.filter((t) => {
      const isDelayed = t.finish != null && new Date(t.finish).getTime() < nowMs && t.percentComplete < 100;
      return isDelayed || Boolean(t.pendingRequest);
    });
  }, [task, isGroupOrMilestone, allTasks, nowMs]);

  const scopedTaskIds = useMemo(() => {
    if (!task) return new Set<number>();
    if (!isGroupOrMilestone) return new Set([task.id]);
    const ids = new Set<number>([task.id]);
    for (const child of relatedTasks) ids.add(child.id);
    return ids;
  }, [task, isGroupOrMilestone, relatedTasks]);

  const taskHistory = useMemo(
    () => (progress.data ?? []).filter((entry) => scopedTaskIds.has(entry.taskId)),
    [progress.data, scopedTaskIds],
  );

  const galleryItems = useMemo<GalleryItem[]>(() => {
    const source =
      selectedEntryId !== null
        ? taskHistory.filter((entry) => entry.id === selectedEntryId)
        : taskHistory;
    return source.flatMap((entry) =>
      entry.attachments.map((file) => ({
        entryId: entry.id,
        entryLabel: `${entry.wbs} ${entry.taskName} · ${entry.updatedBy}`,
        file,
      })),
    );
  }, [taskHistory, selectedEntryId]);

  const filteredRelatedTasks = useMemo(() => {
    const q = taskSearch.trim().toLowerCase();
    return relatedTasks.filter((item) => {
      const isDelayed =
        item.finish != null && new Date(item.finish).getTime() < nowMs && item.percentComplete < 100;
      const isPending = Boolean(item.pendingRequest);
      if (taskFilter === "DELAYED" && !isDelayed) return false;
      if (taskFilter === "PENDING" && !isPending) return false;
      if (q && !item.wbs.toLowerCase().includes(q) && !item.name.toLowerCase().includes(q)) return false;
      return true;
    });
  }, [relatedTasks, taskFilter, taskSearch, nowMs]);

  const delayedCount = useMemo(
    () =>
      relatedTasks.filter(
        (item) => item.finish != null && new Date(item.finish).getTime() < nowMs && item.percentComplete < 100,
      ).length,
    [relatedTasks, nowMs],
  );

  const pendingCount = useMemo(
    () => relatedTasks.filter((item) => Boolean(item.pendingRequest)).length,
    [relatedTasks],
  );

  if (project.isPending || tasks.isPending) {
    return (
      <div className={ui.page}>
        <Skeleton className={ui.skeletonBlock} />
      </div>
    );
  }

  if (!task) {
    return (
      <div className={ui.page}>
        <p className={ui.muted}>Task not found.</p>
        <Button variant="outline" nativeButton={false} render={<Link href={ROUTES.project(projectId)} />}>
          <ArrowLeft className={ui.icon} />
          Back to project
        </Button>
      </div>
    );
  }

  const notifyCount = task.notifyCount ?? 0;

  return (
    <div className={ui.page}>
      <PageHeader
        title={
          <span className="flex flex-wrap items-center gap-2.5">
            <span>{task.wbs} {task.name}</span>
            <Popover>
              <PopoverTrigger
                className="cursor-pointer rounded-full focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
              >
                <Badge
                  variant="outline"
                  className="gap-1.5 border-primary/40 bg-primary/5 px-2.5 py-0.5 text-xs font-medium text-primary hover:bg-primary/10"
                >
                  <Mail className="size-3.5" />
                  Notified {notifyCount} {notifyCount === 1 ? "time" : "times"}
                </Badge>
              </PopoverTrigger>
              <PopoverContent className="w-96 p-0">
                <div className="border-b px-4 py-3">
                  <div className="text-sm font-semibold">Notification History</div>
                  <div className={ui.mutedSmall}>
                    {notifyCount} {notifyCount === 1 ? "notification" : "notifications"} sent for this task
                  </div>
                </div>
                <div className="max-h-72 overflow-y-auto p-3">
                  {notifications.isPending ? (
                    <div className="py-4 text-center text-xs text-muted-foreground">Loading history...</div>
                  ) : notifications.isError ? (
                    <div className="py-4 text-center text-xs text-destructive">
                      {errorMessage(notifications.error)}
                    </div>
                  ) : (notifications.data?.length ?? 0) === 0 ? (
                    <div className="py-6 text-center text-xs text-muted-foreground">
                      No notifications sent yet.
                    </div>
                  ) : (
                    <div className="space-y-2.5">
                      {notifications.data?.map((item) => (
                        <div key={item.id} className="rounded-md border bg-muted/30 p-2.5 text-xs">
                          <div className="flex items-center justify-between gap-2">
                            <Badge variant={item.kind === "DELAY" ? "destructive" : "secondary"}>
                              {item.kind === "DELAY" ? "Delay alert" : "Engineer reminder"}
                            </Badge>
                            <span className="text-muted-foreground">{formatDateTime(item.sentAt)}</span>
                          </div>
                          <div className="mt-1.5 text-foreground">
                            Sent by <strong>{item.sentBy}</strong> to{" "}
                            <strong>
                              {item.recipientCount} {item.recipientCount === 1 ? "recipient" : "recipients"}
                            </strong>
                          </div>
                          {item.note ? (
                            <p className="mt-1 text-muted-foreground">&ldquo;{item.note}&rdquo;</p>
                          ) : null}
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </PopoverContent>
            </Popover>
          </span>
        }
        description={`${project.data?.title ?? "Project"} · ${formatDate(task.start)} to ${formatDate(task.finish)} · ${Math.round(task.percentComplete)}% complete`}
        actions={
          <Button variant="outline" nativeButton={false} render={<Link href={ROUTES.project(projectId)} />}>
            <ArrowLeft className={ui.icon} />
            Back to project
          </Button>
        }
      />

      {isGroupOrMilestone ? (
        <Card className="shrink-0">
          <CardHeader className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <CardTitle>Delayed &amp; Pending Tasks ({relatedTasks.length})</CardTitle>
              <CardDescription>
                Click any delayed or pending task below to view its history timeline and attachments.
              </CardDescription>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <div className="flex items-center gap-1">
                <Button
                  type="button"
                  size="sm"
                  variant={taskFilter === "ALL" ? "default" : "outline"}
                  onClick={() => setTaskFilter("ALL")}
                >
                  All ({relatedTasks.length})
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant={taskFilter === "DELAYED" ? "default" : "outline"}
                  onClick={() => setTaskFilter("DELAYED")}
                >
                  Delayed ({delayedCount})
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant={taskFilter === "PENDING" ? "default" : "outline"}
                  onClick={() => setTaskFilter("PENDING")}
                >
                  Pending ({pendingCount})
                </Button>
              </div>
              <SearchInput
                value={taskSearch}
                onChange={setTaskSearch}
                placeholder="Search WBS or task..."
                className="w-56"
              />
            </div>
          </CardHeader>
          <CardContent>
            {filteredRelatedTasks.length === 0 ? (
              <div className="rounded-lg border border-dashed py-10 text-center text-sm text-muted-foreground">
                No delayed or pending tasks found.
              </div>
            ) : (
              <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
                {filteredRelatedTasks.map((item) => {
                  const isDelayed =
                    item.finish != null && new Date(item.finish).getTime() < nowMs && item.percentComplete < 100;
                  return (
                    <Link
                      key={item.id}
                      href={ROUTES.projectTask(projectId, item.id)}
                      className="flex flex-col justify-between gap-2 rounded-lg border bg-background p-3.5 transition hover:border-primary hover:bg-muted/40"
                    >
                      <div className="space-y-1">
                        <div className="flex items-center justify-between gap-2">
                          <span className="font-mono text-xs text-muted-foreground">{item.wbs}</span>
                          <div className="flex flex-wrap items-center gap-1">
                            {(item.notifyCount ?? 0) > 0 ? (
                              <Badge variant="outline" className="gap-1 border-primary/40 bg-primary/5 text-primary">
                                <Mail className="size-3" />
                                {item.notifyCount}×
                              </Badge>
                            ) : null}
                            {item.pendingRequest ? (
                              <Badge className="bg-amber-500/15 text-amber-700 dark:text-amber-300">Pending</Badge>
                            ) : null}
                            {isDelayed ? <Badge variant="destructive">Delayed</Badge> : null}
                          </div>
                        </div>
                        <div className="line-clamp-2 text-sm font-medium">{item.name}</div>
                      </div>
                      <div className="flex items-center justify-between text-xs text-muted-foreground">
                        <span>Finish: {formatDate(item.finish)}</span>
                        <span>{Math.round(item.percentComplete)}%</span>
                      </div>
                    </Link>
                  );
                })}
              </div>
            )}
          </CardContent>
        </Card>
      ) : progress.isPending ? (
        <Skeleton className={`${ui.skeletonBlock} shrink-0`} />
      ) : progress.isError ? (
        <p className="text-sm text-destructive">{errorMessage(progress.error)}</p>
      ) : (
        <div className="grid shrink-0 gap-6 lg:grid-cols-2">
          <Card>
            <CardHeader className="flex flex-row items-center justify-between">
              <div>
                <CardTitle>History Timeline</CardTitle>
                <CardDescription>
                  {taskHistory.length} {taskHistory.length === 1 ? "update" : "updates"} · Click an update to filter
                  attachments
                </CardDescription>
              </div>
              {selectedEntryId !== null ? (
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={() => {
                    setSelectedEntryId(null);
                    setLightboxIndex(null);
                  }}
                >
                  Show all
                </Button>
              ) : null}
            </CardHeader>
            <CardContent>
              {taskHistory.length === 0 ? (
                <div className="rounded-lg border border-dashed py-10 text-center text-sm text-muted-foreground">
                  No approval or progress history recorded yet.
                </div>
              ) : (
                <div className="flex flex-col">
                  {taskHistory.map((entry, idx) => {
                    const isSelected = selectedEntryId === entry.id;
                    const isFirst = idx === 0;
                    const isLast = idx === taskHistory.length - 1;
                    return (
                      <div key={entry.id} className="flex gap-3">
                        <div className="flex w-4 shrink-0 flex-col items-center">
                          <div className={`w-0.5 h-4 ${isFirst ? "bg-transparent" : "bg-border"}`} />
                          <span
                            className={`size-3 shrink-0 rounded-full ring-4 ring-card ${TIMELINE_DOT[entry.status]}`}
                          />
                          <div className={`w-0.5 flex-1 ${isLast ? "bg-transparent" : "bg-border"}`} />
                        </div>
                        <div className={`flex-1 ${isLast ? "" : "pb-4"}`}>
                          <div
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
                            className={`cursor-pointer rounded-lg border p-3 transition ${
                              isSelected ? "border-primary bg-primary/5 ring-1 ring-primary" : "hover:bg-muted/50"
                            }`}
                          >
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
                              {entry.status === "PENDING" ? (
                                <Button
                                  type="button"
                                  variant="outline"
                                  size="sm"
                                  onClick={(event) => {
                                    event.stopPropagation();
                                    setNotifying(entry);
                                  }}
                                >
                                  <BellRing className={ui.icon} />
                                  Notify engineer
                                </Button>
                              ) : null}
                            </div>
                          </div>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle className="flex items-center gap-2">
                <Images className={ui.icon} />
                {selectedEntryId !== null ? "Selected Update Attachments" : "All Attachments"} ({galleryItems.length})
              </CardTitle>
              <CardDescription>Click any photo to view full size or download.</CardDescription>
            </CardHeader>
            <CardContent>
              {lightboxIndex !== null && galleryItems[lightboxIndex] ? (
                <Lightbox
                  items={galleryItems}
                  index={lightboxIndex}
                  onIndexChange={setLightboxIndex}
                  onClose={() => setLightboxIndex(null)}
                />
              ) : galleryItems.length === 0 ? (
                <div className="rounded-lg border border-dashed py-10 text-center text-sm text-muted-foreground">
                  No attachments for {selectedEntryId !== null ? "this update" : "this view"}.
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
            </CardContent>
          </Card>
        </div>
      )}

      <NotifyEngineerDialog
        key={notifying?.id}
        entry={notifying}
        onClose={() => setNotifying(null)}
      />
    </div>
  );
}
