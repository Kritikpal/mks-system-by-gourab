package com.dam.progress;

import com.dam.account.AccountRepository;
import com.dam.common.ApiException;
import com.dam.notification.EmailNotifier;
import com.dam.notification.NotificationRepository;
import com.dam.task.TaskRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What an admin sees of progress across all projects, and nudging engineers about pending requests. */
@Service
class AdminProgressService {

    private final ProgressRepository progress;
    private final TaskRepository tasks;
    private final AccountRepository accounts;
    private final EmailNotifier notifier;
    private final NotificationRepository history;

    AdminProgressService(ProgressRepository progress, TaskRepository tasks, AccountRepository accounts,
            EmailNotifier notifier, NotificationRepository history) {
        this.progress = progress;
        this.tasks = tasks;
        this.accounts = accounts;
        this.notifier = notifier;
        this.history = history;
    }

    List<ProgressEntry> list(String status, Long projectId) {
        ProgressStatus.requireValidFilter(status);
        return progress.search(status, projectId);
    }

    ProgressEntry get(long id) {
        return progress.findById(id).orElseThrow(() -> ApiException.notFound("Progress update not found"));
    }

    StoredFile attachment(long id, long attachmentId) {
        return progress.file(id, attachmentId).orElseThrow(() -> ApiException.notFound("Attachment not found"));
    }

    /** Emails the project's engineers to review a pending request, and records when. */
    @Transactional
    Reminded remind(long id, long adminId, String note) {
        String status = progress.lockStatusOf(id).orElseThrow(() -> ApiException.notFound("Progress update not found"));
        if (!"PENDING".equals(status)) {
            throw ApiException.conflict("Only a pending request can be reminded about");
        }
        String admin = accounts.nameOf(adminId);
        String cleanNote = note == null || note.isBlank() ? null : note.strip();
        int sent = notifier.remind(id, admin, cleanNote);
        long taskId = progress.taskIdOf(id);
        tasks.incrementNotifyCount(List.of(taskId));
        history.record(taskId, "REMINDER", admin, sent, cleanNote);
        return new Reminded(sent, progress.markReminded(id));
    }
}
