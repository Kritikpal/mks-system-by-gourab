"use client";

import { LogOut } from "lucide-react";
import { useRouter } from "next/navigation";
import { Avatar, AvatarFallback } from "@/components/ui/avatar";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { SidebarMenuButton } from "@/components/ui/sidebar";
import { ROUTES } from "@/config/routes";
import { initials } from "@/lib/format";
import { useAuth } from "@/providers/auth-provider";
import { ui } from "@/styles/classes";

export function UserMenu() {
  const { user, logout } = useAuth();
  const router = useRouter();
  if (!user) {
    return null;
  }

  function handleLogout() {
    logout();
    router.replace(ROUTES.login);
  }

  return (
    <DropdownMenu>
      <DropdownMenuTrigger render={<SidebarMenuButton size="lg" />}>
        <Avatar>
          <AvatarFallback>{initials(user.name)}</AvatarFallback>
        </Avatar>
        <div className={ui.userText}>
          <span className={ui.userName}>{user.name}</span>
          <span className={ui.userContact}>{user.email ?? user.phone}</span>
        </div>
      </DropdownMenuTrigger>
      <DropdownMenuContent side="top" align="start" className={ui.menuWidth}>
        <DropdownMenuItem onClick={handleLogout}>
          <LogOut className={ui.icon} />
          Sign out
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
