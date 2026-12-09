"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Loader2 } from "lucide-react";
import { useState, type FormEvent } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Field, FieldDescription, FieldError, FieldGroup, FieldLabel } from "@/components/ui/field";
import { Input } from "@/components/ui/input";
import { Switch } from "@/components/ui/switch";
import { accountsApi, queryKeys } from "@/lib/api/endpoints";
import type { Account, AccountKind } from "@/lib/api/types";
import { errorMessage } from "@/lib/format";
import { ui } from "@/styles/classes";

const MIN_PASSWORD = 8;

type Props = {
  kind: AccountKind;
  /** Singular label shown in the dialog, e.g. "vendor". */
  noun: string;
  /** The account to edit; leave out to create a new one. */
  account?: Account;
  open: boolean;
  onOpenChange: (open: boolean) => void;
};

export function AccountFormDialog({ kind, noun, account, open, onOpenChange }: Props) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className={ui.dialogNarrow}>
        <AccountForm kind={kind} noun={noun} account={account} onDone={() => onOpenChange(false)} />
      </DialogContent>
    </Dialog>
  );
}

interface FormProps {
  kind: AccountKind;
  noun: string;
  account?: Account;
  onDone: () => void;
}

function AccountForm({ kind, noun, account, onDone }: FormProps) {
  const queryClient = useQueryClient();
  const [name, setName] = useState(account?.name ?? "");
  const [email, setEmail] = useState(account?.email ?? "");
  const [phone, setPhone] = useState(account?.phone ?? "");
  const [password, setPassword] = useState("");
  const [active, setActive] = useState(account?.active ?? true);
  const [error, setError] = useState<string | null>(null);

  const save = useMutation({
    mutationFn: () => {
      const input = {
        name: name.trim(),
        email: email.trim() || null,
        phone: phone.trim() || null,
        ...(password ? { password } : {}),
      };
      return account
        ? accountsApi.update(kind, account.id, { ...input, active })
        : accountsApi.create(kind, input);
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.accounts(kind) });
      toast.success(account ? "Account updated" : "Account created");
      onDone();
    },
    onError: (failure) => setError(errorMessage(failure)),
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    if (!email.trim() && !phone.trim()) {
      setError("Enter an email or a phone number so they can sign in.");
      return;
    }
    if (password && password.length < MIN_PASSWORD) {
      setError(`The password needs at least ${MIN_PASSWORD} characters.`);
      return;
    }
    save.mutate();
  }

  return (
    <form onSubmit={handleSubmit} className={ui.formStack}>
      <DialogHeader>
        <DialogTitle>{account ? `Edit ${noun}` : `New ${noun}`}</DialogTitle>
        <DialogDescription>They sign in with their email or phone number and the password set here.</DialogDescription>
      </DialogHeader>
      <FieldGroup>
        <Field>
          <FieldLabel htmlFor="account-name">Name</FieldLabel>
          <Input id="account-name" value={name} onChange={(event) => setName(event.target.value)} required />
        </Field>
        <Field>
          <FieldLabel htmlFor="account-email">Email</FieldLabel>
          <Input id="account-email" type="email" value={email} onChange={(event) => setEmail(event.target.value)} />
        </Field>
        <Field>
          <FieldLabel htmlFor="account-phone">Phone</FieldLabel>
          <Input id="account-phone" type="tel" value={phone} onChange={(event) => setPhone(event.target.value)} />
          <FieldDescription>Digits only, with an optional leading +.</FieldDescription>
        </Field>
        <Field>
          <FieldLabel htmlFor="account-password">{account ? "New password" : "Password"}</FieldLabel>
          <Input
            id="account-password"
            type="password"
            autoComplete="new-password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            required={!account}
          />
          {account ? <FieldDescription>Leave empty to keep the current password.</FieldDescription> : null}
        </Field>
        {account ? (
          <div className={ui.rowBetween}>
            <FieldLabel htmlFor="account-active">Active (can sign in)</FieldLabel>
            <Switch id="account-active" checked={active} onCheckedChange={setActive} />
          </div>
        ) : null}
        {error ? <FieldError>{error}</FieldError> : null}
      </FieldGroup>
      <DialogFooter>
        <Button type="button" variant="outline" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" disabled={save.isPending || !name.trim()}>
          {save.isPending ? <Loader2 className={ui.iconSpin} /> : null}
          {account ? "Save changes" : `Create ${noun}`}
        </Button>
      </DialogFooter>
    </form>
  );
}
