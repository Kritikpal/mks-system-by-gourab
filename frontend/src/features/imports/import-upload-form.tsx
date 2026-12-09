"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Loader2, Upload } from "lucide-react";
import { useRef, useState, type FormEvent } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Field, FieldDescription, FieldError, FieldLabel } from "@/components/ui/field";
import { Input } from "@/components/ui/input";
import { importsApi } from "@/lib/api/endpoints";
import type { ScheduleImport } from "@/lib/api/types";
import { errorMessage, formatCount } from "@/lib/format";
import { ui } from "@/styles/classes";

const ACCEPTED_TYPE = ".mpp";

type Props = {
  onUploaded?: (result: ScheduleImport) => void;
};

/** Uploads a Microsoft Project file. The file itself decides which project it creates or updates. */
export function ImportUploadForm({ onUploaded }: Props) {
  const queryClient = useQueryClient();
  const [file, setFile] = useState<File | null>(null);
  const [error, setError] = useState<string | null>(null);
  const input = useRef<HTMLInputElement>(null);

  const upload = useMutation({
    mutationFn: (selected: File) => importsApi.upload(selected),
    onSuccess: async (result) => {
      await queryClient.invalidateQueries({ queryKey: ["imports"] });
      await queryClient.invalidateQueries({ queryKey: ["projects"] });
      toast.success(
        `${result.projectTitle}: ${formatCount(result.tasksAdded)} added, ${formatCount(result.tasksUpdated)} updated, ${formatCount(result.tasksRemoved)} removed`,
      );
      setFile(null);
      if (input.current) {
        input.current.value = "";
      }
      onUploaded?.(result);
    },
    onError: (failure) => setError(errorMessage(failure)),
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    if (file) {
      upload.mutate(file);
    }
  }

  return (
    <form onSubmit={handleSubmit} className={ui.formStack}>
      <Field>
        <FieldLabel htmlFor="schedule-file">Schedule file</FieldLabel>
        <Input
          id="schedule-file"
          ref={input}
          type="file"
          accept={ACCEPTED_TYPE}
          className={ui.fileInput}
          onChange={(event) => setFile(event.target.files?.[0] ?? null)}
        />
        <FieldDescription>
          .mpp files up to 20 MB. A file for an existing project updates it: progress in the file replaces progress
          entered on site, and tasks missing from the file are kept and marked removed.
        </FieldDescription>
        {error ? <FieldError>{error}</FieldError> : null}
      </Field>
      <div>
        <Button type="submit" disabled={!file || upload.isPending}>
          {upload.isPending ? <Loader2 className={ui.iconSpin} /> : <Upload className={ui.icon} />}
          Upload
        </Button>
      </div>
    </form>
  );
}
