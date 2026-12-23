package com.dam.progress;

import com.dam.common.ApiException;
import com.dam.notification.EmailNotifier;
import com.dam.progress.ProgressRepository.ReportableTask;
import com.dam.project.Project;
import com.dam.project.ProjectRepository;
import com.dam.task.ProgressRollup;
import com.dam.task.Task;
import com.dam.task.TaskRepository;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * What a vendor can do: see their projects and tasks and report progress. Everything is limited to projects mapped
 * to the caller, and anything else answers 404 so other projects are not revealed.
 */
@Service
class VendorProgressService {

    private final ProgressRepository progress;
    private final ProjectRepository projects;
    private final TaskRepository tasks;
    private final EmailNotifier notifier;

    VendorProgressService(ProgressRepository progress, ProjectRepository projects, TaskRepository tasks,
            EmailNotifier notifier) {
        this.progress = progress;
        this.projects = projects;
        this.tasks = tasks;
        this.notifier = notifier;
    }

    List<Project> projects(long userId) {
        return projects.forUser(userId);
    }

    List<Task> tasks(long userId, long projectId) {
        if (!progress.isMyProject(userId, projectId)) {
            throw ApiException.notFound("Project not found");
        }
        return tasks.forVendor(projectId, userId);
    }

    /** Stays PENDING until an engineer approves it. */
    @Transactional
    ProgressEntry report(long userId, long taskId, ProgressRequest request, List<MultipartFile> files) {
        ReportableTask task = progress.findMyTask(taskId, userId)
                .orElseThrow(() -> ApiException.notFound("Task not found"));
        if (task.summary()) {
            throw ApiException.badRequest("Progress cannot be set on a summary task");
        }
        if (task.qty().signum() == 0) {
            throw ApiException.badRequest("This task has no quantity, so progress cannot be entered");
        }
        BigDecimal remaining = task.qty().subtract(task.doneQty());
        if (request.doneQty().compareTo(remaining) > 0) {
            throw ApiException.badRequest("doneQty is more than the remaining quantity "
                    + remaining.max(BigDecimal.ZERO).stripTrailingZeros().toPlainString());
        }
        LocalDateTime start = request.actualStart() != null ? request.actualStart() : task.actualStart();
        LocalDateTime finish = request.actualFinish() != null ? request.actualFinish() : task.actualFinish();
        if (start != null && finish != null && finish.isBefore(start)) {
            throw ApiException.badRequest("actualFinish is before actualStart");
        }
        progress.lockTask(taskId);
        if (progress.hasPending(taskId)) {
            throw ApiException.conflict("A progress update for this task is still waiting for approval");
        }
        List<MultipartFile> attachments = AttachmentRules.check(files);
        // A device clock running ahead must not block later updates.
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime recordedAt = request.recordedAt() == null || request.recordedAt().isAfter(now)
                ? now : request.recordedAt();
        long id = progress.insert(userId, taskId, request.doneQty(), ProgressRollup.percent(request.doneQty(), task.qty()),
                request.actualStart(), request.actualFinish(), request.remark(), recordedAt);
        try {
            progress.saveFiles(id, attachments);
        } catch (IOException e) {
            throw ApiException.badRequest("Could not read an uploaded file");
        }
        notifier.progressReported(id); // sent only after this transaction commits
        return progress.findById(id).orElseThrow();
    }

    List<ProgressEntry> history(long userId, long taskId) {
        if (progress.findMyTask(taskId, userId).isEmpty()) {
            throw ApiException.notFound("Task not found");
        }
        return progress.forTask(taskId);
    }

    StoredFile attachment(long userId, long progressId, long attachmentId) {
        if (!progress.visibleTo(progressId, userId)) {
            throw ApiException.notFound("Progress update not found");
        }
        return progress.file(progressId, attachmentId).orElseThrow(() -> ApiException.notFound("Attachment not found"));
    }
}
