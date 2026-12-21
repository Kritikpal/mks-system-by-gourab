import type { Role } from "@/config/roles";

export interface LoginResponse {
  token: string;
  expiresAt: string;
}

export interface CurrentUser {
  id: number;
  name: string;
  email: string | null;
  phone: string | null;
  role: Role;
}

export interface Project {
  id: number;
  title: string;
  startDate: string | null;
  finishDate: string | null;
  taskCount: number;
}

export interface ProjectInput {
  title: string;
  startDate: string | null;
  finishDate: string | null;
}

export interface Task {
  id: number;
  parentId: number | null;
  wbs: string;
  outlineLevel: number;
  name: string;
  isSummary: boolean;
  isMilestone: boolean;
  start: string | null;
  finish: string | null;
  durationDays: number | null;
  qty: number;
  unit: string;
  doneQty: number;
  percentComplete: number;
  actualStart: string | null;
  actualFinish: string | null;
  notifyCount?: number;
  /** The vendor's request still waiting for an engineer, if any. Only sent to admins. */
  pendingRequest?: ProgressEntry | null;
}

export interface DelayedTask extends Task {
  delayDays: number;
}

export interface DelayNotifyResult {
  sent: number;
  notifiedAt: string;
}

export interface TaskNotification {
  id: number;
  kind: "DELAY" | "REMINDER";
  sentBy: string;
  recipientCount: number;
  note: string | null;
  sentAt: string;
}

export interface TaskInput {
  name: string;
  start: string | null;
  finish: string | null;
  qty: number;
  unit: string;
}

export interface Account {
  id: number;
  name: string;
  email: string | null;
  phone: string | null;
  active: boolean;
}

export type AccountKind = "vendors" | "engineers";

export interface AccountInput {
  name: string;
  email: string | null;
  phone: string | null;
  /** Required when creating; leave out on update to keep the current password. */
  password?: string;
  active?: boolean;
}

export interface AccountDetail extends Account {
  projects: { id: number; title: string }[];
}

export interface Assignments {
  vendors: Account[];
  engineers: Account[];
}

export interface AssignmentsInput {
  vendorIds: number[];
  engineerIds: number[];
}

export type ProgressStatus = "PENDING" | "APPROVED" | "REJECTED";

export interface ProgressEntry {
  id: number;
  taskId: number;
  wbs: string;
  taskName: string;
  projectTitle: string;
  updatedBy: string;
  status: ProgressStatus;
  doneQty: number;
  oldDoneQty: number | null; // only while pending
  taskQty: number;
  percentComplete: number;
  actualStart: string | null;
  actualFinish: string | null;
  remark: string | null;
  receivedAt: string;
  reviewedBy: string | null;
  reviewedAt: string | null;
  reviewRemark: string | null;
  applied: boolean;
  lastRemindedAt: string | null;
  attachments: { id: number; fileName: string; contentType: string | null; size: number }[];
}

export interface ReminderResult {
  sent: number;
  remindedAt: string;
}

export interface ScheduleImport {
  id: number;
  projectId: number;
  projectTitle: string;
  fileName: string;
  fileSha256: string;
  uploadedAt: string;
  tasksAdded: number | null;
  tasksUpdated: number | null;
  tasksRemoved: number | null;
}
