"use client";

import { useQuery } from "@tanstack/react-query";
import { MoreHorizontal } from "lucide-react";
import Link from "next/link";
import type { ReactNode } from "react";
import { ColumnHeaders, type Column } from "@/components/common/column-headers";
import { EmptyRow, ErrorRow, LoadingRows } from "@/components/common/data-states";
import { Button } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Table, TableBody, TableCell, TableRow } from "@/components/ui/table";
import { ROUTES } from "@/config/routes";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { Account, Task } from "@/lib/api/types";
import { formatDayMonth, plural } from "@/lib/format";
import { daysSince, LONG_WAIT_DAYS } from "@/lib/schedule";
import { ui } from "@/styles/classes";

const PERSON_COLUMNS: Column[] = [
  { label: "Name", width: "20%" },
  { label: "Email", width: "24%" },
  { label: "Phone", width: "14%" },
];
const ENGINEER_COLUMNS: Column[] = [
  ...PERSON_COLUMNS,
  { label: "Pending", width: "8%", numeric: true },
  { label: "Oldest waiting", width: "11%" },
  { label: "Median to decide", width: "10%", numeric: true },
  { label: "Decided", width: "7%", numeric: true },
  { label: "Actions", width: "6%", numeric: true },
];
const VENDOR_COLUMNS: Column[] = [
  ...PERSON_COLUMNS,
  { label: "Tasks", width: "7%", numeric: true },
  { label: "Delayed", width: "7%", numeric: true },
  { label: "Pending", width: "7%", numeric: true },
  { label: "On time", width: "7%", numeric: true },
  { label: "Last report", width: "8%" },
  { label: "Actions", width: "6%", numeric: true },
];
const MANY_DELAYED = 3;
/** Share of reports on time from which it is good, and below which it is bad. */
const GOOD_ON_TIME = 85;
const BAD_ON_TIME = 70;

type Props = {
  projectId: number;
  tasks: Task[];
  /** Opens the window that sets who is on the project. */
  onChangeTeam: () => void;
};

export function ProjectTeam({ projectId, tasks, onChangeTeam }: Props) {
  const team = useQuery({ queryKey: queryKeys.team(projectId), queryFn: () => projectsApi.team(projectId) });
  const milestones = tasks.filter((task) => task.isMilestone).length;

  function pendingLink(count: number) {
    return count === 0 ? (
      0
    ) : (
      <Link href={ROUTES.project(projectId, "approvals")} className={ui.link}>
        {count}
      </Link>
    );
  }

  return (
    <>
      <People
        title="Engineers"
        columns={ENGINEER_COLUMNS}
        people={team.data?.engineers}
        error={team.error}
        empty="No engineer on this project yet."
        add="Add engineer to project"
        onChangeTeam={onChangeTeam}
        figures={(person) => (
          <>
            <TableCell className={ui.numeric}>{pendingLink(person.pending)}</TableCell>
            <TableCell>
              <Waiting since={person.oldestPendingAt} />
            </TableCell>
            <TableCell className={ui.numeric}>
              {person.medianDaysToDecide === null ? "" : plural(person.medianDaysToDecide, "day")}
            </TableCell>
            <TableCell className={ui.numeric}>{person.decided}</TableCell>
          </>
        )}
      />
      <People
        title="Vendors"
        columns={VENDOR_COLUMNS}
        people={team.data?.vendors}
        error={team.error}
        empty="No vendor on this project yet."
        add="Add vendor to project"
        onChangeTeam={onChangeTeam}
        figures={(person) => (
          <>
            <TableCell className={ui.numeric}>{person.tasks}</TableCell>
            <TableCell className={person.delayed >= MANY_DELAYED ? ui.badNumber : ui.numeric}>{person.delayed}</TableCell>
            <TableCell className={ui.numeric}>{person.pending}</TableCell>
            <TableCell className={onTimeColor(person.onTimePercent)}>
              {person.onTimePercent === null ? "" : `${person.onTimePercent}%`}
            </TableCell>
            <TableCell>{formatDayMonth(person.lastReportAt)}</TableCell>
          </>
        )}
      />
      <p className={ui.tableNote}>
        Figures are for this project only. Decided counts approvals and rejections in the last 30 days. On time is the share
        of reports sent by the due date over the last 30 days.
        {milestones > 0
          ? ` ${milestones} of the ${plural(tasks.length, "task")} ${milestones === 1 ? "is a milestone" : "are milestones"} with no vendor.`
          : ""}
      </p>
    </>
  );
}

export function onTimeColor(percent: number | null): string {
  if (percent === null) {
    return ui.numeric;
  }
  return percent >= GOOD_ON_TIME ? ui.goodNumber : percent >= BAD_ON_TIME ? ui.warnNumber : ui.badNumber;
}

function Waiting({ since }: { since: string | null }) {
  if (!since) {
    return <span className={ui.mutedCell}>Nothing waiting</span>;
  }
  const days = daysSince(since);
  return <span className={days >= LONG_WAIT_DAYS ? ui.late : undefined}>{days === 0 ? "Today" : plural(days, "day")}</span>;
}

interface PeopleProps<T extends Account> {
  title: string;
  columns: Column[];
  /** Undefined while loading. */
  people: T[] | undefined;
  error: Error | null;
  empty: string;
  add: string;
  onChangeTeam: () => void;
  /** The cells between the phone number and the actions. */
  figures: (person: T) => ReactNode;
}

function People<T extends Account>({ title, columns, people, error, empty, add, onChangeTeam, figures }: PeopleProps<T>) {
  return (
    <>
      <div className={ui.panelHeading}>
        <h2 className={ui.sectionTitle}>
          {title} <span className={ui.headingCount}>{people?.length}</span>
        </h2>
        <Button variant="outline" size="sm" onClick={onChangeTeam}>
          {add}
        </Button>
      </div>
      <Table className={ui.teamTable} aria-label={title}>
        <ColumnHeaders columns={columns} />
        <TableBody>
          {!people && !error ? <LoadingRows columns={columns.length} /> : null}
          {error ? <ErrorRow columns={columns.length} error={error} /> : null}
          {people?.length === 0 ? <EmptyRow columns={columns.length} message={empty} /> : null}
          {people?.map((person) => (
            <TableRow key={person.id}>
              <th scope="row" className={ui.rowHeader}>
                {person.name} {person.active ? null : <span className={`${ui.chip} ${ui.chipGrey}`}>Inactive</span>}
              </th>
              <TableCell>{person.email}</TableCell>
              <TableCell>{person.phone}</TableCell>
              {figures(person)}
              <TableCell className={ui.numeric}>
                <DropdownMenu>
                  <DropdownMenuTrigger
                    render={<Button variant="outline" size="sm" aria-label={`More actions for ${person.name}`} />}
                  >
                    <MoreHorizontal className={ui.icon} />
                  </DropdownMenuTrigger>
                  <DropdownMenuContent align="end" className={ui.menuAuto}>
                    {person.email ? (
                      <DropdownMenuItem render={<a href={`mailto:${person.email}`} />}>Send email</DropdownMenuItem>
                    ) : null}
                    <DropdownMenuItem onClick={onChangeTeam}>Change team</DropdownMenuItem>
                  </DropdownMenuContent>
                </DropdownMenu>
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </>
  );
}
