"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useState } from "react";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { PageHeader } from "@/components/layout/page-header";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { ROUTES } from "@/config/routes";
import { AccountFormDialog } from "@/features/accounts/account-form-dialog";
import { onTimeColor } from "@/features/projects/project-team";
import { accountsApi, queryKeys } from "@/lib/api/endpoints";
import type { Account, AccountKind, AccountSummary } from "@/lib/api/types";
import { EMPTY_VALUE } from "@/lib/format";
import { ui } from "@/styles/classes";


const TABS: { kind: AccountKind; label: string; href: string }[] = [
  { kind: "vendors", label: "Vendors", href: ROUTES.vendors },
  { kind: "engineers", label: "Engineers", href: ROUTES.engineers },
];

function matches(account: Account, filter: string): boolean {
  const text = filter.trim().toLowerCase();
  return [account.name, account.email, account.phone].some((value) => value?.toLowerCase().includes(text));
}

type Props = {
  kind: AccountKind;
  /** Singular lower-case noun, e.g. "vendor". */
  noun: string;
};

function OnTimeCell({ account }: { account: AccountSummary }) {
  return account.onTimePercent === null ? (
    <TableCell className={`${ui.numeric} ${ui.mutedCell}`}>No reports</TableCell>
  ) : (
    <TableCell className={onTimeColor(account.onTimePercent)}>{account.onTimePercent}%</TableCell>
  );
}

export function AccountsView({ kind, noun }: Props) {
  const vendors = useQuery({ queryKey: queryKeys.accounts("vendors"), queryFn: () => accountsApi.list("vendors") });
  const engineers = useQuery({
    queryKey: queryKeys.accounts("engineers"),
    queryFn: () => accountsApi.list("engineers"),
  });
  const byKind = { vendors, engineers };
  const accounts = byKind[kind];
  const [filter, setFilter] = useState("");
  const shown = accounts.data?.filter((account) => matches(account, filter));
  const [creating, setCreating] = useState(false);
  const vendorsShown = kind === "vendors";
  const columns = vendorsShown ? 8 : 7;
  const [editing, setEditing] = useState<Account | null>(null);

  return (
    <div className={ui.page}>
      <PageHeader
        title="Accounts"
        description="Every vendor and engineer who can sign in. Vendors report progress, engineers approve it."
        actions={
          <Button onClick={() => setCreating(true)}>Add {noun}</Button>
        }
      />
      <section className={ui.settingsPanel}>
        <div className={ui.accountTabs}>
          <nav className={ui.accountTabList} aria-label="Kind of account">
            {TABS.map((tab) => (
              <Link
                key={tab.kind}
                href={tab.href}
                className={ui.accountTab}
                aria-current={tab.kind === kind ? "page" : undefined}
              >
                {tab.label} {byKind[tab.kind].data?.length}
              </Link>
            ))}
          </nav>
          <Input
            type="search"
            className={ui.accountFilter}
            aria-label={`Filter ${kind}`}
            placeholder="Filter by name, email or phone"
            value={filter}
            onChange={(event) => setFilter(event.target.value)}
          />
        </div>
        <Table className={ui.accountsTable}>
          <TableHeader>
            <TableRow>
              <TableHead>Name</TableHead>
              <TableHead>Email</TableHead>
              <TableHead>Phone</TableHead>
              <TableHead className={ui.numeric}>Projects</TableHead>
              {vendorsShown ? <TableHead className={ui.numeric}>On time</TableHead> : null}
              <TableHead className={ui.numeric}>Pending</TableHead>
              <TableHead>Status</TableHead>
              <TableHead className={ui.numeric}>Actions</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {accounts.isPending ? <LoadingRows columns={columns} /> : null}
            {accounts.isError ? <ErrorRow columns={columns} error={accounts.error} /> : null}
            {accounts.data?.length === 0 ? <EmptyRow columns={columns} message={`No ${kind} yet.`} /> : null}
            {accounts.data && accounts.data.length > 0 && shown?.length === 0 ? (
              <EmptyRow columns={columns} message={`No ${kind} match the filter.`} />
            ) : null}
            {shown?.map((account) => (
              <TableRow key={account.id}>
                <TableCell className={ui.strong}>{account.name}</TableCell>
                <TableCell>{account.email ?? EMPTY_VALUE}</TableCell>
                <TableCell className={ui.noWrap}>{account.phone ?? EMPTY_VALUE}</TableCell>
                <TableCell className={ui.numeric}>{account.projects}</TableCell>
                {vendorsShown ? <OnTimeCell account={account} /> : null}
                <TableCell className={ui.numeric}>{account.pending}</TableCell>
                <TableCell>
                  <span className={`${ui.chip} ${account.active ? ui.chipGreen : ui.chipGrey}`}>
                    {account.active ? "Active" : "Inactive"}
                  </span>
                </TableCell>
                <TableCell className={ui.numeric}>
                  <Button variant="outline" size="sm" onClick={() => setEditing(account)}>
                    Edit<span className={ui.srOnly}> {account.name}</span>
                  </Button>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
        <p className={ui.tableNote}>
          {vendorsShown ? "On time is the share of reports sent by the due date over the last 30 days. " : ""}
          Inactive accounts cannot sign in.
        </p>
      </section>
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
