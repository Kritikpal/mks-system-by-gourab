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

## Admin: projects and tasks (ADMIN token required)

Tasks are created and edited in the app; there is no file import. The outline code (`wbs`), summary dates, project
finish date and percent complete are derived, so re-read the task list after any change.

| Call | Does |
|---|---|
| `POST /api/admin/projects` | Creates a project: `title`, optional `startDate`, `status` (`PLANNING`, `ACTIVE`, `ON_HOLD`, `COMPLETED`) |
| `PUT /api/admin/projects/{id}` | Replaces title and start date; a null `status` keeps the current one. The finish date is the latest task finish |
| `DELETE /api/admin/projects/{id}` | Deletes the project and its data; 409 if progress was reported, `?force=true` deletes that too |
| `GET /api/admin/projects` | Projects with today's figures: `percent`, `plannedPercent`, `quantityPercent`, `health`, `delayedCount`, `pendingCount`, `engineerName`, … Health is `DELAYED` from 8 points behind plan, `AT_RISK` from 3 |
| `PUT /api/admin/projects/{id}/assignments` | Sets the project's people: `{"vendorIds": [], "engineerIds": []}` (anyone not listed is removed) |
| `GET /api/admin/projects/{id}/assignments` | Vendors and engineers on the project |
| `GET /api/admin/projects/{id}/team` | The same people with their figures on this project: pending, decided, median days to decide; tasks, delayed, on-time share, last report |
| `GET /api/admin/projects/{id}/tasks` | The task tree in outline order |
| `GET /api/admin/tasks/search?q=` | Up to 8 tasks of any project, by part of the name or exact WBS number |
| `POST /api/admin/projects/{id}/tasks` | Adds a task: `name`, optional `parentId`, `position`, `notes`, `milestone`, `start`, `finish` or `durationDays`, `qty`, `unit`, `priority`, `status`, `assigneeId` |
| `PUT /api/admin/projects/{id}/tasks/{taskId}` | Edits a task (a task with subtasks only takes name, notes, priority, assignee) |
| `DELETE /api/admin/projects/{id}/tasks/{taskId}` | Deletes the task and its subtasks; 409 if progress was reported, `?force=true` deletes that too |
| `POST /api/admin/projects/{id}/tasks/{taskId}/move` | `{"parentId": null, "position": 0}` |
| `POST /api/admin/projects/{id}/tasks/{taskId}/indent` / `outdent` | Makes it a subtask of the task above / a sibling of its parent |

## Admin: settings and delay alerts (ADMIN token required)

| Call | Does |
|---|---|
| `GET /api/admin/settings` | The email and delay alert rules, with `updatedBy` and `updatedAt` (null until first saved) |
| `PUT /api/admin/settings` | Replaces all of them: `emailEnabled`, `delayAfterDays` (0-365), `notifyVendor`, `notifyEngineers`, `notifyAdmins`, `repeatEveryDays` (1-365), `maxAlertsPerTask` (1-100), `sendTime` (`"09:00"`, India time). 400 if any is missing or out of range |

- `delayAfterDays` decides what counts as delayed everywhere: the delayed task list, manual notices and automatic alerts.
- `emailEnabled: false` pauses every email. Manual reminders and notices then answer 409.
- Automatic alerts go out once a day at `sendTime`, one email per person and project. They start only after an admin has
  saved the settings once. If `sendTime` has already passed when saving, the first run is the next day.
- Projects that are on hold or completed get no automatic alerts. A vendor gets only their own tasks.
- Repeats are counted per finish date, so moving a task's finish starts the count again.

## Admin: chat assistant (ADMIN token required)

`POST /api/admin/chat` with `{"message": "...", "history": [{"role": "user|assistant", "text": "..."}]}` returns `{"reply": "..."}`.
Built on LangChain4j and Groq. It is read-only: its tools call the admin project and progress code (projects, tasks,
delayed tasks, pending progress), so it sees what an admin sees and cannot change anything. Nothing is stored.
Set `ANTHROPIC_API_KEY` in the environment to turn it on (`CHAT_MODEL` picks the model, default `claude-sonnet-5-5`);
without a key the endpoint answers 503. Project data is sent to Groq's API with each question.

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
| `POST /api/vendor/tasks/{taskId}/progress` | Only on a task assigned to the vendor (404 otherwise). `percentComplete` (0-100), optional `actualStart`, `actualFinish`, `remark`, `recordedAt` |
| `GET /api/vendor/tasks/{taskId}/progress` | Update history of one of the vendor's own tasks |

Summary tasks cannot be updated. An update older than one already received is stored but does not change the task.
