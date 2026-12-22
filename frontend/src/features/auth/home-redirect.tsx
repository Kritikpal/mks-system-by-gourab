"use client";

import { Loader2 } from "lucide-react";
import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { ROUTES } from "@/config/routes";
import { useAuth } from "@/providers/auth-provider";
import { ui } from "@/styles/classes";

/** The root path has no content: it sends people to their start page or to the login page. */
export function HomeRedirect() {
  const { user, loading } = useAuth();
  const router = useRouter();

  useEffect(() => {
    if (!loading) {
      router.replace(user ? ROUTES.projects : ROUTES.login);
    }
  }, [loading, user, router]);

  return (
    <div className={ui.fillScreen}>
      <Loader2 className={ui.iconSpin} aria-label="Loading" />
    </div>
  );
}
