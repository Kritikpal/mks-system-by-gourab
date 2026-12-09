"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Loader2 } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { FieldError, FieldLabel, FieldSet } from "@/components/ui/field";
import { Skeleton } from "@/components/ui/skeleton";
import { accountsApi, projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { Account, AccountKind, Assignments, Project } from "@/lib/api/types";
import { errorMessage } from "@/lib/format";
import { ui } from "@/styles/classes";

type Props = {
  project: Project | null;
  onClose: () => void;
};

export function AssignDialog({ project, onClose }: Props) {
  return (
    <Dialog open={project !== null} onOpenChange={(open) => (open ? undefined : onClose())}>
      <DialogContent className={ui.dialogWide}>
        {project ? <AssignLoader key={project.id} project={project} onClose={onClose} /> : null}
      </DialogContent>
    </Dialog>
  );
}

function AssignLoader({ project, onClose }: { project: Project; onClose: () => void }) {
  const vendors = useQuery({ queryKey: queryKeys.accounts("vendors"), queryFn: () => accountsApi.list("vendors") });
  const engineers = useQuery({ queryKey: queryKeys.accounts("engineers"), queryFn: () => accountsApi.list("engineers") });
  const current = useQuery({
    queryKey: queryKeys.assignments(project.id),
    queryFn: () => projectsApi.assignments(project.id),
    staleTime: 0,
  });

  const failure = vendors.error ?? engineers.error ?? current.error;
  const ready = vendors.data && engineers.data && current.data;

  return (
    <>
      <DialogHeader>
        <DialogTitle>Assign people to “{project.title}”</DialogTitle>
        <DialogDescription>
          Tick everyone who works on this project. People left unticked are removed from it.
        </DialogDescription>
      </DialogHeader>
      {failure ? <FieldError>{errorMessage(failure)}</FieldError> : null}
      {!ready && !failure ? <Skeleton className={ui.skeletonBlock} /> : null}
      {ready ? (
        <AssignForm
          project={project}
          vendors={vendors.data}
          engineers={engineers.data}
          initial={current.data}
          onClose={onClose}
        />
      ) : null}
    </>
  );
}

interface FormProps {
  project: Project;
  vendors: Account[];
  engineers: Account[];
  initial: Assignments;
  onClose: () => void;
}

function AssignForm({ project, vendors, engineers, initial, onClose }: FormProps) {
  const queryClient = useQueryClient();
  const [vendorIds, setVendorIds] = useState<number[]>(() => initial.vendors.map((person) => person.id));
  const [engineerIds, setEngineerIds] = useState<number[]>(() => initial.engineers.map((person) => person.id));
  const [error, setError] = useState<string | null>(null);

  const save = useMutation({
    mutationFn: () => projectsApi.assign(project.id, { vendorIds, engineerIds }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.assignments(project.id) });
      toast.success("People updated");
      onClose();
    },
    onError: (failure) => setError(errorMessage(failure)),
  });

  return (
    <>
      <div className={ui.stack}>
        <PeoplePicker legend="Vendors" kind="vendors" people={vendors} selected={vendorIds} onChange={setVendorIds} />
        <PeoplePicker legend="Engineers" kind="engineers" people={engineers} selected={engineerIds} onChange={setEngineerIds} />
        {error ? <FieldError>{error}</FieldError> : null}
      </div>
      <DialogFooter>
        <Button variant="outline" onClick={onClose}>
          Cancel
        </Button>
        <Button disabled={save.isPending} onClick={() => save.mutate()}>
          {save.isPending ? <Loader2 className={ui.iconSpin} /> : null}
          Save people
        </Button>
      </DialogFooter>
    </>
  );
}

interface PickerProps {
  legend: string;
  kind: AccountKind;
  people: Account[];
  selected: number[];
  onChange: (ids: number[]) => void;
}

function PeoplePicker({ legend, kind, people, selected, onChange }: PickerProps) {
  function toggle(id: number, checked: boolean) {
    onChange(checked ? [...selected, id] : selected.filter((existing) => existing !== id));
  }

  return (
    <FieldSet>
      <p className={ui.strong}>{legend}</p>
      {people.length === 0 ? <p className={ui.mutedSmall}>No {kind} yet. Create some under People first.</p> : null}
      <div className={ui.peopleList}>
        {people.map((person) => (
          <div key={person.id} className={ui.personRow}>
            <Checkbox
              id={`${kind}-${person.id}`}
              checked={selected.includes(person.id)}
              onCheckedChange={(checked) => toggle(person.id, checked)}
            />
            <FieldLabel htmlFor={`${kind}-${person.id}`}>
              {person.name}
              <span className={ui.mutedSmall}>{person.email ?? person.phone}</span>
              {person.active ? null : <Badge variant="secondary">Inactive</Badge>}
            </FieldLabel>
          </div>
        ))}
      </div>
    </FieldSet>
  );
}
