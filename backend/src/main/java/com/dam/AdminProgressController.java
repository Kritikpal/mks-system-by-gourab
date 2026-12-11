package com.dam;

import com.dam.Responses.ProgressEntry;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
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

    private final ProgressStore progress;

    AdminProgressController(ProgressStore progress) {
        this.progress = progress;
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
