package com.dam.progress;

import com.dam.common.CurrentUser;
import com.dam.project.Project;
import com.dam.task.Task;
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

/** Engineers review vendor progress. ENGINEER only (SecurityConfig). */
@RestController
@RequestMapping("/api/engineer")
public class EngineerController {

    private final EngineerReviewService review;

    EngineerController(EngineerReviewService review) {
        this.review = review;
    }

    @GetMapping("/projects")
    List<Project> projects(@AuthenticationPrincipal Jwt token) {
        return review.projects(CurrentUser.id(token));
    }

    /** The tasks of a project that are assigned to the engineer, in outline order. */
    @GetMapping("/projects/{projectId}/tasks")
    List<Task> assignedTasks(@AuthenticationPrincipal Jwt token, @PathVariable long projectId) {
        return review.assignedTasks(CurrentUser.id(token), projectId);
    }

    /** Newest first, at most 200. Filter by status (default: all) and project. */
    @GetMapping("/progress")
    List<ProgressEntry> list(@AuthenticationPrincipal Jwt token, @RequestParam(required = false) String status,
            @RequestParam(required = false) Long projectId) {
        return review.list(CurrentUser.id(token), status, projectId);
    }

    @GetMapping("/progress/{id}")
    ProgressEntry get(@AuthenticationPrincipal Jwt token, @PathVariable long id) {
        return review.get(CurrentUser.id(token), id);
    }

    @GetMapping("/progress/{id}/attachments/{attachmentId}")
    ResponseEntity<byte[]> attachment(@AuthenticationPrincipal Jwt token, @PathVariable long id,
            @PathVariable long attachmentId) {
        return Downloads.of(review.attachment(CurrentUser.id(token), id, attachmentId));
    }

    @PostMapping("/progress/{id}/approve")
    ProgressEntry approve(@AuthenticationPrincipal Jwt token, @PathVariable long id,
            @Valid @RequestBody(required = false) Approval request) {
        return review.approve(CurrentUser.id(token), id, request == null ? null : request.approvedQty(),
                request == null ? null : request.remark());
    }

    @PostMapping("/progress/{id}/reject")
    ProgressEntry reject(@AuthenticationPrincipal Jwt token, @PathVariable long id,
            @Valid @RequestBody Rejection request) {
        return review.reject(CurrentUser.id(token), id, request.remark());
    }
}
