# DAM backend

Needs Java 17+, Maven and PostgreSQL on `localhost:5432`.

## Database (once)

Create an empty database named `dam`. The default login is set in `application.properties`.

```sql
CREATE DATABASE dam;
```

## Run

```powershell
mvn spring-boot:run
```

Tables are created on first start, along with the first admin (see `application.properties`).
Override settings with `DB_URL`, `DB_USER`, `DB_PASSWORD`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `JWT_SECRET`.

## API

| Call | Body / header | Returns |
|---|---|---|
| `POST /api/auth/login` | `{"username": "<email or phone>", "password": "..."}` | `token`, `expiresAt` |
| `GET /api/auth/me` | `Authorization: Bearer <token>` | `id`, `name`, `email`, `phone`, `role` |

`mvn verify` runs the API tests against the configured database.

## Admin: schedule import (ADMIN token required)

| Call | Does |
|---|---|
| `POST /api/admin/imports` (multipart field `file`, `.mpp`, max 20 MB) | Imports or re-imports a schedule |
| `GET /api/admin/imports?projectId=` | Upload history |
| `GET /api/admin/imports/{id}` | One upload with its counts |
| `GET /api/admin/imports/{id}/file` | Downloads the uploaded file |
| `POST /api/admin/projects` | Creates a project: `title`, optional `startDate`, `finishDate` |
| `PUT /api/admin/projects/{id}` | Replaces title and dates |
| `DELETE /api/admin/projects/{id}` | Deletes the project and its data; 409 if progress was reported, `?force=true` deletes that too |
| `PUT /api/admin/projects/{id}/assignments` | Sets the project's people: `{"vendorIds": [], "engineerIds": []}` (anyone not listed is removed) |
| `GET /api/admin/projects/{id}/assignments` | Vendors and engineers on the project |
| `GET /api/admin/projects` | Projects with task counts |
| `GET /api/admin/projects/{id}/tasks` | Current tasks of a project |

A re-upload matches the project by GUID (or title) and tasks by MPP unique ID. The file overwrites progress;
tasks no longer in the file are kept and marked removed.

## Swagger

Open `/swagger-ui.html`, call login, then paste the token into **Authorize**. Turn off with `SWAGGER_ENABLED=false`.

## Admin: vendors (ADMIN token required)

| Call | Does |
|---|---|
| `POST /api/admin/vendors` | Creates a vendor: `name`, `email` and/or `phone`, `password` (8+ characters) |
| `GET /api/admin/vendors` | Lists vendors |
| `GET /api/admin/vendors/{id}` | One vendor with mapped projects |
| `PUT /api/admin/vendors/{id}` | Replaces `name`, `email`, `phone`; optional `password`, `active` |

Vendors are never deleted; set `active` to `false` to block them.

## Vendor: mobile APIs (VENDOR token required)

| Call | Does |
|---|---|
| `GET /api/vendor/projects` | Projects mapped to the vendor |
| `GET /api/vendor/projects/{projectId}/tasks` | Tasks of a mapped project |
| `POST /api/vendor/tasks/{taskId}/progress` | `percentComplete` (0-100), optional `actualStart`, `actualFinish`, `remark`, `recordedAt` |
| `GET /api/vendor/tasks/{taskId}/progress` | Update history of a task |

Summary tasks cannot be updated. An update older than one already received is stored but does not change the task.
