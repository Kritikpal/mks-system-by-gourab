export const ROUTES = {
  home: "/",
  login: "/login",
  admin: "/admin",
  projects: "/admin/projects",
  project: (id: number | string): string => `/admin/projects/${id}`,
  progress: "/admin/progress",
  vendors: "/admin/vendors",
  engineers: "/admin/engineers",
} as const;
