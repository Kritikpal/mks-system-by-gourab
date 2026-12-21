export const ROUTES = {
  home: "/",
  login: "/login",
  admin: "/admin",
  projects: "/admin/projects",
  project: (id: number | string): string => `/admin/projects/${id}`,
  projectTask: (projectId: number | string, taskId: number | string): string =>
    `/admin/projects/${projectId}/tasks/${taskId}`,
  progress: "/admin/progress",
  reports: "/admin/reports",
  configuration: "/admin/configuration",
  vendors: "/admin/vendors",
  engineers: "/admin/engineers",
} as const;
