import type { Task } from "@/lib/api/types";
import { formatDate } from "@/lib/format";
import { dayOf, type ScheduleWindow } from "@/lib/schedule";
import { ui } from "@/styles/classes";

export function GanttMonths({ schedule }: { schedule: ScheduleWindow }) {
  return (
    <div className={ui.ganttMonths}>
      {schedule.months.map((month) => (
        <span key={month.title} title={month.title} className={ui.ganttMonth}>
          {month.label}
        </span>
      ))}
    </div>
  );
}

/** One task's bar in the months shown, and the line at today. */
export function GanttBar({ task, schedule, today }: { task: Task; schedule: ScheduleWindow; today: number }) {
  const line = schedule.position(today);
  return (
    <div className={ui.ganttArea}>
      <div className={ui.ganttClip}>
        <Shape task={task} schedule={schedule} />
        {line >= 0 && line <= 100 ? <span className={ui.ganttToday} style={{ left: `${line}%` }} /> : null}
      </div>
    </div>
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
  if (task.isMilestone) {
    return <span title={label} className={ui.ganttMilestone} style={{ left: `${left}%` }} />;
  }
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
