"use client";

import type { ReactNode } from "react";
import { AppSidebar } from "@/components/layout/app-sidebar";
import { AuthGuard } from "@/components/layout/auth-guard";
import { ThemeToggle } from "@/components/layout/theme-toggle";
import { SidebarInset, SidebarProvider, SidebarTrigger } from "@/components/ui/sidebar";
import { ui } from "@/styles/classes";

export function AdminShell({ children }: { children: ReactNode }) {
  return (
    <AuthGuard role="ADMIN">
      <SidebarProvider>
        <AppSidebar />
        <SidebarInset className={ui.shellInset}>
          <div className={ui.headerBar}>
            <SidebarTrigger />
            <div className={ui.headerSpacer} />
            <ThemeToggle />
          </div>
          {children}
        </SidebarInset>
      </SidebarProvider>
    </AuthGuard>
  );
}
