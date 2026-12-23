# Request for Proposal (RFP) — Dam Project Management System

| Field | Value |
|---|---|
| Issued by | [Client name], [Department] |
| RFP reference | [RFP-DAM-2026-001] |
| Issue date | [dd-mmm-yyyy] |
| Questions deadline | [dd-mmm-yyyy] |
| Proposal submission deadline | [dd-mmm-yyyy, hh:mm IST] |
| Contact for this RFP | [Name, email, phone] (single point of contact; no other contact is allowed during the evaluation) |
| Attachments | Appendix A — Statement of Work (`docs/SOW.md`) |

---

## 1. Invitation

[Client name] invites qualified vendors to submit a proposal to complete, secure, deploy and support the **Dam Project
Management System** (also branded *Prabaha*). The system is used to plan dam construction works, assign tasks to vendors
and engineers, collect and approve progress, alert people to delays, and report on each project.

A working baseline already exists (see section 3). The successful vendor will take it to production and support it.

## 2. Objectives

1. Deliver a production-ready, secure and supported system within [14] weeks of contract signature.
2. Give three user groups a reliable daily workflow: admins (web), vendors and engineers (mobile APIs).
3. Make delays and pending approvals visible early, with email alerts that reach the right people.
4. Transfer knowledge so that the client's staff can operate and extend the system.

## 3. Background and current state

The system exists as a working baseline. It includes:

- **Backend:** Java 17+, Spring Boot 3.5, PostgreSQL, Flyway migrations, JWT authentication, OpenAPI documentation,
  email notifications, scheduled delay alerts, Excel and MS Project export, and a read-only AI assistant.
- **Admin web app:** Next.js 16 and React 19 with shadcn/ui. Screens cover projects, tasks, progress approvals,
  employees, vendors, reports and settings.
- **Mobile APIs:** endpoints for vendors (`/api/vendor/**`) and engineers (`/api/engineer/**`).
- **Tests:** 15 test classes. The latest recorded run shows two failures to fix.

The baseline is not production-ready. Known gaps include default and hard-coded credentials, incomplete screens, no
CI pipeline or production deployment, no end-user training, and no support model. Section 6 and Appendix A describe
the work in detail.

The client does not guarantee the baseline code will be retained as-is. Vendors may propose a rebuild if they justify
it, but must price the baseline option as well.

## 4. Scope of work

The vendor must deliver the work packages in **Appendix A (SOW)**: WP-01 to WP-17. In summary:

| Group | Work packages | Purpose |
|---|---|---|
| Governance | WP-01, WP-02 | Plan, validate requirements, control changes |
| Core features | WP-03 to WP-08 | Projects and tasks, users, progress approvals, notifications, reports, admin app |
| Quality and security | WP-09, WP-10, WP-11 | Testing, security hardening, data management |
| Operations | WP-12, WP-13 | Deployment, DevOps, the optional AI assistant decision |
| People and handover | WP-14 to WP-17 | Documents, training, go-live and hypercare, handover |

Out of scope unless added by change request: native mobile apps, ERP or payroll integration, hosting costs, and
historical data entry beyond the optional import.

## 5. Functional requirements (summary)

| ID | Requirement | Priority |
|---|---|---|
| FR-01 | Admin creates projects with a start date and status (planning, active, on hold, completed) | Must |
| FR-02 | Admin builds a hierarchical WBS: summary tasks, leaf tasks, milestones; roll-ups of dates and percent complete | Must |
| FR-03 | Admin assigns each task to one vendor and one engineer; assigns people to projects | Must |
| FR-04 | Vendor reports progress on assigned tasks with percent, actual dates, remarks and attachments | Must |
| FR-05 | Admin approves or rejects progress with a reason; one pending request per task | Must |
| FR-06 | Admin sends engineer reminders and delay alerts to vendors and engineers; history kept per task | Must |
| FR-07 | Daily delay alerts at a configured time, with repeat rules and a per-task limit | Must |
| FR-08 | Health indicator per project (on track, at risk, delayed) using client-defined thresholds | Must |
| FR-09 | Reports: project status, delayed tasks, vendor performance, approval history | Must |
| FR-10 | Export project plan to Excel and MS Project format | Must |
| FR-11 | Read-only AI assistant for admins (optional, decided by the client) | Could |
| FR-12 | Admin manages vendors (create, edit, deactivate; never hard delete) and employees | Must |
| FR-13 | Settings screen for email and alert rules | Must |
| FR-14 | Vendors and employees see only their own projects and tasks | Must |

## 6. Non-functional requirements

| Area | Requirement |
|---|---|
| Security | No default or hard-coded secrets; secrets from environment; HTTPS only; role and ownership checks on every endpoint; rate limiting on login and writes; upload validation; audit of approvals and deletions |
| Performance | Project list and task tree load in under 2 seconds for [50] projects and [5,000] tasks at [100] concurrent users (to be confirmed by load test) |
| Availability | 99.5 % monthly during business hours; daily backup with tested restore |
| Accessibility | Keyboard navigation, form labels, colour contrast to WCAG 2.2 AA on the admin app |
| Usability | Responsive layout for laptop and tablet; clear empty and error states |
| Maintainability | Modular code by feature; automated tests; coverage of at least 80 % on new code; documented API |
| Localisation | English UI; Odia brand name retained; language for emails to be confirmed |
| Data | Flyway for every schema change; no edits to applied migrations; retention rules agreed with the client |
| Observability | Structured logs with retention; health endpoint; alerts for errors and failed email |
| Compliance | The client's data-protection policy applies; any external service that receives project data must be approved |

## 7. Technical environment

- **Current stack:** Java 17+, Spring Boot 3.5, PostgreSQL, Maven, Next.js 16, React 19, Tailwind CSS 4, TanStack Query.
- Vendors may propose an alternative stack. Any change to the stack must be justified against the requirements, costed,
  and include a migration plan from the baseline.
- Hosting: [on-premise / client-approved cloud]. The vendor states the hosting specification it assumes.
- Email: client SMTP account, provided by the client.

## 8. Vendor qualifications

The vendor must show:

1. At least [3] projects in the last [5] years that delivered a web application with a relational database and role-based
   access, with references.
2. Experience with Java and Spring Boot, and with a React or Next.js front end.
3. A security practice: how the vendor finds and fixes vulnerabilities, and whether an independent party reviews the
   work before go-live.
4. Named key personnel with CVs: project manager, lead developer, QA lead, UX or front-end lead, DevOps lead.
5. Certifications and insurance as required by the client's procurement policy (ISO 27001 or equivalent is preferred).
6. Financial standing: last [2] years of audited accounts or a bank reference.
7. No conflict of interest with the client and no current litigation over software IP.

## 9. Proposal format

Proposals must be in English, in PDF, no more than [40] pages excluding CVs and annexes. Structure:

1. **Executive summary** (max 2 pages): approach, team, timeline, price in one line.
2. **Understanding of the requirement**: restate the objectives and the baseline in your own words; list the risks
   you see.
3. **Technical approach**: architecture, the baseline option and any rebuild option, testing strategy, security plan,
   deployment plan.
4. **Work plan**: a Gantt chart with milestones M0 to M7 from Appendix A; resource plan by week.
5. **Team**: roles, named people, time allocation, CVs (max 2 pages each).
6. **Compliance matrix**: a table answering each requirement FR-01 to FR-14 and NFR areas with *Complies / Partly /
   Does not comply* and a reference to your section.
7. **Commercial proposal** in the format in section 10.
8. **Assumptions, exclusions and dependencies** (must match the SOW, section 9 of Appendix A).
9. **Hypercare and support offer** (section 7 of Appendix A), with prices for [12] months of support after hypercare.
10. **References**: at least [3], with contact name, role and project scope.
11. **Declarations**: conflict of interest, insurance, sanctions and anti-corruption statements signed by an authorised
    signatory.

## 10. Commercial proposal

Vendors must give prices in [INR] excluding taxes, in this structure:

| Item | Unit | Qty | Rate | Total |
|---|---|---|---|---|
| Work packages WP-01 to WP-17 (by milestone, see Appendix A section 6) | Fixed | 8 milestones | | |
| Optional: AI assistant hosting decision and integration (WP-13) | Fixed | 1 | | |
| Optional: data import of client spreadsheets (WP-11) | Per project | [n] | | |
| Hypercare ([30] days) | Fixed | 1 | | |
| Support after hypercare | Per month | [12] | | |
| Training ([5] sessions) | Fixed | 1 | | |
| Change-request rate card | Per person-day by role | | | |
| Hosting and third-party licence costs (if vendor-supplied) | Per year | 1 | | |

Payment terms: [30 % at signing, then per accepted milestone, 30 days after invoice]. Retention: [5 %] held until final
acceptance. Price validity: [90] days from the submission deadline.

## 11. Evaluation

Proposals pass a **mandatory check** first: complete submission, valid declarations, and a compliance matrix. Failing
any of these ends the evaluation.

Scored proposals are evaluated as follows:

| Criterion | Weight |
|---|---|
| Technical approach and architecture (including the security plan) | 25 % |
| Understanding of the requirement and risk handling | 15 % |
| Team qualifications and relevant experience | 20 % |
| Work plan, timeline and milestone realism | 10 % |
| Quality assurance, testing and go-live plan | 10 % |
| Support, hypercare and knowledge transfer | 5 % |
| Commercial value (total cost of ownership over 3 years) | 15 % |

Scoring uses a 0–5 scale per criterion, multiplied by weight. The top [3] vendors may be invited to a demonstration
and a clarification workshop. A reference check is made for the preferred vendor.

The client may reject any or all proposals and is not obliged to choose the lowest price.

## 12. Timetable

| Step | Date |
|---|---|
| RFP issued | [dd-mmm-yyyy] |
| Vendor briefing (optional, online) | [dd-mmm-yyyy] |
| Written questions due | [dd-mmm-yyyy] |
| Answers published to all vendors | [dd-mmm-yyyy] |
| Proposal submission deadline | [dd-mmm-yyyy, hh:mm IST] |
| Shortlist and demonstrations | [dd-mmm-yyyy to dd-mmm-yyyy] |
| Award decision | [dd-mmm-yyyy] |
| Contract signature and kick-off | [dd-mmm-yyyy] |

## 13. Submission instructions

- Submit by email to [procurement address] with the subject line `[RFP-DAM-2026-001] Proposal – [Vendor name]`.
- Send the technical and commercial parts as separate PDF files. Do not include prices in the technical part.
- Late proposals are not evaluated.
- Questions go in writing to the contact in the header only. Answers are shared with all vendors without naming the
  question's author.

## 14. Terms and conditions

1. This RFP does not oblige the client to award a contract, and all costs of preparing a proposal are borne by the
   vendor.
2. The client owns all code, documents and data produced under the contract, unless agreed otherwise in writing.
3. The vendor must keep client data confidential and must not use it for any other purpose, including to train AI models.
4. The vendor must comply with the client's data-protection and information-security policies and with applicable law.
5. Subcontracting needs prior written approval.
6. Disputes are governed by the laws of [jurisdiction].
7. Proposals remain valid for [90] days from the submission deadline.

---

## Appendix A — Statement of Work

The full statement of work is in [`docs/SOW.md`](SOW.md). It defines the work packages (WP-01 to WP-17), milestones,
service levels, client responsibilities, acceptance and open questions. Vendors must respond to every open question
in the SOW, section 11, in their proposal.
