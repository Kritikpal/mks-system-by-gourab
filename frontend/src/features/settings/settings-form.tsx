"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Loader2 } from "lucide-react";
import { useState, type FormEvent, type ReactNode } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { FieldError } from "@/components/ui/field";
import { Input } from "@/components/ui/input";
import { Switch } from "@/components/ui/switch";
import { queryKeys, settingsApi } from "@/lib/api/endpoints";
import type { Settings, SettingsInput } from "@/lib/api/types";
import { errorMessage, formatDate } from "@/lib/format";
import { ui } from "@/styles/classes";

/** Numbers are kept as typed, so a field can be empty while it is being edited. */
type FormValues = {
  [K in keyof SettingsInput]: SettingsInput[K] extends boolean ? boolean : string;
};
type NumberField = "delayAfterDays" | "repeatEveryDays" | "maxAlertsPerTask";
type RecipientField = "notifyVendor" | "notifyEngineers" | "notifyAdmins";

const RECIPIENTS: { field: RecipientField; label: string }[] = [
  { field: "notifyVendor", label: "Assigned vendor" },
  { field: "notifyEngineers", label: "Engineers on the project" },
  { field: "notifyAdmins", label: "Administrators" },
];

function toValues(settings: Settings): FormValues {
  return {
    emailEnabled: settings.emailEnabled,
    delayAfterDays: String(settings.delayAfterDays),
    notifyVendor: settings.notifyVendor,
    notifyEngineers: settings.notifyEngineers,
    notifyAdmins: settings.notifyAdmins,
    repeatEveryDays: String(settings.repeatEveryDays),
    maxAlertsPerTask: String(settings.maxAlertsPerTask),
    sendTime: settings.sendTime,
  };
}

function toInput(values: FormValues): SettingsInput {
  return {
    ...values,
    delayAfterDays: Number(values.delayAfterDays),
    repeatEveryDays: Number(values.repeatEveryDays),
    maxAlertsPerTask: Number(values.maxAlertsPerTask),
  };
}

function lastSavedText({ updatedAt, updatedBy }: Settings): string {
  return updatedAt
    ? `Last changed${updatedBy ? ` by ${updatedBy}` : ""} on ${formatDate(updatedAt)}.`
    : "Not saved yet. Automatic delay alerts start after the first save.";
}

export function SettingsForm({ settings }: { settings: Settings }) {
  const queryClient = useQueryClient();
  const [edits, setEdits] = useState<Partial<FormValues>>({});
  const saved = toValues(settings);
  const values: FormValues = { ...saved, ...edits };
  const changes = (Object.keys(saved) as (keyof FormValues)[]).filter((key) => values[key] !== saved[key]).length;

  const save = useMutation({
    mutationFn: () => settingsApi.update(toInput(values)),
    onSuccess: (updated) => {
      queryClient.setQueryData(queryKeys.settings, updated);
      setEdits({});
      // The delay rule decides which tasks the project screens list as delayed.
      void queryClient.invalidateQueries({ queryKey: queryKeys.projects });
      toast.success("Settings saved");
    },
  });

  function edit(change: Partial<FormValues>) {
    // A field put back to its saved value is no longer an edit, so it cannot overwrite a newer saved value.
    setEdits((current) =>
      Object.fromEntries(
        Object.entries({ ...current, ...change }).filter(([key, value]) => value !== saved[key as keyof FormValues]),
      ),
    );
  }

  function discard() {
    setEdits({});
    save.reset();
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    save.mutate();
  }

  function numberInput(field: NumberField, label: string, min: number, max: number) {
    return (
      <Input
        type="number"
        className={ui.numberInput}
        aria-label={label}
        min={min}
        max={max}
        required
        readOnly={save.isPending}
        value={values[field]}
        onChange={(event) => edit({ [field]: event.target.value })}
      />
    );
  }

  return (
    <form onSubmit={handleSubmit} className={ui.settingsForm}>
      <section className={ui.settingsPanel} aria-label="Email">
        <SettingRow
          title="Send email"
          hint="Every alert and reminder below is sent by email. Turn off to pause them all, for example during a data import."
        >
          <label className={ui.settingSwitch}>
            <Switch
              aria-label="Send email"
              checked={values.emailEnabled}
              disabled={save.isPending}
              onCheckedChange={(checked) => edit({ emailEnabled: checked })}
            />
            {values.emailEnabled ? "On" : "Off"}
          </label>
        </SettingRow>
      </section>

      <section className={ui.settingsPanel} aria-labelledby="delay-alerts">
        <div className={ui.settingsHeading}>
          <h2 id="delay-alerts" className={ui.sectionTitle}>
            Delay alerts
          </h2>
          <p className={ui.pageSubtitle}>Sent when a task passes its finish date without being completed.</p>
        </div>
        <SettingRow
          title="Flag a task as delayed"
          hint="Days past the finish date before the task counts as delayed."
        >
          <div className={ui.settingLine}>
            {numberInput("delayAfterDays", "days after its finish date", 0, 365)}
            days after its finish date
          </div>
        </SettingRow>
        <SettingRow title="Who is emailed" hint="The assigned vendor is the one who can act on it.">
          {RECIPIENTS.map(({ field, label }) => (
            <label key={field} className={ui.settingLine}>
              <input
                type="checkbox"
                className={ui.nativeCheckbox}
                checked={values[field]}
                disabled={save.isPending}
                onChange={(event) => edit({ [field]: event.target.checked })}
              />
              {label}
            </label>
          ))}
        </SettingRow>
        <SettingRow title="Repeat" hint="Stops as soon as the task is completed or its dates change.">
          <div className={ui.settingLine}>
            {numberInput("repeatEveryDays", "days between alerts", 1, 365)}
            days between alerts
          </div>
          <div className={ui.settingLine}>
            {numberInput("maxAlertsPerTask", "alerts at most for one task", 1, 100)}
            alerts at most for one task
          </div>
        </SettingRow>
        <SettingRow title="Sending time" hint="All of a day's alerts go out together.">
          <div className={ui.settingLine}>
            <Input
              type="time"
              className={ui.timeInput}
              aria-label="Sending time"
              required
              readOnly={save.isPending}
              value={values.sendTime}
              onChange={(event) => edit({ sendTime: event.target.value })}
            />
            India Standard Time
          </div>
        </SettingRow>
      </section>

      <div className={ui.saveBar}>
        <div>
          <p className={ui.noteText}>
            {lastSavedText(settings)}{" "}
            <span role="status">{changes > 0 ? `${changes} unsaved ${changes === 1 ? "change" : "changes"}.` : null}</span>
          </p>
          {save.isError ? <FieldError>{errorMessage(save.error)}</FieldError> : null}
        </div>
        <div className={ui.actions}>
          <Button type="button" variant="outline" onClick={discard} disabled={save.isPending || changes === 0}>
            Discard
          </Button>
          <Button type="submit" disabled={save.isPending || (changes === 0 && settings.updatedAt !== null)}>
            {save.isPending ? <Loader2 className={ui.iconSpin} /> : null}
            Save changes
          </Button>
        </div>
      </div>
    </form>
  );
}

function SettingRow({ title, hint, children }: { title: string; hint: string; children: ReactNode }) {
  return (
    <div role="group" aria-label={title} className={ui.settingRow}>
      <div className={ui.settingText}>
        <div className={ui.settingName}>{title}</div>
        <p className={ui.settingsHint}>{hint}</p>
      </div>
      <div className={ui.settingControl}>{children}</div>
    </div>
  );
}
