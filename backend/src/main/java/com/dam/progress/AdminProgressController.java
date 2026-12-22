package com.dam.progress;

import com.dam.common.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Every progress update vendors sent to engineers, across all projects. ADMIN only (SecurityConfig). */
@RestController
@RequestMapping("/api/admin/progress")
public class AdminProgressController {

    private final AdminProgressService admin;

    AdminProgressController(AdminProgressService admin) {
        this.admin = admin;
    }

    /** The optional note is shown in the email. */
    @PostMapping("/{id}/notify")
    Reminded notify(@AuthenticationPrincipal Jwt token, @PathVariable long id,
            @Valid @RequestBody(required = false) Reminder request) {
        return admin.remind(id, CurrentUser.id(token), request == null ? null : request.note());
    }

    /** Newest first, at most 200. Filter by status (default: all) and project. */
    @GetMapping
    List<ProgressEntry> list(@RequestParam(required = false) String status,
            @RequestParam(required = false) Long projectId) {
        return admin.list(status, projectId);
    }

    @GetMapping("/{id}")
    ProgressEntry get(@PathVariable long id) {
        return admin.get(id);
    }

    @GetMapping("/{id}/attachments/{attachmentId}")
    ResponseEntity<byte[]> attachment(@PathVariable long id, @PathVariable long attachmentId) {
        return Downloads.of(admin.attachment(id, attachmentId));
    }
}
