"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Loader2 } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { FieldError } from "@/components/ui/field";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { accountsApi, projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { Account, Assignments, Project, Team } from "@/lib/api/types";
import { errorMessage, plural } from "@/lib/format";
import { ui } from "@/styles/classes";

type Props = {
  project: Project | null;
  onClose: () => void;
};

export function AssignDialog({ project, onClose }: Props) {
  return (
    <Dialog open={project !== null} onOpenChange={(open) => (open ? undefined : onClose())}>
      <DialogContent className={ui.dialogTeam}>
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
  // Only for the task and pending counts beside each name; the window works without them.
  const team = useQuery({ queryKey: queryKeys.team(project.id), queryFn: () => projectsApi.team(project.id) });

  const failure = vendors.error ?? engineers.error ?? current.error;
  // Wait for a fresh team: the form saves the whole team, so starting from a stale copy would undo others' changes.
  const ready = vendors.data && engineers.data && current.data && !current.isFetching;

  return (
    <>
      <DialogHeader>
        <DialogTitle>Assign team to {project.title}</DialogTitle>
        <DialogDescription>Tick everyone who works on this project. Anyone you untick is removed from it.</DialogDescription>
      </DialogHeader>
      {failure ? <FieldError>{errorMessage(failure)}</FieldError> : null}
      {!ready && !failure ? <Skeleton className={ui.skeletonBlock} /> : null}
      {ready ? (
        <AssignForm
          project={project}
          vendors={vendors.data}
          engineers={engineers.data}
          initial={current.data}
          team={team.data}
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
  team: Team | undefined;
  onClose: () => void;
}

function AssignForm({ project, vendors, engineers, initial, team, onClose }: FormProps) {
  const queryClient = useQueryClient();
  const [vendorIds, setVendorIds] = useState<number[]>(() => initial.vendors.map((person) => person.id));
  const [engineerIds, setEngineerIds] = useState<number[]>(() => initial.engineers.map((person) => person.id));
  const [filter, setFilter] = useState("");
  const [error, setError] = useState<string | null>(null);

  const save = useMutation({
    mutationFn: () => projectsApi.assign(project.id, { vendorIds, engineerIds }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.projects }),
        queryClient.invalidateQueries({ queryKey: queryKeys.project(project.id) }),
      ]);
      toast.success("Team saved");
      onClose();
    },
    onError: (failure) => setError(errorMessage(failure)),
  });

  const vendorNotes = new Map(team?.vendors.map((each) => [each.id, plural(each.tasks, "task")]));
  const engineerNotes = new Map(team?.engineers.map((each) => [each.id, `${each.pending} pending`]));

  return (
    <>
      <div className={ui.stack}>
        <Input
          type="search"
          aria-label="Filter accounts"
          placeholder="Filter by name, email or phone"
          value={filter}
          onChange={(event) => setFilter(event.target.value)}
        />
        <div className={ui.pickerColumns}>
          <PeoplePicker legend="Vendors" people={vendors} selected={vendorIds} onChange={setVendorIds} notes={vendorNotes} filter={filter} />
          <PeoplePicker
            legend="Engineers"
            people={engineers}
            selected={engineerIds}
            onChange={setEngineerIds}
            notes={engineerNotes}
            filter={filter}
            footnote="Engineers approve or reject the progress vendors report on this project."
          />
        </div>
        <p className={ui.warnNote}>Removing a vendor leaves their tasks unassigned. The task counts show who still has work here.</p>
        {error ? <FieldError>{error}</FieldError> : null}
      </div>
      <DialogFooter>
        <Button variant="outline" onClick={onClose}>
          Cancel
        </Button>
        <Button disabled={save.isPending} onClick={() => save.mutate()}>
          {save.isPending ? <Loader2 className={ui.iconSpin} /> : null}
          Save team
        </Button>
      </DialogFooter>
    </>
  );
}

interface PickerProps {
  legend: string;
  people: Account[];
  selected: number[];
  onChange: (ids: number[]) => void;
  notes: Map<number, string>;
  filter: string;
  footnote?: string;
}

function matches(person: Account, filter: string) {
  const needle = filter.trim().toLowerCase();
  return !needle || [person.name, person.email, person.phone].some((value) => value?.toLowerCase().includes(needle));
}

function PeoplePicker({ legend, people, selected, onChange, notes, filter, footnote }: PickerProps) {
  function toggle(id: number, checked: boolean) {
    onChange(checked ? [...selected, id] : selected.filter((existing) => existing !== id));
  }
  const shown = people.filter((person) => matches(person, filter));

  return (
    <fieldset className={ui.pickerGroup}>
      <legend className={ui.pickerLegend}>
        {legend} <span className={ui.mutedNormal}>{selected.length} of {people.length} ticked</span>
      </legend>
      {people.length === 0 ? <p className={ui.mutedSmall}>No {legend.toLowerCase()} yet. Add them under Accounts first.</p> : null}
      {people.length > 0 && shown.length === 0 ? <p className={ui.mutedSmall}>Nobody matches the filter.</p> : null}
      {shown.length > 0 ? (
        <div className={ui.pickerList}>
          {shown.map((person) => {
            const checked = selected.includes(person.id);
            // An inactive account can be unticked but not newly added.
            const locked = !person.active && !checked;
            const note = notes.get(person.id);
            return (
              <label key={person.id} className={ui.pickerRow}>
                <input
                  type="checkbox"
                  className={ui.pickerCheckbox}
                  checked={checked}
                  disabled={locked}
                  onChange={(event) => toggle(person.id, event.target.checked)}
                />
                <span className={ui.pickerName}>
                  <span className={person.active ? ui.pickerTitle : ui.pickerTitleMuted}>{person.name}</span>
                  <span className={ui.noteText}>{person.email ?? person.phone}</span>
                </span>
                {person.active ? (checked && note ? <span className={ui.mutedSmallNowrap}>{note}</span> : null) : (
                  <span className={`${ui.chip} ${ui.chipGrey}`}>Inactive</span>
                )}
              </label>
            );
          })}
        </div>
      ) : null}
      {footnote ? <p className={ui.pickerFootnote}>{footnote}</p> : null}
    </fieldset>
  );
}
