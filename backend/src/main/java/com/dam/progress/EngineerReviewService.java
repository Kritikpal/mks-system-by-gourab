package com.dam.progress;

import com.dam.common.ApiException;
import com.dam.notification.EmailNotifier;
import com.dam.progress.ProgressRepository.LockedTask;
import com.dam.progress.ProgressRepository.PendingUpdate;
import com.dam.project.Project;
import com.dam.project.ProjectRepository;
import com.dam.task.ProgressRollup;
import com.dam.task.Task;
import com.dam.task.TaskRepository;
import com.dam.task.TaskTree;
import java.math.BigDecimal;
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
    private final TaskRepository tasks;
    private final EmailNotifier notifier;

    EngineerReviewService(ProgressRepository progress, ProjectRepository projects, TaskTree tree,
            TaskRepository tasks, EmailNotifier notifier) {
        this.progress = progress;
        this.projects = projects;
        this.tree = tree;
        this.tasks = tasks;
        this.notifier = notifier;
    }

    List<Project> projects(long userId) {
        return projects.forUser(userId);
    }

    /** The tasks of a mapped project that are assigned to this engineer; other projects answer 404. */
    List<Task> assignedTasks(long userId, long projectId) {
        if (!progress.isMyProject(userId, projectId)) {
            throw ApiException.notFound("Project not found");
        }
        return tasks.forEngineer(projectId, userId);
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

    /**
     * Adds the approved quantity to the task. approvedQty null means all of the reported quantity. Any part not
     * approved is closed with this request; the vendor sends it again as a new report.
     */
    @Transactional
    ProgressEntry approve(long userId, long id, BigDecimal approvedQty, String remark) {
        PendingUpdate update = lockPending(id, userId);
        LockedTask task = progress.lockTaskOf(update.taskId());
        if (task.summary()) {
            throw ApiException.conflict("This task now has sub-tasks, so it cannot take progress; reject this update");
        }
        BigDecimal approved = approvedQty == null ? update.doneQty() : approvedQty;
        if (approved.signum() <= 0) {
            throw ApiException.badRequest("Approve some quantity, or reject the update");
        }
        if (approved.compareTo(update.doneQty()) > 0) {
            throw ApiException.badRequest("The approved quantity is more than the reported " + update.doneQty());
        }
        LocalDateTime start = update.start() != null ? update.start() : task.actualStart();
        LocalDateTime finish = update.finish() != null ? update.finish() : task.actualFinish();
        if (start != null && finish != null && finish.isBefore(start)) {
            throw ApiException.conflict("The actual finish is before the task's actual start; reject this update");
        }
        // The task's quantity or progress may have changed since the vendor reported.
        if (task.doneQty().add(approved).compareTo(task.qty()) > 0) {
            throw ApiException.conflict("This update is more than the task's remaining quantity; approve less or reject it");
        }
        progress.review(id, userId, "APPROVED", remark, true, approved);
        progress.applyToTask(update.taskId(), approved, start, finish);
        BigDecimal notApproved = update.doneQty().subtract(approved);
        if (notApproved.signum() > 0) {
            String note = "Partly approved: " + approved.stripTrailingZeros().toPlainString() + " of "
                    + update.doneQty().stripTrailingZeros().toPlainString() + " approved, the rest was not approved";
            progress.insertRejectedRemainder(id, userId, notApproved, ProgressRollup.percent(notApproved, task.qty()), note);
        }

        tree.refresh(task.projectId()); // percents and statuses
        notifier.progressApproved(id); // sent only after this transaction commits
        return get(userId, id);
    }

    @Transactional
    ProgressEntry reject(long userId, long id, String remark) {
        lockPending(id, userId);
        progress.review(id, userId, "REJECTED", remark, false, null);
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
