"use client";

import { useQuery } from "@tanstack/react-query";
import { PageHeader } from "@/components/layout/page-header";
import { Button } from "@/components/ui/button";
import { FieldError } from "@/components/ui/field";
import { Skeleton } from "@/components/ui/skeleton";
import { SettingsForm } from "@/features/settings/settings-form";
import { queryKeys, settingsApi } from "@/lib/api/endpoints";
import { errorMessage } from "@/lib/format";
import { ui } from "@/styles/classes";

export function SettingsView() {
  const settings = useQuery({ queryKey: queryKeys.settings, queryFn: settingsApi.get });
  return (
    <div className={ui.page}>
      <PageHeader
        title="Settings"
        description="Email and delay alert rules that apply to every project. Only administrators can change them."
      />
      {settings.data ? (
        <SettingsForm settings={settings.data} />
      ) : settings.isError ? (
        <div className={ui.rowWrap}>
          <FieldError>{errorMessage(settings.error)}</FieldError>
          <Button variant="outline" onClick={() => settings.refetch()} disabled={settings.isFetching}>
            Try again
          </Button>
        </div>
      ) : (
        <Skeleton className={ui.skeletonBlock} />
      )}
    </div>
  );
}
