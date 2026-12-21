import { BarChart3, FolderKanban, HardHat, LayoutDashboard, Settings, Truck, type LucideIcon } from "lucide-react";
import { ROUTES } from "@/config/routes";

export interface NavItem {
  label: string;
  href: string;
  icon: LucideIcon;
  /** True when only the exact path should mark the item active. */
  exact?: boolean;
}

export interface NavGroup {
  label: string;
  items: NavItem[];
}

export const ADMIN_NAV: NavGroup[] = [
  {
    label: "Overview",
    items: [{ label: "Dashboard", href: ROUTES.admin, icon: LayoutDashboard, exact: true }],
  },
  {
    label: "Manage",
    items: [
      { label: "Projects", href: ROUTES.projects, icon: FolderKanban },
    ],
  },
  {
    label: "People",
    items: [
      { label: "Vendors", href: ROUTES.vendors, icon: Truck },
      { label: "Engineers", href: ROUTES.engineers, icon: HardHat },
    ],
  },
  {
    label: "System",
    items: [
      { label: "Configuration", href: ROUTES.configuration, icon: Settings },
      { label: "Reports", href: ROUTES.reports, icon: BarChart3 },
    ],
  },
];
