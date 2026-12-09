"use client";

import { useQuery } from "@tanstack/react-query";
import { Pencil, Plus } from "lucide-react";
import { useState } from "react";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { PageHeader } from "@/components/layout/page-header";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { AccountFormDialog } from "@/features/accounts/account-form-dialog";
import { accountsApi, queryKeys } from "@/lib/api/endpoints";
import type { Account, AccountKind } from "@/lib/api/types";
import { EMPTY_VALUE } from "@/lib/format";
import { ui } from "@/styles/classes";

const COLUMNS = 5;

type Props = {
  kind: AccountKind;
  /** Plural title, e.g. "Vendors". */
  title: string;
  /** Singular lower-case noun, e.g. "vendor". */
  noun: string;
};

export function AccountsView({ kind, title, noun }: Props) {
  const accounts = useQuery({ queryKey: queryKeys.accounts(kind), queryFn: () => accountsApi.list(kind) });
  const [creating, setCreating] = useState(false);
  const [editing, setEditing] = useState<Account | null>(null);

  return (
    <div className={ui.page}>
      <PageHeader
        title={title}
        description={`Create ${noun} accounts, change their details, and switch access on or off. Assign them to projects from a project.`}
        actions={
          <Button onClick={() => setCreating(true)}>
            <Plus className={ui.icon} />
            New {noun}
          </Button>
        }
      />
      <Card className={ui.tableCard}>
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Name</TableHead>
              <TableHead>Email</TableHead>
              <TableHead>Phone</TableHead>
              <TableHead>Status</TableHead>
              <TableHead className={ui.actions}>Actions</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {accounts.isPending ? <LoadingRows columns={COLUMNS} /> : null}
            {accounts.isError ? <ErrorRow columns={COLUMNS} error={accounts.error} /> : null}
            {accounts.data?.length === 0 ? <EmptyRow columns={COLUMNS} message={`No ${kind} yet.`} /> : null}
            {accounts.data?.map((account) => (
              <TableRow key={account.id}>
                <TableCell>{account.name}</TableCell>
                <TableCell className={ui.tableCellMuted}>{account.email ?? EMPTY_VALUE}</TableCell>
                <TableCell className={ui.tableCellMuted}>{account.phone ?? EMPTY_VALUE}</TableCell>
                <TableCell>
                  <Badge className={account.active ? ui.statusSuccess : ui.statusMuted}>
                    {account.active ? "Active" : "Inactive"}
                  </Badge>
                </TableCell>
                <TableCell>
                  <div className={ui.actions}>
                    <Button variant="ghost" size="icon" aria-label={`Edit ${account.name}`} onClick={() => setEditing(account)}>
                      <Pencil className={ui.icon} />
                    </Button>
                  </div>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </Card>
      <AccountFormDialog kind={kind} noun={noun} open={creating} onOpenChange={setCreating} />
      <AccountFormDialog
        key={editing?.id}
        kind={kind}
        noun={noun}
        account={editing ?? undefined}
        open={editing !== null}
        onOpenChange={(open) => (open ? undefined : setEditing(null))}
      />
    </div>
  );
}
