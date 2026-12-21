"use client";

import { useMutation } from "@tanstack/react-query";
import { ChevronLeft, ChevronRight, Download, FileIcon, Loader2 } from "lucide-react";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { progressApi } from "@/lib/api/endpoints";
import type { ProgressEntry } from "@/lib/api/types";
import { errorMessage } from "@/lib/format";
import { ui } from "@/styles/classes";

type Attachment = ProgressEntry["attachments"][number];

type Props = {
  entry: ProgressEntry | null;
  initialIndex: number;
  onClose: () => void;
};

function isImageAttachment(file: Attachment): boolean {
  if (file.contentType?.startsWith("image/")) {
    return true;
  }
  return /\.(png|jpe?g|gif|webp|bmp|svg)$/i.test(file.fileName);
}

export function AttachmentPreviewDialog({ entry, initialIndex, onClose }: Props) {
  return (
    <Dialog open={entry !== null} onOpenChange={(open) => (open ? undefined : onClose())}>
      <DialogContent className="sm:max-w-3xl">
        {entry ? <PreviewBody entry={entry} initialIndex={initialIndex} onClose={onClose} /> : null}
      </DialogContent>
    </Dialog>
  );
}

function PreviewBody({ entry, initialIndex, onClose }: { entry: ProgressEntry; initialIndex: number; onClose: () => void }) {
  const files = entry.attachments;
  const [index, setIndex] = useState(() => Math.min(Math.max(0, initialIndex), Math.max(0, files.length - 1)));
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);

  const active = files[index];
  const isImage = active ? isImageAttachment(active) : false;

  const download = useMutation({
    mutationFn: (file: Attachment) => progressApi.download(entry.id, file),
    onError: (failure) => toast.error(errorMessage(failure)),
  });

  useEffect(() => {
    if (!active || !isImage) {
      setPreviewUrl(null);
      setLoading(false);
      setLoadError(null);
      return;
    }
    let cancelled = false;
    let objectUrl: string | null = null;
    setLoading(true);
    setLoadError(null);
    setPreviewUrl(null);
    progressApi
      .fetchAttachmentBlob(entry.id, active.id)
      .then((blob) => {
        if (cancelled) return;
        objectUrl = URL.createObjectURL(blob);
        setPreviewUrl(objectUrl);
      })
      .catch((failure) => {
        if (cancelled) return;
        setLoadError(errorMessage(failure));
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
      if (objectUrl) {
        URL.revokeObjectURL(objectUrl);
      }
    };
  }, [entry.id, active, isImage]);

  if (!active) {
    return null;
  }

  return (
    <>
      <DialogHeader>
        <DialogTitle className="truncate">{active.fileName}</DialogTitle>
        <DialogDescription>
          {entry.wbs} {entry.taskName} · {index + 1} of {files.length}
        </DialogDescription>
      </DialogHeader>

      <div className="relative flex min-h-[320px] max-h-[65vh] items-center justify-center overflow-hidden rounded-lg border bg-muted/40 p-2">
        {files.length > 1 ? (
          <Button
            type="button"
            variant="secondary"
            size="icon"
            className="absolute left-3 z-10 rounded-full shadow-sm"
            aria-label="Previous photo"
            onClick={() => setIndex((current) => (current - 1 + files.length) % files.length)}
          >
            <ChevronLeft className={ui.icon} />
          </Button>
        ) : null}

        {loading ? (
          <div className="flex flex-col items-center gap-2 text-sm text-muted-foreground">
            <Loader2 className="size-6 animate-spin" />
            <span>Loading photo...</span>
          </div>
        ) : loadError ? (
          <div className="px-6 text-center text-sm text-destructive">{loadError}</div>
        ) : isImage && previewUrl ? (
          // eslint-disable-next-line @next/next/no-img-element
          <img
            src={previewUrl}
            alt={active.fileName}
            className="max-h-[60vh] max-w-full rounded object-contain"
          />
        ) : (
          <div className="flex flex-col items-center gap-3 text-sm text-muted-foreground">
            <FileIcon className="size-10" />
            <span>Preview is not available for this file type.</span>
            <Button type="button" variant="outline" size="sm" onClick={() => download.mutate(active)}>
              <Download className={ui.icon} />
              Download file
            </Button>
          </div>
        )}

        {files.length > 1 ? (
          <Button
            type="button"
            variant="secondary"
            size="icon"
            className="absolute right-3 z-10 rounded-full shadow-sm"
            aria-label="Next photo"
            onClick={() => setIndex((current) => (current + 1) % files.length)}
          >
            <ChevronRight className={ui.icon} />
          </Button>
        ) : null}
      </div>

      {files.length > 1 ? (
        <div className="flex flex-wrap gap-1.5">
          {files.map((file, i) => (
            <Button
              key={file.id}
              type="button"
              size="sm"
              variant={i === index ? "default" : "outline"}
              onClick={() => setIndex(i)}
            >
              {i + 1}. {file.fileName}
            </Button>
          ))}
        </div>
      ) : null}

      <DialogFooter>
        <Button type="button" variant="outline" disabled={download.isPending} onClick={() => download.mutate(active)}>
          <Download className={ui.icon} />
          Download
        </Button>
        <Button type="button" onClick={onClose}>
          Close
        </Button>
      </DialogFooter>
    </>
  );
}
