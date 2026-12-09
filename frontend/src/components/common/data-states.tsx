import { Inbox, TriangleAlert } from "lucide-react";
import type { ReactNode } from "react";
import { Skeleton } from "@/components/ui/skeleton";
import { TableCell, TableRow } from "@/components/ui/table";
import { errorMessage } from "@/lib/format";
import { ui } from "@/styles/classes";

const SKELETON_ROWS = 4;

/** A full-width table row for loading, error and empty states. */
function MessageRow({ columns, children }: { columns: number; children: ReactNode }) {
  return (
    <TableRow>
      <TableCell colSpan={columns} className={ui.tableCellMuted}>
        <div className={ui.row}>{children}</div>
      </TableCell>
    </TableRow>
  );
}

export function LoadingRows({ columns }: { columns: number }) {
  return Array.from({ length: SKELETON_ROWS }, (_, row) => (
    <TableRow key={row}>
      {Array.from({ length: columns }, (_, cell) => (
        <TableCell key={cell}>
          <Skeleton className={ui.skeletonLine} />
        </TableCell>
      ))}
    </TableRow>
  ));
}

export function ErrorRow({ columns, error }: { columns: number; error: unknown }) {
  return (
    <MessageRow columns={columns}>
      <TriangleAlert className={ui.icon} />
      {errorMessage(error)}
    </MessageRow>
  );
}

export function EmptyRow({ columns, message }: { columns: number; message: string }) {
  return (
    <MessageRow columns={columns}>
      <Inbox className={ui.icon} />
      {message}
    </MessageRow>
  );
}
