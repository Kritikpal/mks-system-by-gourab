package com.dam.notification;

import com.dam.common.CurrentUser;
import com.dam.notification.NotificationRepository.TaskNotification;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Delay alerts for a project's people. ADMIN only, enforced by SecurityConfig. */
@RestController
@RequestMapping("/api/admin/projects/{id}")
public class DelayNotificationController {

    private final DelayNotificationService alerts;

    DelayNotificationController(DelayNotificationService alerts) {
        this.alerts = alerts;
    }

    @PostMapping("/tasks/{taskId}/notify-delay")
    DelayNotified notifyDelay(@AuthenticationPrincipal Jwt token, @PathVariable long id, @PathVariable long taskId,
            @Valid @RequestBody(required = false) DelayReminder request) {
        return alerts.notifyOne(id, taskId, CurrentUser.id(token), request == null ? null : request.note());
    }

    @PostMapping("/delayed-tasks/notify")
    DelayNotified notifyDelayedBatch(@AuthenticationPrincipal Jwt token, @PathVariable long id,
            @Valid @RequestBody BatchDelayReminder request) {
        return alerts.notifyMany(id, request.taskIds(), CurrentUser.id(token), request.note());
    }

    @GetMapping("/tasks/{taskId}/notifications")
    List<TaskNotification> history(@PathVariable long id, @PathVariable long taskId) {
        return alerts.history(id, taskId);
    }
}
