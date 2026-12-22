import type { ProjectStatus, TaskPriority, TaskStatus } from "@/lib/api/types";

export const PROJECT_STATUSES: { value: ProjectStatus; label: string }[] = [
  { value: "PLANNING", label: "Planning" },
  { value: "ACTIVE", label: "Active" },
  { value: "ON_HOLD", label: "On hold" },
  { value: "COMPLETED", label: "Completed" },
];

export const TASK_STATUSES: { value: TaskStatus; label: string }[] = [
  { value: "NOT_STARTED", label: "Not started" },
  { value: "IN_PROGRESS", label: "In progress" },
  { value: "COMPLETED", label: "Completed" },
  { value: "BLOCKED", label: "Blocked" },
];

export const TASK_PRIORITIES: { value: TaskPriority; label: string }[] = [
  { value: "LOW", label: "Low" },
  { value: "NORMAL", label: "Normal" },
  { value: "HIGH", label: "High" },
];

export const ALL_VENDORS = "";

/** The vendors in a list, for its "Vendor" filter. */
export function vendorOptions(names: (string | null)[]): { value: string; label: string }[] {
  const unique = [...new Set(names.filter((name) => name !== null))].sort((a, b) => a.localeCompare(b));
  return [{ value: ALL_VENDORS, label: "All" }, ...unique.map((name) => ({ value: name, label: name }))];
}

export function labelOf<T extends string>(options: { value: T; label: string }[], value: T): string {
  return options.find((option) => option.value === value)?.label ?? value;
}
