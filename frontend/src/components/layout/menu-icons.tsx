import type { ReactNode } from "react";
import { ui } from "@/styles/classes";

/** The line icons of the approved design. */
function MenuIcon({ children }: { children: ReactNode }) {
  return (
    <svg
      aria-hidden="true"
      className={ui.menuIcon}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      {children}
    </svg>
  );
}

export function ProjectsIcon() {
  return (
    <MenuIcon>
      <path d="M3 6h6l2 2h10v11H3z" />
    </MenuIcon>
  );
}

export function AccountsIcon() {
  return (
    <MenuIcon>
      <circle cx="12" cy="8" r="3.5" />
      <path d="M5 20v-1a7 7 0 0 1 14 0v1" />
    </MenuIcon>
  );
}

export function ReportsIcon() {
  return (
    <MenuIcon>
      <path d="M5 20V11M12 20V4M19 20v-6" />
    </MenuIcon>
  );
}

export function SettingsIcon() {
  return (
    <MenuIcon>
      <path d="M4 7h10M18 7h2M4 17h2M10 17h10" />
      <circle cx="16" cy="7" r="2" />
      <circle cx="8" cy="17" r="2" />
    </MenuIcon>
  );
}
