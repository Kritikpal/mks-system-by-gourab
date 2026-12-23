"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { APP_NAME } from "@/config/env";
import { ADMIN_NAV, type NavItem } from "@/config/nav";
import { ROUTES } from "@/config/routes";
import { useAuth } from "@/providers/auth-provider";
import { ui } from "@/styles/classes";

function isActive(item: NavItem, pathname: string): boolean {
  return [item.href, ...(item.also ?? [])].some((href) => pathname === href || pathname.startsWith(`${href}/`));
}

export function AppSidebar({ open }: { open: boolean }) {
  const pathname = usePathname();
  const router = useRouter();
  const { user, logout } = useAuth();

  function signOut() {
    logout();
    router.replace(ROUTES.login);
  }

  return (
    <aside className={open ? ui.menu : ui.menuHidden} aria-hidden={!open}>
      <Link href={ROUTES.projects} className={ui.menuBrand}>
        {APP_NAME}
      </Link>
      <nav className={ui.menuList} aria-label="Main navigation">
        {ADMIN_NAV.map((item) => (
          <Link
            key={item.href}
            href={item.href}
            className={ui.menuLink}
            aria-current={isActive(item, pathname) ? "page" : undefined}
          >
            <item.icon />
            {item.label}
          </Link>
        ))}
      </nav>
      <div className={ui.menuUser}>
        <div className="min-w-0">
          <div className={ui.menuUserName}>{user?.name}</div>
          <div className={ui.menuUserRole}>Administrator</div>
        </div>
        <button type="button" className={ui.menuSignOut} onClick={signOut}>
          Sign out
        </button>
      </div>
    </aside>
  );
}
