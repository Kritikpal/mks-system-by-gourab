"use client";

import { useRouter } from "next/navigation";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { ROUTES } from "@/config/routes";
import { ImportUploadForm } from "@/features/imports/import-upload-form";
import { ui } from "@/styles/classes";

type Props = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
};

/** Import from the projects list: the file creates its project the first time, then opens it. */
export function ImportDialog({ open, onOpenChange }: Props) {
  const router = useRouter();
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className={ui.dialogNarrow}>
        <DialogHeader>
          <DialogTitle>Import a schedule</DialogTitle>
          <DialogDescription>Upload a Microsoft Project file to create a project with its tasks.</DialogDescription>
        </DialogHeader>
        <ImportUploadForm
          onUploaded={(result) => {
            onOpenChange(false);
            router.push(ROUTES.project(result.projectId));
          }}
        />
      </DialogContent>
    </Dialog>
  );
}
