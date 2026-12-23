"use client";

import { Menu } from "lucide-react";
import { useState, type ReactNode } from "react";
import { AppSidebar } from "@/components/layout/app-sidebar";
import { AuthGuard } from "@/components/layout/auth-guard";
import { GlobalSearch } from "@/components/layout/global-search";
import { Button } from "@/components/ui/button";
import { ChatSheet } from "@/features/chat/chat-sheet";
import { ui } from "@/styles/classes";

export function AdminShell({ children }: { children: ReactNode }) {
  const [isSidebarOpen, setSidebarOpen] = useState(true);
  return (
    <AuthGuard role="ADMIN">
      <div className={ui.shell}>
        <AppSidebar open={isSidebarOpen} />
        <div className={ui.shellBody}>
          <div className={ui.topBar}>
            <div className={ui.topBarStart}>
              <Button
                variant="ghost"
                size="icon"
                aria-label={isSidebarOpen ? "Hide sidebar" : "Show sidebar"}
                aria-expanded={isSidebarOpen}
                title={isSidebarOpen ? "Hide sidebar" : "Show sidebar"}
                onClick={() => setSidebarOpen((open) => !open)}
              >
                <Menu aria-hidden="true" />
              </Button>
              <GlobalSearch />
            </div>
            <ChatSheet />
          </div>
          <main className={ui.shellMain}>{children}</main>
        </div>
      </div>
    </AuthGuard>
  );
}
