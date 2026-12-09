export type Role = "ADMIN" | "ENGINEER" | "VENDOR";

/** Roles that may sign in to the web app. Add "ENGINEER" here once the engineer screens exist. */
export const WEB_ROLES: readonly Role[] = ["ADMIN"];
