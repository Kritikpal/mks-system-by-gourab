"use client";

import type { ReactNode } from "react";
import { AppSidebar } from "@/components/layout/app-sidebar";
import { AuthGuard } from "@/components/layout/auth-guard";
import { GlobalSearch } from "@/components/layout/global-search";
import { ChatSheet } from "@/features/chat/chat-sheet";
import { ui } from "@/styles/classes";

export function AdminShell({ children }: { children: ReactNode }) {
  return (
    <AuthGuard role="ADMIN">
      <div className={ui.shell}>
        <AppSidebar />
        <div className={ui.shellBody}>
          <div className={ui.topBar}>
            <GlobalSearch />
            <ChatSheet />
          </div>
          <main className={ui.shellMain}>{children}</main>
        </div>
      </div>
    </AuthGuard>
  );
}
