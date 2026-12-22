export const ROUTES = {
  home: "/",
  login: "/login",
  admin: "/admin",
  projects: "/admin/projects",
  project: (id: number | string, tab?: string): string => `/admin/projects/${id}${tab ? `?tab=${tab}` : ""}`,
  projectTask: (projectId: number | string, taskId: number | string): string =>
    `/admin/projects/${projectId}/tasks/${taskId}`,
  progress: "/admin/progress",
  reports: "/admin/reports",
  settings: "/admin/settings",
  vendors: "/admin/vendors",
  engineers: "/admin/engineers",
} as const;
