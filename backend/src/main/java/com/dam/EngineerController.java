package com.dam;

import com.dam.Responses.ProgressEntry;
import com.dam.Responses.Project;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SimplePropertyRowMapper;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Engineers review the progress vendors report. ENGINEER only (SecurityConfig); limited to mapped projects,
 * anything else answers 404. Approving adds the reported quantity to the task; rejecting leaves the task untouched.
 */
@RestController
@RequestMapping("/api/engineer")
public class EngineerController {

    record Approval(@Size(max = 1000) String remark) {}

    record Rejection(@NotBlank @Size(max = 1000) String remark) {}

    private record Pending(long taskId, String status, java.math.BigDecimal doneQty, LocalDateTime start,
            LocalDateTime finish) {}

    private record TaskState(long projectId, LocalDateTime start, LocalDateTime finish, boolean removed,
            java.math.BigDecimal qty, java.math.BigDecimal doneQty) {}

    private static final Set<String> STATUSES = Set.of("PENDING", "APPROVED", "REJECTED");

    private final JdbcTemplate db;
    private final ProgressStore progress;
    private final ProgressRollup rollup;

    private final EmailNotifier notifier;

    EngineerController(JdbcTemplate db, ProgressStore progress, ProgressRollup rollup, EmailNotifier notifier) {
        this.notifier = notifier;
        this.db = db;
        this.progress = progress;
        this.rollup = rollup;
    }

    @GetMapping("/projects")
    List<Project> projects(@AuthenticationPrincipal Jwt token) {
        return db.query("""
                SELECT p.id, p.title, p.start_date, p.finish_date
                FROM project p JOIN user_project up ON up.project_id = p.id
                WHERE up.user_id = ? ORDER BY p.id""", new SimplePropertyRowMapper<>(Project.class), userId(token));
    }

    /** Newest first, at most 200. Filter by status (default: all) and project. */
    @GetMapping("/progress")
    List<ProgressEntry> list(@AuthenticationPrincipal Jwt token, @RequestParam(required = false) String status,
            @RequestParam(required = false) Long projectId) {
        if (status != null && !STATUSES.contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "status must be PENDING, APPROVED or REJECTED");
        }
        return progress.find("""
                WHERE t.project_id IN (SELECT project_id FROM user_project WHERE user_id = ?)
                  AND (?::text IS NULL OR p.status = ?) AND (?::bigint IS NULL OR t.project_id = ?)
                ORDER BY p.received_at DESC, p.id DESC LIMIT 200""",
                userId(token), status, status, projectId, projectId);
    }

    @GetMapping("/progress/{id}")
    ProgressEntry get(@AuthenticationPrincipal Jwt token, @PathVariable long id) {
        if (!progress.visibleTo(id, userId(token))) {
            throw notFound();
        }
        return progress.find("WHERE p.id = ?", id).get(0);
    }

    @GetMapping("/progress/{id}/attachments/{attachmentId}")
    ResponseEntity<byte[]> attachment(@AuthenticationPrincipal Jwt token, @PathVariable long id,
            @PathVariable long attachmentId) {
        if (!progress.visibleTo(id, userId(token))) {
            throw notFound();
        }
        return progress.download(id, attachmentId);
    }

    /**
     * Adds the reported quantity to the task's done quantity (the vendor reports only what was done since the
     * last update). Omitted dates keep the task's current value.
     */
    @PostMapping("/progress/{id}/approve")
    @Transactional
    ProgressEntry approve(@AuthenticationPrincipal Jwt token, @PathVariable long id,
            @Valid @RequestBody(required = false) Approval request) {
        Pending update = lockPending(id, userId(token));
        TaskState task = db.queryForObject("""
                SELECT project_id, start, finish, removed_in_import_id IS NOT NULL, qty, done_qty
                FROM task WHERE id = ? FOR UPDATE""",
                (row, i) -> new TaskState(row.getLong(1), row.getObject(2, LocalDateTime.class),
                        row.getObject(3, LocalDateTime.class), row.getBoolean(4), row.getBigDecimal(5),
                        row.getBigDecimal(6)), update.taskId());
        if (task.removed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The task was removed from the schedule; reject this update");
        }
        LocalDateTime start = update.start() != null ? update.start() : task.start();
        LocalDateTime finish = update.finish() != null ? update.finish() : task.finish();
        if (start != null && finish != null && finish.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The finish is before the task's start; reject this update");
        }
        // The task's quantity or progress may have changed since the vendor reported.
        if (task.doneQty().add(update.doneQty()).compareTo(task.qty()) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This update is more than the task's remaining quantity; reject it");
        }
        review(id, token, "APPROVED", request == null ? null : request.remark(), true);
        db.update("""
                UPDATE task SET done_qty = done_qty + ?, start = ?, finish = ?,
                       progress_source = 'MOBILE', progress_updated_at = now()
                WHERE id = ?""", update.doneQty(), start, finish, update.taskId());
        rollup.recalculate(task.projectId());
        notifier.progressApproved(id); // sent only after this transaction commits
        return progress.find("WHERE p.id = ?", id).get(0);
    }

    @PostMapping("/progress/{id}/reject")
    @Transactional
    ProgressEntry reject(@AuthenticationPrincipal Jwt token, @PathVariable long id,
            @Valid @RequestBody Rejection request) {
        lockPending(id, userId(token));
        review(id, token, "REJECTED", request.remark(), false);
        return progress.find("WHERE p.id = ?", id).get(0);
    }

    /** Locks the update so two engineers cannot decide it twice; 404 if not in a mapped project, 409 if decided. */
    private Pending lockPending(long id, long userId) {
        Pending update = db.query("""
                        SELECT p.task_id, p.status, p.done_qty, p.actual_start, p.actual_finish
                        FROM progress_update p JOIN task t ON t.id = p.task_id
                        JOIN user_project up ON up.project_id = t.project_id
                        WHERE p.id = ? AND up.user_id = ? FOR UPDATE OF p""",
                        (row, i) -> new Pending(row.getLong(1), row.getString(2), row.getBigDecimal(3),
                                row.getObject(4, LocalDateTime.class), row.getObject(5, LocalDateTime.class)),
                        id, userId)
                .stream().findFirst().orElseThrow(EngineerController::notFound);
        if (!update.status().equals("PENDING")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Already " + update.status().toLowerCase());
        }
        return update;
    }

    private void review(long id, Jwt token, String status, String remark, boolean applied) {
        db.update("""
                UPDATE progress_update SET status = ?, reviewed_by = ?, reviewed_at = now(), review_remark = ?,
                       applied = ? WHERE id = ?""", status, userId(token), remark, applied, id);
    }

    private static long userId(Jwt token) {
        return Long.parseLong(token.getSubject());
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Progress update not found");
    }
}
