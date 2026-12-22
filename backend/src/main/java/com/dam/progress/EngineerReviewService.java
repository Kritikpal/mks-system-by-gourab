package com.dam.progress;

import com.dam.common.ApiException;
import com.dam.notification.EmailNotifier;
import com.dam.progress.ProgressRepository.LockedTask;
import com.dam.progress.ProgressRepository.PendingUpdate;
import com.dam.project.Project;
import com.dam.project.ProjectRepository;
import com.dam.task.TaskTree;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Engineers review the progress vendors report, limited to their mapped projects (anything else is a 404).
 * Approving adds the reported quantity to the task; rejecting leaves the task untouched.
 */
@Service
class EngineerReviewService {

    private final ProgressRepository progress;
    private final ProjectRepository projects;
    private final TaskTree tree;
    private final EmailNotifier notifier;

    EngineerReviewService(ProgressRepository progress, ProjectRepository projects, TaskTree tree,
            EmailNotifier notifier) {
        this.progress = progress;
        this.projects = projects;
        this.tree = tree;
        this.notifier = notifier;
    }

    List<Project> projects(long userId) {
        return projects.forUser(userId);
    }

    List<ProgressEntry> list(long userId, String status, Long projectId) {
        ProgressStatus.requireValidFilter(status);
        return progress.searchForUser(userId, status, projectId);
    }

    ProgressEntry get(long userId, long id) {
        requireVisible(userId, id);
        return progress.findById(id).orElseThrow(EngineerReviewService::notFound);
    }

    StoredFile attachment(long userId, long id, long attachmentId) {
        requireVisible(userId, id);
        return progress.file(id, attachmentId).orElseThrow(() -> ApiException.notFound("Attachment not found"));
    }

    /** Adds the reported quantity to the task (the vendor reports only what was done since the last update). */
    @Transactional
    ProgressEntry approve(long userId, long id, String remark) {
        PendingUpdate update = lockPending(id, userId);
        LockedTask task = progress.lockTaskOf(update.taskId());
        if (task.summary()) {
            throw ApiException.conflict("This task now has sub-tasks, so it cannot take progress; reject this update");
        }
        LocalDateTime start = update.start() != null ? update.start() : task.actualStart();
        LocalDateTime finish = update.finish() != null ? update.finish() : task.actualFinish();
        if (start != null && finish != null && finish.isBefore(start)) {
            throw ApiException.conflict("The actual finish is before the task's actual start; reject this update");
        }
        // The task's quantity or progress may have changed since the vendor reported.
        if (task.doneQty().add(update.doneQty()).compareTo(task.qty()) > 0) {
            throw ApiException.conflict("This update is more than the task's remaining quantity; reject it");
        }
        progress.review(id, userId, "APPROVED", remark, true);
        progress.applyToTask(update.taskId(), update.doneQty(), start, finish);
        tree.refresh(task.projectId()); // percents and statuses
        notifier.progressApproved(id); // sent only after this transaction commits
        return get(userId, id);
    }

    @Transactional
    ProgressEntry reject(long userId, long id, String remark) {
        lockPending(id, userId);
        progress.review(id, userId, "REJECTED", remark, false);
        return get(userId, id);
    }

    /** Locks the update so two engineers cannot decide it twice; 404 if not in a mapped project, 409 if decided. */
    private PendingUpdate lockPending(long id, long userId) {
        PendingUpdate update = progress.lockUpdateOf(id, userId).orElseThrow(EngineerReviewService::notFound);
        if (!update.status().equals("PENDING")) {
            throw ApiException.conflict("Already " + update.status().toLowerCase());
        }
        return update;
    }

    private void requireVisible(long userId, long id) {
        if (!progress.visibleTo(id, userId)) {
            throw notFound();
        }
    }

    private static ApiException notFound() {
        return ApiException.notFound("Progress update not found");
    }
}
