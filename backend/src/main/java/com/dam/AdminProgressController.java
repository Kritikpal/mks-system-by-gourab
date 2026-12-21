package com.dam;

import com.dam.Responses.ProgressEntry;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Read-only view of every progress update vendors sent to engineers, across all projects. ADMIN only (SecurityConfig). */
@RestController
@RequestMapping("/api/admin/progress")
public class AdminProgressController {

    private static final Set<String> STATUSES = Set.of("PENDING", "APPROVED", "REJECTED");

    record Reminder(@Size(max = 500) String note) {}

    record Reminded(int sent, OffsetDateTime remindedAt) {}

    private final ProgressStore progress;
    private final JdbcTemplate db;
    private final EmailNotifier notifier;

    AdminProgressController(ProgressStore progress, JdbcTemplate db, EmailNotifier notifier) {
        this.progress = progress;
        this.db = db;
        this.notifier = notifier;
    }

    /** Emails the project's engineers to review a pending request, and records when. The optional note is shown in the email. */
    @PostMapping("/{id}/notify")
    @Transactional
    Reminded notify(@AuthenticationPrincipal Jwt token, @PathVariable long id,
            @Valid @RequestBody(required = false) Reminder request) {
        String status = db.queryForList("SELECT status FROM progress_update WHERE id = ? FOR UPDATE", String.class, id)
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Progress update not found"));
        if (!"PENDING".equals(status)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a pending request can be reminded about");
        }
        String admin = db.queryForObject("SELECT name FROM app_user WHERE id = ?", String.class,
                Long.parseLong(token.getSubject()));
        String note = request == null || request.note() == null || request.note().isBlank() ? null : request.note().strip();
        int sent = notifier.remind(id, admin, note);
        Long taskId = db.queryForObject("SELECT task_id FROM progress_update WHERE id = ?", Long.class, id);
        db.update("UPDATE task SET notify_count = notify_count + 1 WHERE id = ?", taskId);
        db.update("INSERT INTO task_notification (task_id, kind, sent_by, recipient_count, note) VALUES (?, 'REMINDER', ?, ?, ?)",
                taskId, admin, sent, note);
        OffsetDateTime at = db.queryForObject(
                "UPDATE progress_update SET last_reminded_at = now() WHERE id = ? RETURNING last_reminded_at",
                OffsetDateTime.class, id);
        return new Reminded(sent, at);
    }

    /** Newest first, at most 200. Filter by status (default: all) and project. */
    @GetMapping
    List<ProgressEntry> list(@RequestParam(required = false) String status,
            @RequestParam(required = false) Long projectId) {
        if (status != null && !STATUSES.contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "status must be PENDING, APPROVED or REJECTED");
        }
        return progress.find("""
                WHERE (?::text IS NULL OR p.status = ?) AND (?::bigint IS NULL OR t.project_id = ?)
                ORDER BY p.received_at DESC, p.id DESC LIMIT 200""", status, status, projectId, projectId);
    }

    @GetMapping("/{id}")
    ProgressEntry get(@PathVariable long id) {
        return progress.find("WHERE p.id = ?", id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Progress update not found"));
    }

    @GetMapping("/{id}/attachments/{attachmentId}")
    ResponseEntity<byte[]> attachment(@PathVariable long id, @PathVariable long attachmentId) {
        return progress.download(id, attachmentId);
    }
}
