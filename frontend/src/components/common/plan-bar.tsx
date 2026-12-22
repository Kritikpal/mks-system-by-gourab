import { ui } from "@/styles/classes";

/** Progress as a bar, with a marker at the progress planned to date. The numbers must also be shown as text. */
export function PlanBar({ percent, planned }: { percent: number; planned?: number }) {
  return (
    <div className={ui.planTrack} aria-hidden="true">
      <span className={ui.planFill} style={{ width: `${percent}%` }} />
      {planned === undefined ? null : <span className={ui.planMarker} style={{ left: `min(${planned}%, 100% - 2px)` }} />}
    </div>
  );
}
