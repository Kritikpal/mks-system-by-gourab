"use client";

import { ArrowRight, Loader2 } from "lucide-react";
import { useRouter } from "next/navigation";
import { useEffect, useState, type FormEvent } from "react";
import { PasswordInput } from "@/components/common/password-input";
import { Brand } from "@/components/layout/brand";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader } from "@/components/ui/card";
import { Field, FieldError, FieldGroup, FieldLabel } from "@/components/ui/field";
import { Input } from "@/components/ui/input";
import { ROUTES } from "@/config/routes";
import { errorMessage } from "@/lib/format";
import { useAuth } from "@/providers/auth-provider";
import { ui } from "@/styles/classes";

export function LoginView() {
  const { user, loading, login } = useAuth();
  const router = useRouter();
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (!loading && user) {
      router.replace(ROUTES.admin);
    }
  }, [loading, user, router]);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      await login(username.trim(), password);
      router.replace(ROUTES.admin);
    } catch (failure) {
      setError(errorMessage(failure));
      setSubmitting(false);
    }
  }

  return (
    <main className="relative flex min-h-screen items-center justify-center overflow-hidden p-4 sm:p-6">
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img
        src="/dam-construction.jpg"
        alt="Dam construction site"
        className="absolute inset-0 size-full object-cover"
      />
      <div className="absolute inset-0 bg-black/45 backdrop-blur-[2px]" />

      <Card className="relative z-10 w-full max-w-md border-border/60 bg-card/95 p-6 shadow-2xl backdrop-blur-md sm:p-8">
        <CardHeader className="items-center px-0 pt-0 text-center">
          <div className="mb-1">
            <Brand prominent />
          </div>
          <CardDescription>Sign in to continue</CardDescription>
        </CardHeader>

        <CardContent className="px-0 pb-0">
          <form onSubmit={handleSubmit} className={ui.formStack}>
            <FieldGroup>
              <Field>
                <FieldLabel htmlFor="username">Email or phone</FieldLabel>
                <Input
                  id="username"
                  autoComplete="username"
                  placeholder="admin@example.com"
                  value={username}
                  onChange={(event) => setUsername(event.target.value)}
                  required
                />
              </Field>
              <Field>
                <FieldLabel htmlFor="password">Password</FieldLabel>
                <PasswordInput
                  id="password"
                  autoComplete="current-password"
                  placeholder="••••••••"
                  value={password}
                  onChange={(event) => setPassword(event.target.value)}
                  required
                />
              </Field>
              {error ? <FieldError>{error}</FieldError> : null}
            </FieldGroup>
            <Button type="submit" size="lg" className="mt-2 w-full" disabled={submitting}>
              {submitting ? (
                <Loader2 className={ui.iconSpin} />
              ) : (
                <>
                  Sign in
                  <ArrowRight className={ui.icon} />
                </>
              )}
            </Button>
          </form>
        </CardContent>
      </Card>
    </main>
  );
}
