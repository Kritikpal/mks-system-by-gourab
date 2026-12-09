"use client";

import { Loader2 } from "lucide-react";
import { useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";
import { ROUTES } from "@/config/routes";
import type { Role } from "@/config/roles";
import { useAuth } from "@/providers/auth-provider";
import { ui } from "@/styles/classes";

type Props = {
  role: Role;
  children: ReactNode;
};

/** Shows the page only to a signed-in user with the given role; everyone else goes to the login page. */
export function AuthGuard({ role, children }: Props) {
  const { user, loading } = useAuth();
  const router = useRouter();
  const allowed = user?.role === role;

  useEffect(() => {
    if (!loading && !allowed) {
      router.replace(ROUTES.login);
    }
  }, [loading, allowed, router]);

  if (loading || !allowed) {
    return (
      <div className={ui.fillScreen}>
        <Loader2 className={ui.iconSpin} aria-label="Loading" />
      </div>
    );
  }
  return <>{children}</>;
}
