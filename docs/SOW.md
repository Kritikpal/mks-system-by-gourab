# Statement of Work — Dam Project Management System (DAM / "Prabaha")

| Field | Value |
|---|---|
| Client | [Client name] |
| Vendor | [To be selected through the RFP] |
| Version | 1.0 (draft) |
| Date | [dd-mmm-yyyy] |
| Baseline | Git branch `native-project-management`, commit `98494fc` |

---

## 1. Purpose

This Statement of Work (SOW) defines the work required to take the Dam Project Management System from its current
state to a production-ready, supported system used by the client's admins, vendors and engineers across dam
construction projects. It is the scope reference for the RFP and, once signed, the contractual scope of work.

## 2. Current state (as-is baseline)

| Area | What exists today |
|---|---|
| Backend | Java 17+, Spring Boot 3.5.16, PostgreSQL, Flyway migrations V1–V5, JWT login, Swagger UI, Thymeleaf email templates |
| Admin web app | Next.js 16.5.1 / React 19, shadcn/ui; pages for dashboard, projects, project detail, task detail, employees, vendors, progress requests, reports, settings and configuration |
| Roles | `ADMIN` (web app), `VENDOR` and `ENGINEER` (mobile APIs under `/api/vendor/**` and `/api/engineer/**`) |
| Projects & tasks | Projects, WBS task tree, milestones, summary roll-ups, indent/outdent/move, assignments, progress percentages, health (`DELAYED` / `AT_RISK`) |
| Progress workflow | Vendor progress updates with attachments; admin approve / reject; reminders to engineers; approval history per task |
| Notifications | Email on progress reported, reminders, delayed-task alerts; daily automatic delay alerts at a configured time; per-task notification history |
| Reports & export | Reports page with charts; Excel and MS Project exports (MPXJ, Apache POI) |
| AI assistant | Read-only admin chat assistant (LangChain4j + Groq); off unless an API key is set |
| Seed data | Demo seeder with three sample dam projects, vendors and engineers |
| Tests | 15 API / unit test classes. The last recorded run in `backend/target/` shows **2 failures in `EmailNotifierTest`**, which must be fixed (see WP-09) |

Known gaps this SOW addresses: security defaults and secrets handling, the failing test, the absence of an automated
CI pipeline and production deployment, no end-user training material, and no formal acceptance or support model.

## 3. Objectives

1. A stable, secure system that the client can run in production without vendor intervention.
2. Every user role (admin, vendor, engineer) can complete its daily work, with the mobile-facing APIs documented and
   versioned.
3. Delays, pending approvals and progress are visible early, and alerts reach the right people.
4. The client's staff can operate, support and extend the system after handover.

## 4. Scope of work

### 4.1 In scope

| WP | Work package | Summary |
|---|---|---|
| WP-01 | Project management and governance | Kick-off, plan, status reporting, risk and issue log, change control |
| WP-02 | Requirements validation and gap analysis | Confirm the as-is features against the client's process; list gaps as change requests |
| WP-03 | Project, WBS and task management | Harden the project, task tree, milestone and roll-up logic; complete edit, move and assignment flows |
| WP-04 | Users, vendors and engineers | Account lifecycle, role rules, vendor activation, project mapping |
| WP-05 | Progress reporting and approvals | Vendor progress submission, attachments, approve / reject, pending-request handling, approval history |
| WP-06 | Notifications and alerts | Email templates, delay rules, daily schedule, reminders, notification history, SMTP setup |
| WP-07 | Reports, dashboards and exports | Project, delayed and vendor reports; Excel and MS Project export; dashboard figures |
| WP-08 | Admin web application completion | Remaining screens, responsive layout, accessibility basics, consistent error and empty states |
| WP-09 | Quality assurance and testing | Fix the failing tests, raise coverage to 80 % minimum, add end-to-end tests for the critical flows, UAT support |
| WP-10 | Security hardening | Remove default and hard-coded secrets, enforce configuration, review authentication, authorization, uploads and CORS |
| WP-11 | Data management and migration | Schema review, Flyway migration policy, backup and restore, optional import of client spreadsheets |
| WP-12 | Deployment and DevOps | Production environment, HTTPS, reverse proxy, CI/CD pipeline, environment configuration, monitoring and logging |
| WP-13 | AI assistant (optional) | Keep read-only; confirm data-sharing approval for the external model provider, or replace with an in-house model |
| WP-14 | Documentation | Architecture, API reference, database schema, admin and user guides, operations runbook |
| WP-15 | Training | Admin, vendor and engineer training sessions with recordings and quick-reference sheets |
| WP-16 | Go-live, hypercare and support | Cut-over support, hypercare period, defect fixing, service-level support after go-live |
| WP-17 | Handover and acceptance | Source code, credentials and environment handover, knowledge transfer, final acceptance |

### 4.2 Work package detail

**WP-01 Project management and governance**
- Kick-off meeting and agreed project plan with milestones (section 6).
- Weekly status report: progress, risks, issues, decisions, next steps.
- Change control: every scope change is written, priced and approved before work starts.
- *Deliverables:* project plan, status reports, risk and issue log, change request log.

**WP-02 Requirements validation and gap analysis**
- Walk through each module with the client's admins; confirm rules (health thresholds, delay days, approval rules,
  alert schedule, role permissions).
- Review the client's spreadsheet schema (`Daya_schema.xlsx`) against the database model.
- *Deliverables:* signed requirements baseline; gap list with effort estimates.

**WP-03 Project, WBS and task management**
- Confirm WBS numbering, summary-date and percent roll-ups, and milestone rules across every edit path.
- Complete and test task edit restrictions for tasks that have children, and move, indent and outdent behaviour.
- Confirm delete rules (409 when progress exists; forced delete only with explicit flag).
- *Deliverables:* tested task-management module; rule catalogue.

**WP-04 Users, vendors and engineers**
- Create, edit and deactivate vendors and engineers; never hard-delete vendors.
- Map people to projects; enforce that vendors see only their own tasks.
- *Deliverables:* account module with tests; role and permission matrix.

**WP-05 Progress reporting and approvals**
- Vendor progress submission with percent, actual dates, remarks and up to 5 attachments per request (10 MB each).
- Admin approve and reject with reasons; one pending request per task; approval history on each task.
- Engineer reminders and the reminder counter.
- *Deliverables:* workflow module; state diagram; tests for each transition.

**WP-06 Notifications and alerts**
- Finalise the HTML and plain-text templates (progress reported, reminder, delay notification) and their wording
  with the client.
- Configure the daily delay alert (`sendTime`, India time), repeat rules and the per-task maximum.
- Set up the production SMTP account; secrets stored only in the environment.
- *Deliverables:* templates approved by the client; alert job with tests; delivery and bounce check procedure.

**WP-07 Reports, dashboards and exports**
- Project-scoped reports: status donut, approval bar chart, delayed tasks, vendor report.
- Excel and MS Project export that opens without errors in Microsoft Excel and Microsoft Project.
- *Deliverables:* report set signed off by the client; export test files for both formats.

**WP-08 Admin web application completion**
- Complete every screen listed in the baseline; remove or label placeholder screens (for example, the Configuration
  page is currently blank).
- Responsive layout for laptop and tablet; keyboard navigation and labels on forms.
- *Deliverables:* working screens; screen inventory; UI test results.

**WP-09 Quality assurance and testing**
- Fix the two failing `EmailNotifierTest` cases and keep the suite green in CI.
- Coverage of at least 80 % on new and changed code.
- End-to-end tests for: admin login, project and task setup, vendor progress submission, approval, delay alert.
- UAT: the client runs the agreed test scripts; the vendor fixes defects within the agreed severity SLA.
- *Deliverables:* test plan, test reports, UAT sign-off.

**WP-10 Security hardening**
- `application.properties` reads each secret from the environment but falls back to a built-in default (for example the
  database, admin, JWT, SMTP and chat-API settings). Remove those fallbacks so the application refuses to start when a
  secret is missing. Rotate every credential whose default value has been committed or shared.
- Replace the default admin password flow with a forced change on first login.
- Confirm JWT secret length and expiry (currently 12 h); add rate limiting to login and to all write endpoints.
- Validate uploads by type and content, not only size; store files outside the web root.
- Disable Swagger UI in production; restrict CORS to the production origins.
- Check error messages for data leaks; check authorization on every endpoint (role and ownership).
- *Deliverables:* security review report; fixes; penetration-test style check by an independent party
  (see RFP, section 8).

**WP-11 Data management and migration**
- Flyway policy: one migration per change, never edit an applied migration, a reviewed rollback note for each change.
- Confirm the migration sequence. The implementation log refers to V7 and V8 files that are not in the repository;
  reconcile before go-live.
- Daily backups with a tested restore; retention period agreed with the client.
- Optional: import of client project data from spreadsheets (a separate change request if the volume is large).
- *Deliverables:* migration policy; backup and restore runbook; restore test record.

**WP-12 Deployment and DevOps**
- Production topology: application server, PostgreSQL, reverse proxy with HTTPS, SMTP relay.
- CI pipeline: build, test, security scan and artifact on each merge; deployment by script or pipeline.
- Environment configuration for development, test (staging) and production.
- Logging with retention; health checks; basic uptime and error alerts.
- *Deliverables:* infrastructure diagram; pipeline; deployment runbook; monitoring dashboard or alerts.

**WP-13 AI assistant (optional, client decision)**
- Current design sends project data to Groq's API with each question. Before go-live, the client decides: keep it
  (with approval for data sharing), host a model in-house, or remove it.
- Keep the assistant read-only and keep its tests.
- *Deliverables:* decision record; configuration; data-sharing note for the client's policy owner.

**WP-14 Documentation**
- Architecture overview and module map.
- API reference generated from the code (OpenAPI), with examples for each mobile role.
- Database schema description.
- Admin user guide and vendor / engineer mobile guide.
- Operations runbook: start, stop, backup, restore, rotate secrets, alerts.
- *Deliverables:* documents in the repository (`docs/`) and as PDF for the client.

**WP-15 Training**
- Two admin sessions, one vendor session and one engineer session, each 90 minutes, recorded.
- Quick-reference card per role.
- *Deliverables:* training materials, attendance record, recordings.

**WP-16 Go-live, hypercare and support**
- Go-live support on site or remote during the first week.
- Hypercare for [30] days after go-live: daily defect triage, priority fixes.
- Service desk hours and severity levels as set out in section 7.
- *Deliverables:* go-live checklist; hypercare report; defect log.

**WP-17 Handover and acceptance**
- Source code, build scripts, pipeline definitions and infrastructure documents transferred to the client's repository.
- Administrator credentials, service accounts and secrets transferred through the client's password manager.
- Knowledge-transfer sessions for the client's technical staff.
- *Deliverables:* handover checklist signed by both parties; final acceptance certificate.

### 4.3 Out of scope (unless added by change request)

- Native mobile application development for vendors and engineers (the current APIs are the contract for it).
- Integration with the client's ERP, payroll, or accounting systems.
- Hardware, network, and hosting costs (the client provides or pays for them).
- Content creation for public websites or marketing.
- Data entry of historical project data beyond the optional import in WP-11.

## 5. Client responsibilities

- Name one product owner with authority to approve requirements and acceptance within [5] working days.
- Provide the production environment, domain, TLS certificate, SMTP account and a database server, or approve the
  vendor's choice.
- Provide access to subject-matter experts and to the sample spreadsheets used for validation.
- Run UAT on the agreed scripts and report defects in the agreed format.
- Decide on WP-13 (AI assistant) before go-live.

## 6. Milestones and deliverable schedule

| Milestone | Work packages | Target (weeks from start) | Acceptance |
|---|---|---|---|
| M0 | WP-01 | Week 1 | Plan signed |
| M1 | WP-02, WP-10 (assessment), WP-12 (environment) | Week 3 | Requirements baseline; environments ready |
| M2 | WP-03, WP-04, WP-05 | Week 7 | Module tests pass; demo accepted |
| M3 | WP-06, WP-07, WP-08 | Week 10 | Notifications and reports accepted |
| M4 | WP-09, WP-10 (fixes), WP-11 | Week 12 | UAT signed; security review passed |
| M5 | WP-14, WP-15 | Week 13 | Documents and training delivered |
| M6 | WP-16 (go-live) | Week 14 | Go-live completed |
| M7 | WP-16 (hypercare), WP-17 | Week 14 + [30] days | Final acceptance |

Dates are placeholders until the vendor's proposal is accepted.

## 7. Service levels during hypercare and support

| Severity | Meaning | Response | Restore or workaround |
|---|---|---|---|
| S1 | System down or data loss for all users | 1 hour (working day) | 4 hours |
| S2 | A core flow blocked for a group of users | 4 hours | 1 working day |
| S3 | Workaround exists; a feature is degraded | 1 working day | Next release |
| S4 | Cosmetic or request | 3 working days | Planned |

Support hours: [Mon–Sat, 09:00–18:00 IST]. Emergency contact: [to be agreed].

## 8. Acceptance

1. Each work package has written acceptance criteria agreed at WP-02.
2. The client tests against those criteria; the vendor fixes defects.
3. A work package is accepted when the client signs the acceptance record. Silence for [5] working days after a
   completed demo is treated as acceptance only if the contract says so.
4. Final acceptance is the signed handover checklist (WP-17).

## 9. Assumptions and dependencies

- The current data model (Flyway V1–V5) is the baseline. Changes go through change control.
- Email delivery uses the client's SMTP account; the vendor does not provide mail infrastructure.
- Vendors and engineers use their own devices to call the mobile APIs; the mobile apps are built separately.
- The client's policy allows hosting on the agreed infrastructure and, if WP-13 is kept, data sharing with the chosen
  AI provider.

## 10. Commercial and change control

- Pricing basis: [fixed price per milestone / time and material with cap]. Payment tied to accepted milestones.
- Each change request states the effect on scope, cost, and schedule and is approved in writing before work starts.

## 11. Open questions for the client

1. Who signs off requirements and acceptance?
2. Is a native mobile app for vendors and engineers in scope, or are the APIs sufficient for now?
3. Keep the AI assistant, host it in-house, or remove it?
4. Where will production run (on-premise or cloud) and which database and mail services are approved?
5. Retention periods for progress attachments, notifications and backups.
6. Languages required for the UI and emails (the brand name is in Odia; confirm the rest of the UI language).
7. Which vendor and engineer records are real and which are demo data to be removed before go-live.
