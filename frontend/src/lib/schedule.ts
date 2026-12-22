import type { Task } from "@/lib/api/types";

const MS_PER_DAY = 86_400_000;
/** Days from which a request that still waits is shown in red. */
export const LONG_WAIT_DAYS = 3;
const WINDOW_MONTHS = 6;
const MONTHS_BEFORE_TODAY = 2;
const dayInIndia = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" });

/** Whole days since 1970 for the date part of an ISO date-time, or null when there is none. */
export function dayOf(value: string | null): number | null {
  const ms = value ? Date.parse(value.slice(0, 10)) : Number.NaN;
  return Number.isNaN(ms) ? null : Math.floor(ms / MS_PER_DAY);
}

/** First day of the month containing `day`, moved by `months`. */
function monthStart(day: number, months = 0): number {
  const date = new Date(day * MS_PER_DAY);
  return Date.UTC(date.getUTCFullYear(), date.getUTCMonth() + months, 1) / MS_PER_DAY;
}

/** Today in India as "2026-12-21": the backend counts delays by that day too. */
export function todayInIndia(): string {
  return dayInIndia.format(new Date());
}

/** Whole days from the India date of a timestamp to today. */
export function daysSince(timestamp: string): number {
  return (Date.parse(todayInIndia()) - Date.parse(dayInIndia.format(new Date(timestamp)))) / MS_PER_DAY;
}

export interface ScheduleWindow {
  months: { label: string; title: string }[];
  /** True when the schedule goes on before or after the months shown. */
  hasEarlier: boolean;
  hasLater: boolean;
  /** Distance from the left edge in percent; below 0 or above 100 is outside the window. */
  position: (day: number) => number;
}

/** Six months of the schedule: from two months before today, or the nearest ones that have tasks, moved by `shift` months. */
export function scheduleWindow(tasks: Task[], today: number, shift: number): ScheduleWindow {
  const days = tasks.flatMap((task) => [dayOf(task.start), dayOf(task.finish)]).filter((day) => day !== null);
  const firstTaskDay = days.length > 0 ? days.reduce((a, b) => Math.min(a, b)) : today;
  const lastTaskDay = days.length > 0 ? days.reduce((a, b) => Math.max(a, b)) : today;
  const latestStart = Math.max(monthStart(firstTaskDay), monthStart(lastTaskDay, 1 - WINDOW_MONTHS));
  const preferred = Math.max(monthStart(today, -MONTHS_BEFORE_TODAY), monthStart(firstTaskDay));
  const first = monthStart(Math.min(preferred, latestStart), shift);
  const end = monthStart(first, WINDOW_MONTHS);
  const months = Array.from({ length: WINDOW_MONTHS }, (_, index) => {
    const date = new Date(monthStart(first, index) * MS_PER_DAY);
    return {
      label: date.toLocaleDateString("en", { month: "short", timeZone: "UTC" }),
      title: date.toLocaleDateString("en", { month: "long", year: "numeric", timeZone: "UTC" }),
    };
  });
  return {
    months,
    hasEarlier: firstTaskDay < first,
    hasLater: lastTaskDay >= end,
    position: (day) => ((day - first) / (end - first)) * 100,
  };
}
