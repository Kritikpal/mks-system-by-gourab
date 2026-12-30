import { apiBlob, apiDownload, apiEvents, apiGet, apiSend } from "@/lib/api/client";
import type {
  AccountDetail,
  AccountInput,
  AccountKind,
  AccountSummary,
  DelayedReportRow,
  ReportFilter,
  VendorReportRow,
  Assignments,
  ChatBlock,
  AssignmentsInput,
  CurrentUser,
  DelayedTask,
  DelayNotifyResult,
  LoginResponse,
  ProgressEntry,
  ProgressStatus,
  Project,
  ProjectInput,
  ReminderResult,
  Settings,
  SettingsInput,
  Task,
  TaskAssignInput,
  TaskCreateInput,
  TaskSearchOptions,
  TaskInput,
  TaskMatch,
  TaskNotification,
  Team,
} from "@/lib/api/types";

export const queryKeys = {
  projects: ["projects"] as const,
  report: (kind: "delayed" | "vendors", filter: ReportFilter) => ["reports", kind, filter] as const,
  project: (id: number) => ["projects", id] as const,
  tasks: (id: number) => ["projects", id, "tasks"] as const,
  taskNotifications: (projectId: number, taskId: number) =>
    ["projects", projectId, "tasks", taskId, "notifications"] as const,
  delayedTasks: (id: number) => ["projects", id, "delayed-tasks"] as const,
  assignments: (id: number) => ["projects", id, "assignments"] as const,
  team: (id: number) => ["projects", id, "team"] as const,
  accounts: (kind: AccountKind) => ["accounts", kind] as const,
  settings: ["settings"] as const,
  taskSearch: (text: string) => ["task-search", text] as const,
  taskPicker: (projectId: number, text: string, leafOnly: boolean, excludeId?: number) =>
    ["task-picker", projectId, text, leafOnly, excludeId ?? null] as const,
  progress: (status?: ProgressStatus, projectId?: number) =>
    ["progress", status ?? "ALL", projectId ?? "ALL"] as const,
};

export const authApi = {
  login: (username: string, password: string) =>
    apiSend<LoginResponse>("POST", "/api/auth/login", { username, password }),
  me: () => apiGet<CurrentUser>("/api/auth/me"),
};

export const projectsApi = {
  list: () => apiGet<Project[]>("/api/admin/projects"),
  get: (id: number) => apiGet<Project>(`/api/admin/projects/${id}`),
  create: (input: ProjectInput) => apiSend<Project>("POST", "/api/admin/projects", input),
  update: (id: number, input: ProjectInput) => apiSend<Project>("PUT", `/api/admin/projects/${id}`, input),
  remove: (id: number, force: boolean) =>
    apiSend<void>("DELETE", `/api/admin/projects/${id}${force ? "?force=true" : ""}`),
  tasks: (id: number) => apiGet<Task[]>(`/api/admin/projects/${id}/tasks`),
  taskNotifications: (projectId: number, taskId: number) =>
    apiGet<TaskNotification[]>(`/api/admin/projects/${projectId}/tasks/${taskId}/notifications`),
  delayedTasks: (id: number) => apiGet<DelayedTask[]>(`/api/admin/projects/${id}/delayed-tasks`),
  notifyDelayedTasks: (projectId: number, taskIds: number[], note: string) =>
    apiSend<DelayNotifyResult>("POST", `/api/admin/projects/${projectId}/delayed-tasks/notify`, {
      taskIds,
      note: note.trim() || null,
    }),
  notifyDelayedTask: (projectId: number, taskId: number, note: string) =>
    apiSend<DelayNotifyResult>("POST", `/api/admin/projects/${projectId}/tasks/${taskId}/notify-delay`, {
      note: note.trim() || null,
    }),
  createTask: (projectId: number, input: TaskCreateInput) =>
    apiSend<Task>("POST", `/api/admin/projects/${projectId}/tasks`, input),
  updateTask: (projectId: number, taskId: number, input: TaskInput) =>
    apiSend<Task>("PUT", `/api/admin/projects/${projectId}/tasks/${taskId}`, input),
  assignTask: (projectId: number, taskId: number, input: TaskAssignInput) =>
    apiSend<Task>("PUT", `/api/admin/projects/${projectId}/tasks/${taskId}/assignment`, input),
  /** Deletes the task and its subtasks. A 409 means progress was reported on them; force deletes that too. */
  deleteTask: (projectId: number, taskId: number, force: boolean) =>
    apiSend<void>("DELETE", `/api/admin/projects/${projectId}/tasks/${taskId}${force ? "?force=true" : ""}`),
  moveTask: (projectId: number, taskId: number, parentId: number | null, position: number) =>
    apiSend<Task>("POST", `/api/admin/projects/${projectId}/tasks/${taskId}/move`, { parentId, position }),
  /** An Excel workbook: the schedule table and a Gantt sheet. */
  exportSchedule: (project: Project) =>
    apiDownload(`/api/admin/projects/${project.id}/export`, `${project.title}.xlsx`),
  searchTasks: (text: string, options: TaskSearchOptions = {}) => {
    const params = new URLSearchParams({ q: text });
    if (options.projectId !== undefined) params.set("projectId", String(options.projectId));
    if (options.leafOnly) params.set("leafOnly", "true");
    if (options.excludeId !== undefined) params.set("excludeId", String(options.excludeId));
    return apiGet<TaskMatch[]>(`/api/admin/tasks/search?${params}`);
  },
  assignments: (id: number) => apiGet<Assignments>(`/api/admin/projects/${id}/assignments`),
  team: (id: number) => apiGet<Team>(`/api/admin/projects/${id}/team`),
  assign: (id: number, input: AssignmentsInput) =>
    apiSend<Assignments>("PUT", `/api/admin/projects/${id}/assignments`, input),
};

export const progressApi = {
  list: (status?: ProgressStatus, projectId?: number) => {
    const params = new URLSearchParams();
    if (status) params.set("status", status);
    if (projectId !== undefined) params.set("projectId", String(projectId));
    const qs = params.toString();
    return apiGet<ProgressEntry[]>(`/api/admin/progress${qs ? `?${qs}` : ""}`);
  },
  /** Emails the project's engineers to review a pending request. */
  notifyEngineers: (entryId: number, note: string) =>
    apiSend<ReminderResult>("POST", `/api/admin/progress/${entryId}/notify`, { note: note.trim() || null }),
  fetchAttachmentBlob: (entryId: number, fileId: number) =>
    apiBlob(`/api/admin/progress/${entryId}/attachments/${fileId}`),
  download: (entryId: number, file: { id: number; fileName: string }) =>
    apiDownload(`/api/admin/progress/${entryId}/attachments/${file.id}`, file.fileName),
};

export const settingsApi = {
  get: () => apiGet<Settings>("/api/admin/settings"),
  update: (input: SettingsInput) => apiSend<Settings>("PUT", "/api/admin/settings", input),
};

export type ChatTurn = { role: "user" | "assistant"; text: string; blocks?: ChatBlock[] };

/** What the assistant sends while it answers: the lookup it is running, a piece of the reply, then the whole reply. */
export type ChatEvent =
  | { type: "status"; text: string }
  | { type: "text"; text: string }
  | { type: "done"; reply: string; blocks: ChatBlock[] }
  | { type: "error"; message: string };

export const chatApi = {
  stream: (message: string, history: ChatTurn[], onEvent: (event: ChatEvent) => void, signal: AbortSignal) =>
    apiEvents(
      "/api/admin/chat/stream",
      {
        message,
        // Only the words go back: the looked-up data is read again when it is needed.
        history: history.map(({ role, text }) => ({ role, text })),
      },
      (event, data) => {
        if (event === "status" || event === "text") {
          onEvent({ type: event, text: data as string });
        } else if (event === "done") {
          onEvent({ type: "done", ...(data as { reply: string; blocks: ChatBlock[] }) });
        } else if (event === "error") {
          onEvent({ type: "error", ...(data as { message: string }) });
        }
      },
      signal,
    ),
};

export const accountsApi = {
  list: (kind: AccountKind) => apiGet<AccountSummary[]>(`/api/admin/${kind}`),
  get: (kind: AccountKind, id: number) => apiGet<AccountDetail>(`/api/admin/${kind}/${id}`),
  create: (kind: AccountKind, input: AccountInput) => apiSend<AccountDetail>("POST", `/api/admin/${kind}`, input),
  update: (kind: AccountKind, id: number, input: AccountInput) =>
    apiSend<AccountDetail>("PUT", `/api/admin/${kind}/${id}`, input),
};

function reportQuery(filter: ReportFilter): string {
  const params = new URLSearchParams();
  if (filter.projectId) params.set("projectId", filter.projectId);
  if (filter.from) params.set("from", filter.from);
  if (filter.to) params.set("to", filter.to);
  const text = params.toString();
  return text ? `?${text}` : "";
}

export const reportsApi = {
  delayed: (filter: ReportFilter) => apiGet<DelayedReportRow[]>(`/api/admin/reports/delayed${reportQuery(filter)}`),
  vendors: (filter: ReportFilter) => apiGet<VendorReportRow[]>(`/api/admin/reports/vendors${reportQuery(filter)}`),
};
