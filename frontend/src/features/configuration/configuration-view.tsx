"use client";

import { PageHeader } from "@/components/layout/page-header";
import { ui } from "@/styles/classes";

export function ConfigurationView() {
  return (
    <div className={ui.page}>
      <PageHeader title="Configuration" />
    </div>
  );
}
