import { apiDownload, apiGet, apiSend, apiUpload } from "@/lib/api/client";
import type {
  Account,
  AccountDetail,
  AccountInput,
  AccountKind,
  Assignments,
  AssignmentsInput,
  CurrentUser,
  LoginResponse,
  ProgressEntry,
  ProgressStatus,
  Project,
  ProjectInput,
  ReminderResult,
  ScheduleImport,
  Task,
  TaskInput,
} from "@/lib/api/types";

export const queryKeys = {
  projects: ["projects"] as const,
  project: (id: number) => ["projects", id] as const,
  tasks: (id: number) => ["projects", id, "tasks"] as const,
  assignments: (id: number) => ["projects", id, "assignments"] as const,
  accounts: (kind: AccountKind) => ["accounts", kind] as const,
  imports: (projectId: number) => ["imports", projectId] as const,
  allImports: ["imports"] as const,
  progress: (status?: ProgressStatus) => ["progress", status ?? "ALL"] as const,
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
  updateTask: (projectId: number, taskId: number, input: TaskInput) =>
    apiSend<Task>("PUT", `/api/admin/projects/${projectId}/tasks/${taskId}`, input),
  /** Downloads the schedule rebuilt from the database as MS Project XML. */
  /** "xml" is the MS Project file, "xlsx" an Excel workbook. */
  exportSchedule: ({ project, format }: { project: Project; format: "xml" | "xlsx" }) =>
    apiDownload(`/api/admin/projects/${project.id}/export?format=${format}`, `${project.title}.${format}`),
  assignments: (id: number) => apiGet<Assignments>(`/api/admin/projects/${id}/assignments`),
  assign: (id: number, input: AssignmentsInput) =>
    apiSend<Assignments>("PUT", `/api/admin/projects/${id}/assignments`, input),
};

export const importsApi = {
  list: (projectId?: number) =>
    apiGet<ScheduleImport[]>(`/api/admin/imports${projectId === undefined ? "" : `?projectId=${projectId}`}`),
  upload: (file: File) => {
    const form = new FormData();
    form.append("file", file);
    return apiUpload<ScheduleImport>("/api/admin/imports", form);
  },
  download: (item: ScheduleImport) => apiDownload(`/api/admin/imports/${item.id}/file`, item.fileName),
};

export const progressApi = {
  list: (status?: ProgressStatus) => apiGet<ProgressEntry[]>(`/api/admin/progress${status ? `?status=${status}` : ""}`),
  /** Emails the project's engineers to review a pending request. */
  notifyEngineers: (entryId: number, note: string) =>
    apiSend<ReminderResult>("POST", `/api/admin/progress/${entryId}/notify`, { note: note.trim() || null }),
  download: (entryId: number, file: { id: number; fileName: string }) =>
    apiDownload(`/api/admin/progress/${entryId}/attachments/${file.id}`, file.fileName),
};

export const accountsApi = {
  list: (kind: AccountKind) => apiGet<Account[]>(`/api/admin/${kind}`),
  get: (kind: AccountKind, id: number) => apiGet<AccountDetail>(`/api/admin/${kind}/${id}`),
  create: (kind: AccountKind, input: AccountInput) => apiSend<AccountDetail>("POST", `/api/admin/${kind}`, input),
  update: (kind: AccountKind, id: number, input: AccountInput) =>
    apiSend<AccountDetail>("PUT", `/api/admin/${kind}/${id}`, input),
};
