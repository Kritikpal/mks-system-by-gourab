import type { Task } from "@/lib/api/types";

const MS_PER_DAY = 86_400_000;
/** Days from which a request that still waits is shown in red. */
export const LONG_WAIT_DAYS = 3;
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

/** Pixels per day on the timeline; the whole project is scrolled sideways at this scale. */
export const PX_PER_DAY = 3;

export interface TimelineMonth {
  label: string;
  title: string;
  /** Left edge in percent of the whole timeline. */
  left: number;
  /** Width in pixels. */
  width: number;
}

export interface ScheduleWindow {
  months: TimelineMonth[];
  /** Full width of the timeline in pixels. */
  width: number;
  /** Distance from the left edge in percent; below 0 or above 100 is outside the timeline. */
  position: (day: number) => number;
}

/** Every month from the first task (or today, if earlier) to the last task (or today, if later). */
export function scheduleWindow(tasks: Task[], today: number): ScheduleWindow {
  const days = tasks.flatMap((task) => [dayOf(task.start), dayOf(task.finish)]).filter((day) => day !== null);
  const earliest = days.length > 0 ? Math.min(...days, today) : today;
  const latest = days.length > 0 ? Math.max(...days, today) : today;
  const first = monthStart(earliest);
  const end = monthStart(latest, 1);
  const total = end - first;
  const months: TimelineMonth[] = [];
  for (let month = 0; monthStart(first, month) < end; month += 1) {
    const from = monthStart(first, month);
    const to = monthStart(first, month + 1);
    const date = new Date(from * MS_PER_DAY);
    months.push({
      label: date.toLocaleDateString("en", { month: "short", year: "2-digit", timeZone: "UTC" }),
      title: date.toLocaleDateString("en", { month: "long", year: "numeric", timeZone: "UTC" }),
      left: ((from - first) / total) * 100,
      width: (to - from) * PX_PER_DAY,
    });
  }
  return {
    months,
    width: total * PX_PER_DAY,
    position: (day) => ((day - first) / total) * 100,
  };
}
