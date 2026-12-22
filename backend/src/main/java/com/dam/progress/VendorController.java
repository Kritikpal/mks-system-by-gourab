package com.dam.progress;

import com.dam.common.CurrentUser;
import com.dam.project.Project;
import com.dam.task.Task;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Mobile APIs. VENDOR only (SecurityConfig). Progress only changes a task after an engineer approves it. */
@RestController
@RequestMapping("/api/vendor")
public class VendorController {

    private final VendorProgressService vendor;

    VendorController(VendorProgressService vendor) {
        this.vendor = vendor;
    }

    @GetMapping("/projects")
    List<Project> projects(@AuthenticationPrincipal Jwt token) {
        return vendor.projects(CurrentUser.id(token));
    }

    @GetMapping("/projects/{projectId}/tasks")
    List<Task> tasks(@AuthenticationPrincipal Jwt token, @PathVariable long projectId) {
        return vendor.tasks(CurrentUser.id(token), projectId);
    }

    /** Multipart: JSON part "data" plus 1-5 files in "files". */
    @PostMapping(path = "/tasks/{taskId}/progress", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ProgressEntry report(@AuthenticationPrincipal Jwt token, @PathVariable long taskId,
            @Valid @RequestPart("data") ProgressRequest request,
            @RequestPart(value = "files", required = false) List<MultipartFile> files) {
        return vendor.report(CurrentUser.id(token), taskId, request, files);
    }

    @GetMapping("/tasks/{taskId}/progress")
    List<ProgressEntry> history(@AuthenticationPrincipal Jwt token, @PathVariable long taskId) {
        return vendor.history(CurrentUser.id(token), taskId);
    }

    @GetMapping("/progress/{progressId}/attachments/{attachmentId}")
    ResponseEntity<byte[]> attachment(@AuthenticationPrincipal Jwt token, @PathVariable long progressId,
            @PathVariable long attachmentId) {
        return Downloads.of(vendor.attachment(CurrentUser.id(token), progressId, attachmentId));
    }
}
