import type { ProjectStatus } from "@/lib/api/types";
import { labelOf, PROJECT_STATUSES } from "@/lib/labels";
import { ui } from "@/styles/classes";

const STATUS_COLOR: Record<ProjectStatus, string> = {
  PLANNING: ui.chipGrey,
  ACTIVE: ui.chipBlue,
  ON_HOLD: ui.chipAmber,
  COMPLETED: ui.chipGreen,
};

export function StatusChip({ status }: { status: ProjectStatus }) {
  return <span className={`${ui.chip} ${STATUS_COLOR[status]}`}>{labelOf(PROJECT_STATUSES, status)}</span>;
}
