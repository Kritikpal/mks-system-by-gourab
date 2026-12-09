const KEY = "dam.session";

interface StoredSession {
  token: string;
  expiresAt: string;
}

function isBrowser(): boolean {
  return typeof window !== "undefined";
}

export const tokenStorage = {
  save(token: string, expiresAt: string): void {
    if (isBrowser()) {
      window.localStorage.setItem(KEY, JSON.stringify({ token, expiresAt } satisfies StoredSession));
    }
  },

  /** Returns the token, or null when none is stored or it has expired. */
  get(): string | null {
    if (!isBrowser()) {
      return null;
    }
    const raw = window.localStorage.getItem(KEY);
    if (!raw) {
      return null;
    }
    try {
      const session = JSON.parse(raw) as StoredSession;
      if (Date.parse(session.expiresAt) <= Date.now()) {
        window.localStorage.removeItem(KEY);
        return null;
      }
      return session.token;
    } catch {
      window.localStorage.removeItem(KEY);
      return null;
    }
  },

  clear(): void {
    if (isBrowser()) {
      window.localStorage.removeItem(KEY);
    }
  },
};
