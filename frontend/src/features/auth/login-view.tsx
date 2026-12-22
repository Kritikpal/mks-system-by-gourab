"use client";

import { Loader2 } from "lucide-react";
import { useRouter } from "next/navigation";
import { useEffect, useState, type FormEvent } from "react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { APP_NAME } from "@/config/env";
import { ROUTES } from "@/config/routes";
import { ApiError } from "@/lib/api/client";
import { errorMessage } from "@/lib/format";
import { useAuth } from "@/providers/auth-provider";
import { ui } from "@/styles/classes";

const UNAUTHORIZED = 401;

function loginError(failure: unknown): string {
  return failure instanceof ApiError && failure.status === UNAUTHORIZED
    ? "That email or phone and password do not match. Try again."
    : errorMessage(failure);
}

export function LoginView() {
  const { user, loading, login } = useAuth();
  const router = useRouter();
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (!loading && user) {
      router.replace(ROUTES.projects);
    }
  }, [loading, user, router]);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      await login(username.trim(), password);
      router.replace(ROUTES.projects);
    } catch (failure) {
      setError(loginError(failure));
      setSubmitting(false);
    }
  }

  return (
    <div className={ui.signIn}>
      <div className={ui.signInAside}>
        <div className={ui.signInBrand}>{APP_NAME}</div>
        <div>
          <p className={ui.signInHeadline}>Planned against actual, for every project.</p>
          <p className={ui.signInText}>
            Schedules, quantities and site progress reports in one place for the project office, engineers and vendors.
          </p>
        </div>
        <div className={ui.signInHelp}>Need an account? Ask your project administrator.</div>
      </div>
      <main className={ui.signInMain}>
        <form onSubmit={handleSubmit} className={ui.signInForm}>
          <div>
            <h1 className={ui.pageTitle}>Sign in</h1>
            <p className={ui.signInHint}>Use the email or phone number on your account.</p>
          </div>
          <div className={ui.signInField}>
            <label htmlFor="username" className={ui.strong}>
              Email or phone
            </label>
            <Input
              id="username"
              className={ui.signInInput}
              autoComplete="username"
              value={username}
              onChange={(event) => setUsername(event.target.value)}
              required
            />
          </div>
          <div className={ui.signInField}>
            <label htmlFor="password" className={ui.strong}>
              Password
            </label>
            <Input
              id="password"
              type="password"
              className={ui.signInInput}
              autoComplete="current-password"
              aria-invalid={error !== null}
              aria-describedby={error ? "password-error" : undefined}
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              required
            />
            {error ? (
              <p id="password-error" role="alert" className={ui.signInError}>
                {error}
              </p>
            ) : null}
          </div>
          <Button type="submit" size="lg" disabled={submitting}>
            {submitting ? <Loader2 className={ui.iconSpin} /> : null}
            Sign in
          </Button>
        </form>
      </main>
    </div>
  );
}
