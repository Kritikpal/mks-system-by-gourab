"use client";

import { FileIcon } from "lucide-react";
import { useEffect, useState } from "react";
import { Avatar, AvatarFallback, AvatarGroup, AvatarGroupCount, AvatarImage } from "@/components/ui/avatar";
import { progressApi } from "@/lib/api/endpoints";
import type { ProgressEntry } from "@/lib/api/types";

type Attachment = ProgressEntry["attachments"][number];

const MAX_VISIBLE = 3;

function isImageAttachment(file: Attachment): boolean {
  if (file.contentType?.startsWith("image/")) {
    return true;
  }
  return /\.(png|jpe?g|gif|webp|bmp|svg)$/i.test(file.fileName);
}

function AttachmentThumb({
  entryId,
  file,
  onClick,
}: {
  entryId: number;
  file: Attachment;
  onClick: () => void;
}) {
  const [src, setSrc] = useState<string | null>(null);
  const isImage = isImageAttachment(file);

  useEffect(() => {
    if (!isImage) {
      setSrc(null);
      return;
    }
    let cancelled = false;
    let objectUrl: string | null = null;
    progressApi
      .fetchAttachmentBlob(entryId, file.id)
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
      if (objectUrl) {
        URL.revokeObjectURL(objectUrl);
      }
    };
  }, [entryId, file.id, isImage]);

  const initials = file.fileName.slice(0, 2).toUpperCase();

  return (
    <button
      type="button"
      onClick={onClick}
      title={file.fileName}
      aria-label={`View ${file.fileName}`}
      className="cursor-pointer rounded-md transition-transform hover:z-10 hover:scale-105 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
    >
      <Avatar className="rounded-md ring-2 ring-background after:rounded-md">
        {src ? <AvatarImage src={src} alt={file.fileName} className="rounded-md" /> : null}
        <AvatarFallback className="rounded-md text-[10px] font-medium">
          {isImage ? initials : <FileIcon className="size-3.5" />}
        </AvatarFallback>
      </Avatar>
    </button>
  );
}

export function AttachmentAvatarGroup({
  entry,
  onSelect,
}: {
  entry: ProgressEntry;
  onSelect: (index: number) => void;
}) {
  if (entry.attachments.length === 0) {
    return null;
  }

  const visible = entry.attachments.slice(0, MAX_VISIBLE);
  const remaining = entry.attachments.length - visible.length;

  return (
    <AvatarGroup>
      {visible.map((file, index) => (
        <AttachmentThumb
          key={file.id}
          entryId={entry.id}
          file={file}
          onClick={() => onSelect(index)}
        />
      ))}
      {remaining > 0 ? (
        <button
          type="button"
          onClick={() => onSelect(visible.length)}
          title={`View ${remaining} more ${remaining === 1 ? "photo" : "photos"}`}
          aria-label={`View ${remaining} more ${remaining === 1 ? "photo" : "photos"}`}
          className="cursor-pointer rounded-md transition-transform hover:z-10 hover:scale-105 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
        >
          <AvatarGroupCount className="rounded-md text-xs font-medium">+{remaining}</AvatarGroupCount>
        </button>
      ) : null}
    </AvatarGroup>
  );
}
