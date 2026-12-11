package com.dam;

import com.dam.Responses.ProgressEntry;
import com.dam.Responses.ProjectSummary;
import com.dam.Responses.Task;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Project details and who works on each project. ADMIN only, enforced by SecurityConfig. */
@RestController
@RequestMapping("/api/admin/projects")
public class AdminProjectController {

    record ProjectRequest(@NotBlank @Size(max = 200) String title, LocalDateTime startDate,
            LocalDateTime finishDate) {}

    record Member(long id, String name, String email, String phone, boolean active) {}

    record Assignments(List<Member> vendors, List<Member> engineers) {}

    /** The full set of vendors and engineers on the project. A missing list means none. */
    record AssignRequest(List<Long> vendorIds, List<Long> engineerIds) {}

    /** Omitted (null) dates keep the task's current value. Summary tasks only take the name. */
    record TaskRequest(@NotBlank @Size(max = 500) String name, LocalDateTime start, LocalDateTime finish,
            @NotNull @DecimalMin("0") BigDecimal qty, @NotNull @Size(max = 20) String unit) {}

    private record TaskState(boolean summary, LocalDateTime start, LocalDateTime finish) {}

    private static final String TASK_SELECT = """
            SELECT id, parent_id AS "parentId", wbs, outline_level AS "outlineLevel", name,
                   is_summary AS "isSummary", is_milestone AS "isMilestone", start, finish,
                   duration_days AS "durationDays", qty, unit, done_qty AS "doneQty",
                   percent_complete AS "percentComplete",
                   actual_start AS "actualStart", actual_finish AS "actualFinish"
            FROM task WHERE removed_in_import_id IS NULL AND project_id = :id""";

    private static final String SUMMARY = """
            SELECT p.id, p.title, p.start_date AS "startDate", p.finish_date AS "finishDate",
                   count(t.id) AS "taskCount"
            FROM project p LEFT JOIN task t ON t.project_id = p.id AND t.removed_in_import_id IS NULL
            """;

    private final JdbcClient db;
    private final ProjectExporter exporter;
    private final ProgressRollup rollup;

    private final ProgressStore progress;

    AdminProjectController(JdbcClient db, ProjectExporter exporter, ProgressRollup rollup, ProgressStore progress) {
        this.db = db;
        this.exporter = exporter;
        this.rollup = rollup;
        this.progress = progress;
    }

    /** Creates an empty project; a later .mpp upload with the same title (and no GUID) fills it with tasks. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ProjectSummary create(@Valid @RequestBody ProjectRequest request) {
        long id = db.sql("INSERT INTO project (title, start_date, finish_date) VALUES (:t, :s, :f) RETURNING id")
                .param("t", request.title().trim()).param("s", request.startDate()).param("f", request.finishDate())
                .query(Long.class).single();
        return get(id);
    }

    @GetMapping
    List<ProjectSummary> list() {
        return db.sql(SUMMARY + " GROUP BY p.id ORDER BY p.id").query(ProjectSummary.class).list();
    }

    @GetMapping("/{id}")
    ProjectSummary get(@PathVariable long id) {
        return db.sql(SUMMARY + " WHERE p.id = :id GROUP BY p.id").param("id", id).query(ProjectSummary.class)
                .optional().orElseThrow(AdminProjectController::notFound);
    }

    /** Replaces title and dates; a null date clears it. Tasks and assignments are not touched. */
    @PutMapping("/{id}")
    ProjectSummary update(@PathVariable long id, @Valid @RequestBody ProjectRequest request) {
        int changed = db.sql("UPDATE project SET title = :t, start_date = :s, finish_date = :f WHERE id = :id")
                .param("t", request.title().trim()).param("s", request.startDate()).param("f", request.finishDate())
                .param("id", id).update();
        if (changed == 0) {
            throw notFound();
        }
        return get(id);
    }

    /**
     * Permanently deletes the project with its tasks, uploads and assignments. If vendors already reported
     * progress, this answers 409 unless force=true, which also deletes that history and its attachments.
     */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void delete(@PathVariable long id, @RequestParam(defaultValue = "false") boolean force) {
        get(id);
        long reports = db.sql("""
                        SELECT count(*) FROM progress_update p JOIN task t ON t.id = p.task_id
                        WHERE t.project_id = :id""").param("id", id).query(Long.class).single();
        if (reports > 0 && !force) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Project has " + reports + " progress updates; use force=true to delete them too");
        }
        for (String sql : List.of(
                "DELETE FROM progress_attachment WHERE progress_update_id IN (SELECT p.id FROM progress_update p"
                        + " JOIN task t ON t.id = p.task_id WHERE t.project_id = :id)",
                "DELETE FROM progress_update WHERE task_id IN (SELECT id FROM task WHERE project_id = :id)",
                "DELETE FROM task WHERE project_id = :id",
                "DELETE FROM schedule_import WHERE project_id = :id",
                "DELETE FROM user_project WHERE project_id = :id",
                "DELETE FROM project WHERE id = :id")) {
            db.sql(sql).param("id", id).update();
        }
    }

    /** A task plus the vendor's request still waiting for an engineer (at most one per task), or null. */
    record AdminTask(@com.fasterxml.jackson.annotation.JsonUnwrapped Task task, ProgressEntry pendingRequest) {}

    @GetMapping("/{id}/tasks")
    List<AdminTask> tasks(@PathVariable long id) {
        get(id);
        Map<Long, ProgressEntry> pending = new HashMap<>();
        progress.find("WHERE t.project_id = ? AND p.status = 'PENDING' ORDER BY p.received_at, p.id", id)
                .forEach(entry -> pending.put(entry.taskId(), entry));
        return db.sql(TASK_SELECT + " ORDER BY mpp_id").param("id", id).query(Task.class).list().stream()
                .map(task -> new AdminTask(task, pending.get(task.id()))).toList();
    }

    /**
     * Edits one task by hand. A later .mpp import of the same project overwrites these changes. Lowering the
     * quantity below what is done caps the done quantity, and every percent of the project is recalculated.
     */
    @PutMapping("/{id}/tasks/{taskId}")
    @Transactional
    Task updateTask(@PathVariable long id, @PathVariable long taskId, @Valid @RequestBody TaskRequest request) {
        TaskState current = db.sql("""
                        SELECT is_summary, start, finish FROM task
                        WHERE id = :task AND project_id = :id AND removed_in_import_id IS NULL FOR UPDATE""")
                .param("task", taskId).param("id", id)
                .query((row, i) -> new TaskState(row.getBoolean(1), row.getObject(2, LocalDateTime.class),
                        row.getObject(3, LocalDateTime.class)))
                .optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found"));
        String name = request.name().trim();
        if (current.summary()) {
            db.sql("UPDATE task SET name = :n WHERE id = :task").param("n", name).param("task", taskId).update();
            return task(id, taskId);
        }
        LocalDateTime start = request.start() != null ? request.start() : current.start();
        LocalDateTime finish = request.finish() != null ? request.finish() : current.finish();
        if (start != null && finish != null && finish.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The finish is before the start");
        }
        // Duration is in calendar days here, as the weight of this task in its phase's percent.
        BigDecimal days = start != null && finish != null
                ? BigDecimal.valueOf(ChronoUnit.DAYS.between(start.toLocalDate(), finish.toLocalDate()) + 1) : null;
        db.sql("""
                        UPDATE task SET name = :n, start = :s, finish = :f, qty = :q, unit = :u,
                               done_qty = LEAST(done_qty, :q), duration_days = COALESCE(:d, duration_days)
                        WHERE id = :task""")
                .param("n", name).param("s", start).param("f", finish).param("q", request.qty())
                .param("u", request.unit().trim()).param("d", days).param("task", taskId).update();
        rollup.recalculate(id);
        return task(id, taskId);
    }

    private Task task(long projectId, long taskId) {
        return db.sql(TASK_SELECT + " AND id = :task").param("id", projectId).param("task", taskId)
                .query(Task.class).single();
    }

    /**
     * Generates a Microsoft Project file from the project's current tasks and progress and downloads it.
     * The format is MS Project XML (.xml), because the binary .mpp format cannot be written.
     */
    @GetMapping("/{id}/export")
    ResponseEntity<byte[]> export(@PathVariable long id, @RequestParam(defaultValue = "xml") String format)
            throws IOException {
        boolean excel = format.equals("xlsx");
        if (!excel && !format.equals("xml")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "format must be xml or xlsx");
        }
        byte[] bytes = excel ? exporter.exportExcel(id) : exporter.export(id);
        if (bytes == null) {
            throw notFound();
        }
        String title = db.sql("SELECT title FROM project WHERE id = :id").param("id", id)
                .query(String.class).single();
        return ResponseEntity.ok()
                .contentType(excel
                        ? MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                        : MediaType.APPLICATION_XML)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(title.replaceAll("[\\\\/:*?\"<>|]", "_") + (excel ? ".xlsx" : ".xml"),
                                StandardCharsets.UTF_8)
                        .build().toString())
                .body(bytes);
    }

    @GetMapping("/{id}/assignments")
    Assignments assignments(@PathVariable long id) {
        get(id);
        return new Assignments(members(id, "VENDOR"), members(id, "ENGINEER"));
    }

    /** Sets the vendors and engineers on the project in one call: anyone not listed is unassigned. */
    @PutMapping("/{id}/assignments")
    @Transactional
    Assignments assign(@PathVariable long id, @RequestBody AssignRequest request) {
        get(id);
        List<Long> vendors = distinct(request.vendorIds());
        List<Long> engineers = distinct(request.engineerIds());
        requireRole("vendorIds", vendors, "VENDOR");
        requireRole("engineerIds", engineers, "ENGINEER");
        db.sql("""
                DELETE FROM user_project WHERE project_id = :id
                  AND user_id IN (SELECT id FROM app_user WHERE role IN ('VENDOR', 'ENGINEER'))""")
                .param("id", id).update();
        for (long user : concat(vendors, engineers)) {
            db.sql("INSERT INTO user_project (user_id, project_id) VALUES (:user, :id)")
                    .param("user", user).param("id", id).update();
        }
        return assignments(id);
    }

    private List<Member> members(long projectId, String role) {
        return db.sql("""
                        SELECT u.id, u.name, u.email, u.phone, u.is_active AS active
                        FROM user_project up JOIN app_user u ON u.id = up.user_id
                        WHERE up.project_id = :id AND u.role = :role ORDER BY u.name, u.id""")
                .param("id", projectId).param("role", role).query(Member.class).list();
    }

    private void requireRole(String field, List<Long> ids, String role) {
        if (ids.isEmpty()) {
            return;
        }
        long found = db.sql("SELECT count(*) FROM app_user WHERE id IN (:ids) AND role = :role")
                .param("ids", ids).param("role", role).query(Long.class).single();
        if (found != ids.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    field + " must all be existing " + role.toLowerCase() + " accounts");
        }
    }

    private static List<Long> distinct(List<Long> ids) {
        return ids == null ? List.of() : ids.stream().distinct().toList();
    }

    private static List<Long> concat(List<Long> a, List<Long> b) {
        return java.util.stream.Stream.concat(a.stream(), b.stream()).toList();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found");
    }
}
