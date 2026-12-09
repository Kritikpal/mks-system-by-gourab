"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import { WEB_ROLES } from "@/config/roles";
import { ApiError, setUnauthorizedHandler } from "@/lib/api/client";
import { authApi } from "@/lib/api/endpoints";
import type { CurrentUser } from "@/lib/api/types";
import { tokenStorage } from "@/lib/auth/token-storage";

interface AuthState {
  user: CurrentUser | null;
  /** True until the stored session has been checked once. */
  loading: boolean;
  login: (username: string, password: string) => Promise<CurrentUser>;
  logout: () => void;
}

const AuthContext = createContext<AuthState | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<CurrentUser | null>(null);
  const [loading, setLoading] = useState(true);

  const logout = useCallback(() => {
    tokenStorage.clear();
    setUser(null);
  }, []);

  useEffect(() => {
    setUnauthorizedHandler(() => setUser(null));
    let active = true;
    async function restore() {
      if (tokenStorage.get()) {
        try {
          const me = await authApi.me();
          if (active) {
            setUser(me);
          }
        } catch {
          tokenStorage.clear();
        }
      }
      if (active) {
        setLoading(false);
      }
    }
    void restore();
    return () => {
      active = false;
      setUnauthorizedHandler(null);
    };
  }, []);

  const login = useCallback(async (username: string, password: string) => {
    const session = await authApi.login(username, password);
    tokenStorage.save(session.token, session.expiresAt);
    const me = await authApi.me();
    if (!WEB_ROLES.includes(me.role)) {
      tokenStorage.clear();
      throw new ApiError(403, "This account cannot use the web app yet.");
    }
    setUser(me);
    return me;
  }, []);

  const value = useMemo(() => ({ user, loading, login, logout }), [user, loading, login, logout]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error("useAuth must be used inside AuthProvider");
  }
  return context;
}
