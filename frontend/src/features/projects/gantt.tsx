import { useLayoutEffect, useRef, type MutableRefObject, type UIEvent, type ReactNode } from "react";
import type { Task } from "@/lib/api/types";
import { formatDate } from "@/lib/format";
import { dayOf, type ScheduleWindow } from "@/lib/schedule";
import { ui } from "@/styles/classes";

/** Shared by the header and every row: one horizontal position for the whole timeline. */
export interface GanttScroll {
  /** Last position seen, or null until the timeline has been shown. */
  position: MutableRefObject<number | null>;
  /** Where a new timeline starts: today, in the middle of the view. */
  startLeft: number;
}

/**
 * A horizontally scrolling view of the timeline. Every view in the same table moves together, so the
 * header and all rows stay aligned. Only the header shows a scrollbar; rows scroll with the mouse wheel or trackpad.
 */
function GanttViewport({
  scroll,
  className,
  children,
  width,
}: {
  scroll: GanttScroll;
  className: string;
  width: number;
  children: ReactNode;
}) {
  const ref = useRef<HTMLDivElement>(null);
  // A new view starts where the timeline already is, or at today. Re-run when the tasks arrive and move the start.
  useLayoutEffect(() => {
    const element = ref.current;
    if (element) element.scrollLeft = scroll.position.current ?? scroll.startLeft;
  }, [scroll.position, scroll.startLeft]);

  function handleScroll(event: UIEvent<HTMLDivElement>) {
    const left = event.currentTarget.scrollLeft;
    scroll.position.current = left;
    event.currentTarget
      .closest("table")
      ?.querySelectorAll<HTMLElement>("[data-gantt-scroll]")
      .forEach((other) => {
        if (other.scrollLeft !== left) other.scrollLeft = left;
      });
  }

  return (
    <div ref={ref} data-gantt-scroll onScroll={handleScroll} className={className}>
      <div className={ui.ganttTimeline} style={{ width }}>
        {children}
      </div>
    </div>
  );
}

/** Month names across the top of the timeline; each month is as wide as its days. */
export function GanttMonths({ schedule, scroll }: { schedule: ScheduleWindow; scroll: GanttScroll }) {
  return (
    <GanttViewport scroll={scroll} className={ui.ganttHeadScroll} width={schedule.width}>
      <div className={ui.ganttMonths}>
        {schedule.months.map((month) => (
          <span key={month.title} title={month.title} className={ui.ganttMonth} style={{ width: month.width }}>
            {month.label}
          </span>
        ))}
      </div>
    </GanttViewport>
  );
}

/** One task's bar on the timeline, with a line at each month start and the line at today. */
export function GanttBar({
  task,
  schedule,
  today,
  scroll,
}: {
  task: Task;
  schedule: ScheduleWindow;
  today: number;
  scroll: GanttScroll;
}) {
  const line = schedule.position(today);
  return (
    <GanttViewport scroll={scroll} className={ui.ganttRowScroll} width={schedule.width}>
      {schedule.months.slice(1).map((month) => (
        <span key={month.title} className={ui.ganttMonthLine} style={{ left: `${month.left}%` }} aria-hidden="true" />
      ))}
      <Shape task={task} schedule={schedule} />
      {line >= 0 && line <= 100 ? <span className={ui.ganttToday} style={{ left: `${line}%` }} /> : null}
    </GanttViewport>
  );
}

function Shape({ task, schedule }: { task: Task; schedule: ScheduleWindow }) {
  const start = dayOf(task.start) ?? dayOf(task.finish);
  const finish = dayOf(task.finish) ?? start;
  if (start === null || finish === null) {
    return null;
  }
  const left = schedule.position(start);
  const label = `${task.name}, ${formatDate(task.start)} to ${formatDate(task.finish)}`;
  const percent = Math.min(Math.round(task.percentComplete), 100);
  const place = { left: `${left}%`, width: `${schedule.position(finish + 1) - left}%` };
  const title = `${label}, ${percent}% done`;
  if (task.isSummary) {
    return (
      <span title={title} className={ui.ganttSummary} style={place}>
        <span className={ui.ganttLabelLight}>{percent}%</span>
      </span>
    );
  }
  // The figure is drawn twice: dark over the whole bar, light clipped to the done part, so it reads on both colours.
  return (
    <span title={title} className={ui.ganttBar} style={place}>
      <span className={ui.ganttFill} style={{ width: `${percent}%` }} />
      <span className={ui.ganttLabel}>{percent}%</span>
      <span className={ui.ganttLabelLight} style={{ clipPath: `inset(0 ${100 - percent}% 0 0)` }} aria-hidden="true">
        {percent}%
      </span>
    </span>
  );
}
