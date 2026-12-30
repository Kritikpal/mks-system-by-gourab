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

export type ProjectStatus = "PLANNING" | "ACTIVE" | "ON_HOLD" | "COMPLETED";
/** How far behind its plan a project is. */
export type ProjectHealth = "DELAYED" | "AT_RISK" | "ON_TRACK" | "NOT_STARTED" | "COMPLETED";
export type TaskStatus = "NOT_STARTED" | "IN_PROGRESS" | "COMPLETED" | "BLOCKED";
export type TaskPriority = "LOW" | "NORMAL" | "HIGH";

export interface Project {
  id: number;
  title: string;
  status: ProjectStatus;
  startDate: string | null;
  /** The latest task finish; not editable. */
  finishDate: string | null;
  taskCount: number;
  delayedCount: number;
  /** Work done so far, and what the dates say should be done by now. Whole percents. */
  percent: number;
  plannedPercent: number;
  /** Null when no task has a quantity. */
  quantityPercent: number | null;
  health: ProjectHealth;
  /** Requests waiting for an engineer. */
  pendingCount: number;
  /** Vendors and engineers on the project. */
  memberCount: number;
  engineerName: string | null;
  /** Agreement reference as written on the agreement; null when not entered. */
  agreementNo: string | null;
  /** "2023-09-11"; null when not entered. */
  /** Amounts in crore; null when not entered. */
  agreementAmountCr: number | null;
  executedAmountCr: number | null;
}

export interface ProjectInput {
  title: string;
  startDate: string | null;
  status: ProjectStatus;
  agreementNo: string | null;
  agreementAmountCr: number | null;
  executedAmountCr: number | null;
}

export interface Task {
  id: number;
  parentId: number | null;
  wbs: string;
  outlineLevel: number;
  name: string;
  notes: string | null;
  isSummary: boolean;
  status: TaskStatus;
  priority: TaskPriority;
  /** The vendor who does the task. */
  assigneeId: number | null;
  assigneeName: string | null;
  engineerId: number | null;
  engineerName: string | null;
  /** The task that must finish before this one starts, in the same project. */
  predecessorId: number | null;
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
  lastReportAt: string | null;
  lastNoticeAt: string | null;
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

/** Fields shared by creating and editing a task. A summary task only takes name, notes and priority. */
export interface TaskInput {
  name: string;
  notes: string | null;
  start: string | null;
  finish: string | null;
  qty: number;
  unit: string;
  priority: TaskPriority;
  status: TaskStatus;
  /** Optional task of the same project that must finish first; null for none. Not used by summary tasks. */
  predecessorId: number | null;
  /** Edit only: when the work really started and finished. Null clears them. */
  actualStart?: string | null;
  actualFinish?: string | null;
}

/** A task's vendor and engineer; null clears either. Both must be on the project's team. */
export interface TaskAssignInput {
  vendorId: number | null;
  engineerId: number | null;
}

export interface TaskCreateInput extends TaskInput {
  /** The task to put it under; null for a top-level task. */
  parentId: number | null;
  /** 0-based place among its siblings; null for last. */
  position: number | null;
}

export interface Account {
  id: number;
  name: string;
  email: string | null;
  phone: string | null;
  active: boolean;
}

/** A row of the account list. onTimePercent is for vendors only. */
export interface AccountSummary extends Account {
  projects: number;
  pending: number;
  onTimePercent: number | null;
}

export type AccountKind = "vendors" | "engineers";

/** Narrows a report: a project id ("" for all) and an ISO date range, either end may be empty. */
export interface ReportFilter {
  projectId: string;
  from: string;
  to: string;
}

export interface DelayedReportRow {
  projectId: number;
  projectTitle: string;
  taskId: number;
  wbs: string;
  name: string;
  vendor: string | null;
  finish: string;
  percent: number;
  delayDays: number;
}

export interface VendorReportRow {
  id: number;
  name: string;
  tasks: number;
  delayed: number;
  sent: number;
  rejected: number;
  onTimePercent: number | null;
}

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

/** A project's people with their figures on that project. Decided and on time cover the last 30 days. */
export interface Team {
  engineers: EngineerFigures[];
  vendors: VendorFigures[];
}

export interface EngineerFigures extends Account {
  pending: number;
  oldestPendingAt: string | null;
  medianDaysToDecide: number | null;
  decided: number;
}

export interface VendorFigures extends Account {
  tasks: number;
  delayed: number;
  pending: number;
  onTimePercent: number | null;
  lastReportAt: string | null;
}

export interface AssignmentsInput {
  vendorIds: number[];
  engineerIds: number[];
}

export type ProgressStatus = "PENDING" | "APPROVED" | "REJECTED";

export interface ProgressEntry {
  id: number;
  taskId: number;
  projectId: number;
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
  /** What the engineer approved; null until decided. Can be less than doneQty when only part was approved. */
  approvedQty: number | null;
  attachments: { id: number; fileName: string; contentType: string | null; size: number }[];
}

export interface ReminderResult {
  sent: number;
  remindedAt: string;
}

/** A task the assistant found. */
export interface ChatTask {
  id: number;
  projectId: number;
  projectTitle: string;
  wbs: string;
  name: string;
  vendorName: string | null;
  engineerName: string | null;
  start: string | null;
  finish: string | null;
  status: TaskStatus;
  percentComplete: number;
}

/** An overdue task the assistant found. */
export interface ChatDelayedTask {
  id: number;
  projectId: number;
  wbs: string;
  name: string;
  vendor: string | null;
  finish: string | null;
  percentComplete: number;
  daysLate: number;
  /** True while a vendor's request on it waits for an engineer. */
  pendingRequest: boolean;
}

/** A vendor's progress report the assistant found. */
export interface ChatReport {
  taskId: number;
  projectId: number;
  projectTitle: string;
  wbs: string;
  taskName: string;
  vendor: string;
  status: ProgressStatus;
  doneQty: number;
  percentComplete: number;
  receivedAt: string;
  remark: string | null;
  reviewRemark: string | null;
}

/** A file the assistant offers: url is an admin-only path of the API, detail the line under the label. */
export interface ChatDownload {
  label: string;
  detail: string;
  url: string;
  fileName: string;
}

/** What the assistant looked up or offers to download, for the chat to draw under its answer. */
export type ChatBlock =
  | { type: "download"; data: ChatDownload }
  | { type: "projects"; data: Project[] }
  | { type: "project"; data: Project }
  | { type: "tasks"; data: ChatTask[] }
  | { type: "delayedTasks"; data: ChatDelayedTask[] }
  | { type: "pending"; data: ProgressEntry[] }
  | { type: "reports"; data: ChatReport[] }
  | { type: "vendors"; data: VendorReportRow[] };

/** A task found by the search box. */
export interface TaskMatch {
  id: number;
  wbs: string;
  name: string;
  projectId: number;
  projectTitle: string;
}

/** Narrows a task search: one project, leaf tasks only, and one task left out. */
export interface TaskSearchOptions {
  projectId?: number;
  leafOnly?: boolean;
  excludeId?: number;
}

/** Email and delay alert rules for every project. Saving replaces all of them. */
export interface SettingsInput {
  emailEnabled: boolean;
  delayAfterDays: number;
  notifyVendor: boolean;
  notifyEngineers: boolean;
  notifyAdmins: boolean;
  repeatEveryDays: number;
  maxAlertsPerTask: number;
  /** "09:00", India Standard Time. */
  sendTime: string;
}

export interface Settings extends SettingsInput {
  updatedBy: string | null;
  /** Null until an admin saves the settings for the first time. */
  updatedAt: string | null;
}
