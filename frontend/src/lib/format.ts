const dateFormat = new Intl.DateTimeFormat(undefined, { dateStyle: "medium" });
const dateTimeFormat = new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" });

export const EMPTY_VALUE = "—";

export function formatDate(value: string | null): string {
  return value ? dateFormat.format(new Date(value)) : EMPTY_VALUE;
}

export function formatDateTime(value: string | null): string {
  return value ? dateTimeFormat.format(new Date(value)) : EMPTY_VALUE;
}

export function formatCount(value: number | null): string {
  return value === null ? EMPTY_VALUE : String(value);
}

/** "2026-02-01T08:00:00" -> "2026-02-01", the value an <input type="date"> expects. */
export function toDateInput(value: string | null): string {
  return value ? value.slice(0, 10) : "";
}

/** An unchanged date keeps its original time of day; a new date starts at midnight. */
export function fromDateInput(value: string, original: string | null): string | null {
  if (!value) {
    return null;
  }
  return original && toDateInput(original) === value ? original : `${value}T00:00:00`;
}

export function initials(name: string): string {
  return name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0]?.toUpperCase() ?? "")
    .join("");
}

export function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : "Something went wrong. Please try again.";
}
