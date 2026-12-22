package com.dam.notification;

import com.dam.account.AccountRepository;
import com.dam.common.ApiException;
import com.dam.common.IndiaTime;
import com.dam.notification.NotificationRepository.TaskNotification;
import com.dam.project.ProjectService;
import com.dam.settings.SettingsRepository;
import com.dam.task.Task;
import com.dam.task.TaskRepository;
import com.dam.task.TaskService;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.stereotype.Service;

/** An admin alerting the people on a project about delayed tasks, and the record of those alerts. */
@Service
class DelayNotificationService {

    private static final String KIND = "DELAY";

    private final ProjectService projects;
    private final TaskService taskService;
    private final TaskRepository tasks;
    private final AccountRepository accounts;
    private final EmailNotifier notifier;
    private final NotificationRepository history;
    private final SettingsRepository settings;

    DelayNotificationService(ProjectService projects, TaskService taskService, TaskRepository tasks,
            AccountRepository accounts, EmailNotifier notifier, NotificationRepository history,
            SettingsRepository settings) {
        this.projects = projects;
        this.taskService = taskService;
        this.tasks = tasks;
        this.accounts = accounts;
        this.notifier = notifier;
        this.history = history;
        this.settings = settings;
    }

    /** Emails all active vendors and engineers on the project about one delayed task. */
    DelayNotified notifyOne(long projectId, long taskId, long adminId, String note) {
        projects.get(projectId);
        Task task = taskService.get(projectId, taskId);
        if (!isDelayed(List.of(task))) {
            throw ApiException.conflict("Only a delayed task can be notified about");
        }
        String admin = accounts.nameOf(adminId);
        String cleanNote = clean(note);
        int sent = notifier.notifyDelayedTask(projectId, taskId, admin, cleanNote);
        tasks.incrementNotifyCount(List.of(taskId));
        history.record(taskId, KIND, admin, sent, cleanNote);
        return new DelayNotified(sent, OffsetDateTime.now());
    }

    /** One email about several delayed tasks. */
    DelayNotified notifyMany(long projectId, List<Long> requested, long adminId, String note) {
        projects.get(projectId);
        List<Long> ids = requested.stream().distinct().toList();
        if (ids.isEmpty()) {
            throw ApiException.badRequest("At least one task must be selected");
        }
        List<Task> selected = tasks.findAll(projectId, ids);
        if (selected.size() != ids.size()) {
            throw ApiException.notFound("One or more tasks were not found");
        }
        if (!isDelayed(selected)) {
            throw ApiException.conflict("Only delayed tasks can be notified about");
        }
        String admin = accounts.nameOf(adminId);
        String cleanNote = clean(note);
        int sent = notifier.notifyDelayedTasks(projectId, ids, admin, cleanNote);
        tasks.incrementNotifyCount(ids);
        ids.forEach(id -> history.record(id, KIND, admin, sent, cleanNote));
        return new DelayNotified(sent, OffsetDateTime.now());
    }

    List<TaskNotification> history(long projectId, long taskId) {
        projects.get(projectId);
        taskService.get(projectId, taskId);
        return history.history(taskId);
    }

    private boolean isDelayed(List<Task> selected) {
        LocalDate today = IndiaTime.today();
        int afterDays = settings.get().delayAfterDays();
        return selected.stream().allMatch(task -> task.isDelayed(today, afterDays));
    }

    private static String clean(String note) {
        return note == null || note.isBlank() ? null : note.strip();
    }
}
