package com.dam;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import com.dam.Responses.ProgressEntry;
import com.dam.Responses.Project;
import com.dam.Responses.Task;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SimplePropertyRowMapper;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Mobile APIs. VENDOR only (SecurityConfig); every query is limited to projects mapped to the caller,
 * and anything else answers 404 so other projects are not revealed. Progress reports only change a task
 * after an engineer approves them (EngineerController).
 */
@RestController
@RequestMapping("/api/vendor")
public class VendorController {

    /**
     * doneQty is the quantity done since the last approved update, in the task's unit (not the running total);
     * an engineer's approval adds it to the task. The percent is this update's share of the task quantity.
     * A null actualStart or actualFinish keeps the current value. recordedAt is when it was entered on the device.
     */
    record ProgressRequest(
            @NotNull @DecimalMin("0") @Digits(integer = 11, fraction = 3) BigDecimal doneQty,
            LocalDateTime actualStart, LocalDateTime actualFinish,
            @Size(max = 1000) String remark, OffsetDateTime recordedAt) {}

    private record TaskState(boolean summary, BigDecimal qty, BigDecimal doneQty, LocalDateTime actualStart,
            LocalDateTime actualFinish) {}

    private static final String TASK_FIELDS = """
            SELECT t.id, t.parent_id AS "parentId", t.wbs, t.outline_level AS "outlineLevel", t.name,
                   t.is_summary AS "isSummary", t.is_milestone AS "isMilestone", t.start, t.finish,
                   t.duration_days AS "durationDays", t.qty, t.unit, t.done_qty AS "doneQty",
                   t.percent_complete AS "percentComplete",
                   t.actual_start AS "actualStart", t.actual_finish AS "actualFinish",
                   t.notify_count AS "notifyCount"
            FROM task t
            """;

    /** Parameters: task id, user id. */
    private static final String MY_TASK = """
            FROM task t JOIN user_project up ON up.project_id = t.project_id
            WHERE t.id = ? AND up.user_id = ? AND t.removed_in_import_id IS NULL
            """;

    private final JdbcTemplate db;
    private final ProgressStore progress;
    private final EmailNotifier notifier;

    VendorController(JdbcTemplate db, ProgressStore progress, EmailNotifier notifier) {
        this.db = db;
        this.progress = progress;
        this.notifier = notifier;
    }

    @GetMapping("/projects")
    List<Project> projects(@AuthenticationPrincipal Jwt token) {
        return query(Project.class, """
                SELECT p.id, p.title, p.start_date, p.finish_date
                FROM project p JOIN user_project up ON up.project_id = p.id
                WHERE up.user_id = ? ORDER BY p.id""", userId(token));
    }

    @GetMapping("/projects/{projectId}/tasks")
    List<Task> tasks(@AuthenticationPrincipal Jwt token, @PathVariable long projectId) {
        if (db.queryForList("SELECT 1 FROM user_project WHERE user_id = ? AND project_id = ?",
                userId(token), projectId).isEmpty()) {
            throw notFound("Project");
        }
        return query(Task.class, TASK_FIELDS
                + " WHERE t.project_id = ? AND t.removed_in_import_id IS NULL ORDER BY t.mpp_id", projectId);
    }

    /** Multipart: JSON part "data" plus 1-5 files in "files". Stays PENDING until an engineer approves it. */
    @PostMapping(path = "/tasks/{taskId}/progress", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    ProgressEntry report(@AuthenticationPrincipal Jwt token, @PathVariable long taskId,
            @Valid @RequestPart("data") ProgressRequest request,
            @RequestPart(value = "files", required = false) List<MultipartFile> files) {
        long userId = userId(token);
        TaskState task = db.query("SELECT t.is_summary, t.qty, t.done_qty, t.start, t.finish " + MY_TASK,
                        (row, i) -> new TaskState(row.getBoolean(1), row.getBigDecimal(2), row.getBigDecimal(3),
                                row.getObject(4, LocalDateTime.class), row.getObject(5, LocalDateTime.class)),
                        taskId, userId)
                .stream().findFirst().orElseThrow(() -> notFound("Task"));
        if (task.summary()) {
            throw badRequest("Progress cannot be set on a summary task");
        }
        if (task.qty().signum() == 0) {
            throw badRequest("This task has no quantity, so progress cannot be entered");
        }
        BigDecimal remaining = task.qty().subtract(task.doneQty());
        if (request.doneQty().compareTo(remaining) > 0) {
            throw badRequest("doneQty is more than the remaining quantity "
                    + remaining.max(BigDecimal.ZERO).stripTrailingZeros().toPlainString());
        }
        LocalDateTime start = request.actualStart() != null ? request.actualStart() : task.actualStart();
        LocalDateTime finish = request.actualFinish() != null ? request.actualFinish() : task.actualFinish();
        if (start != null && finish != null && finish.isBefore(start)) {
            throw badRequest("actualFinish is before actualStart");
        }
        // Lock the task row so two simultaneous reports cannot both pass the pending check.
        db.queryForObject("SELECT id FROM task WHERE id = ? FOR UPDATE", Long.class, taskId);
        if (db.queryForObject("SELECT EXISTS (SELECT 1 FROM progress_update WHERE task_id = ? AND status = 'PENDING')",
                Boolean.class, taskId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A progress update for this task is still waiting for approval");
        }
        List<MultipartFile> attachments = ProgressStore.checkFiles(files);
        // A device clock running ahead must not block later updates.
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime recordedAt = request.recordedAt() == null || request.recordedAt().isAfter(now)
                ? now : request.recordedAt();

        long id = db.queryForObject("""
                INSERT INTO progress_update
                    (user_id, task_id, done_qty, percent_complete, actual_start, actual_finish, remark, recorded_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class,
                userId, taskId, request.doneQty(), ProgressRollup.percent(request.doneQty(), task.qty()),
                request.actualStart(), request.actualFinish(), request.remark(), recordedAt);
        progress.saveFiles(id, attachments);
        notifier.progressReported(id); // sent only after this transaction commits
        return progress.find("WHERE p.id = ?", id).get(0);
    }

    @GetMapping("/tasks/{taskId}/progress")
    List<ProgressEntry> history(@AuthenticationPrincipal Jwt token, @PathVariable long taskId) {
        if (db.queryForList("SELECT 1 " + MY_TASK, taskId, userId(token)).isEmpty()) {
            throw notFound("Task");
        }
        return progress.find("WHERE p.task_id = ? ORDER BY p.recorded_at DESC, p.id DESC", taskId);
    }

    @GetMapping("/progress/{progressId}/attachments/{attachmentId}")
    ResponseEntity<byte[]> attachment(@AuthenticationPrincipal Jwt token, @PathVariable long progressId,
            @PathVariable long attachmentId) {
        if (!progress.visibleTo(progressId, userId(token))) {
            throw notFound("Progress update");
        }
        return progress.download(progressId, attachmentId);
    }

    private <T> List<T> query(Class<T> type, String sql, Object... args) {
        return db.query(sql, new SimplePropertyRowMapper<>(type), args);
    }

    private static long userId(Jwt token) {
        return Long.parseLong(token.getSubject());
    }

    private static ResponseStatusException notFound(String what) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, what + " not found");
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
