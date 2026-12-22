import type { ReactNode } from "react";
import { TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { ui } from "@/styles/classes";

export interface Column {
  label: ReactNode;
  /** Share of the table's width, e.g. "24%". */
  width: string;
  numeric?: boolean;
}

export function ColumnHeaders({ columns }: { columns: readonly Column[] }) {
  return (
    <TableHeader>
      <TableRow>
        {columns.map((column, index) => (
          <TableHead
            key={index}
            scope="col"
            style={{ width: column.width }}
            className={column.numeric ? ui.numeric : undefined}
          >
            {column.label}
          </TableHead>
        ))}
      </TableRow>
    </TableHeader>
  );
}
