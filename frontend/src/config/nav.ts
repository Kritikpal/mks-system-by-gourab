import type { ComponentType } from "react";
import { AccountsIcon, ProjectsIcon, ReportsIcon, SettingsIcon } from "@/components/layout/menu-icons";
import { ROUTES } from "@/config/routes";

export interface NavItem {
  label: string;
  href: string;
  icon: ComponentType;
  /** Other sections that belong to this item. */
  also?: readonly string[];
}

export const ADMIN_NAV: readonly NavItem[] = [
  { label: "Projects", href: ROUTES.projects, icon: ProjectsIcon, also: [ROUTES.progress] },
  { label: "Accounts", href: ROUTES.vendors, icon: AccountsIcon, also: [ROUTES.engineers] },
  { label: "Reports", href: ROUTES.reports, icon: ReportsIcon },
  { label: "Settings", href: ROUTES.settings, icon: SettingsIcon },
];
