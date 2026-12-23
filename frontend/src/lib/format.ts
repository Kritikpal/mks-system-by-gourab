const DATE_PARTS = { day: "2-digit", month: "short", year: "numeric" } as const;
const dateFormat = new Intl.DateTimeFormat("en-GB", DATE_PARTS);
const dayMonthFormat = new Intl.DateTimeFormat("en-GB", { day: "2-digit", month: "short" });
const dateTimeFormat = new Intl.DateTimeFormat("en-GB", { ...DATE_PARTS, hour: "2-digit", minute: "2-digit" });

/** "03 Jun 2026". British English shortens September to "Sept"; the design uses three letters for every month. */
function format(formatter: Intl.DateTimeFormat, value: string): string {
  return formatter.format(new Date(value)).replace("Sept", "Sep");
}

export const EMPTY_VALUE = "—";

export function formatDate(value: string | null): string {
  return value ? format(dateFormat, value) : EMPTY_VALUE;
}

/** "28 Nov", for lists where the year is clear; empty when there is no date. */
export function formatDayMonth(value: string | null): string {
  return value ? format(dayMonthFormat, value) : "";
}

export function plural(count: number, one: string, many = `${one}s`): string {
  return `${count.toLocaleString()} ${count === 1 ? one : many}`;
}

export function formatDateTime(value: string | null): string {
  return value ? format(dateTimeFormat, value) : EMPTY_VALUE;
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

/** "₹ 62.99 Cr"; the dash when no amount is entered. */
export function crore(value: number | null): string {
  return value === null ? EMPTY_VALUE : `₹ ${value.toFixed(2)} Cr`;
}

/** The typed amount in crore, or null when the field is empty or not a number. */
export function toCrore(value: string): number | null {
  const amount = Number(value);
  return value.trim() === "" || Number.isNaN(amount) ? null : amount;
}
