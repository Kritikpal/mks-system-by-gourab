package com.dam.task;

import com.dam.common.ApiException;
import com.dam.common.IndiaTime;
import com.dam.progress.ProgressEntry;
import com.dam.progress.ProgressRepository;
import com.dam.project.ProjectRepository;
import com.dam.project.ProjectService;
import com.dam.settings.SettingsRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds a project's work breakdown structure: create, edit, delete, move, indent and outdent tasks. After every
 * change {@link TaskTree#refresh} recomputes the outline codes, summary dates, project finish and progress.
 */
@Service
public class TaskService {

    private final TaskRepository tasks;
    private final ProjectRepository projects;
    private final ProjectService projectService;
    private final ProgressRepository progress;
    private final TaskTree tree;
    private final SettingsRepository settings;

    TaskService(TaskRepository tasks, ProjectRepository projects, ProjectService projectService,
            ProgressRepository progress, TaskTree tree,
            SettingsRepository settings) {
        this.tasks = tasks;
        this.projects = projects;
        this.projectService = projectService;
        this.progress = progress;
        this.tree = tree;
        this.settings = settings;
    }

    // ---- reading

    /** The project's tasks in outline order, each with its pending vendor request. */
    public List<AdminTask> list(long projectId) {
        projectService.get(projectId);
        Map<Long, ProgressEntry> pending = pendingRequests(projectId);
        return tasks.forProject(projectId).stream().map(task -> new AdminTask(task, pending.get(task.id()))).toList();
    }

    /** Delayed leaf tasks, oldest first, with days late and any pending request. All queries see the same moment. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<DelayedTask> delayed(long projectId) {
        projectService.get(projectId);
        Map<Long, ProgressEntry> pending = pendingRequests(projectId);
        LocalDate today = IndiaTime.today();
        Map<Long, TaskRepository.Activity> activity = new HashMap<>();
        tasks.activity(projectId).forEach(row -> activity.put(row.taskId(), row));
        return tasks.delayed(projectId, today, settings.get().delayAfterDays()).stream()
                .map(task -> new DelayedTask(task,
                        Math.max(0L, ChronoUnit.DAYS.between(task.finish().toLocalDate(), today)),
                        pending.get(task.id()), activity.get(task.id()).lastReportAt(),
                        activity.get(task.id()).lastNoticeAt()))
                .toList();
    }

    public Task get(long projectId, long taskId) {
        return tasks.find(projectId, taskId).orElseThrow(TaskService::notFound);
    }

    private Map<Long, ProgressEntry> pendingRequests(long projectId) {
        Map<Long, ProgressEntry> pending = new HashMap<>();
        progress.pendingOfProject(projectId).forEach(entry -> pending.put(entry.taskId(), entry));
        return pending;
    }

    // ---- editing

    @Transactional
    Task create(long projectId, TaskCreate request) {
        lockProject(projectId);
        Task parent = null;
        if (request.parentId() != null) {
            requireNotMilestone(projectId, request.parentId());
            parent = get(projectId, request.parentId());
            requireProgressCanMove(parent, request);
        }
        // A subtask given no dates starts with its parent's, so it never blanks the parent's schedule.
        boolean undated = request.start() == null && request.finish() == null && request.durationDays() == null;
        TaskDates dates = parent != null && undated
                ? TaskDates.settle(parent.start(), request.milestone() ? null : parent.finish(), null, request.milestone())
                : TaskDates.settle(request.start(), request.finish(), request.durationDays(), request.milestone());
        long id = tasks.insert(projectId, request, dates, blankToNull(request.notes()));
        if (parent != null && !parent.isSummary() && !request.milestone()) {
            // The parent's first real subtask takes over its quantity, progress, reports, vendor and engineer.
            tasks.handOver(parent.id(), id);
        }
        placeAt(projectId, id, request.parentId(), request.position());
        tree.refresh(projectId);
        return get(projectId, id);
    }

    @Transactional
    Task update(long projectId, long taskId, TaskUpdate request) {
        lockProject(projectId);
        TaskRepository.Current current = tasks.lockCurrent(projectId, taskId).orElseThrow(TaskService::notFound);
        String notes = blankToNull(request.notes());
        if (current.summary()) {
            if (Boolean.TRUE.equals(request.milestone())) {
                throw ApiException.conflict("A task with sub-tasks cannot be a milestone");
            }
            tasks.updateSummary(taskId, request, notes);
            return get(projectId, taskId);
        }
        boolean milestone = request.milestone() != null ? request.milestone() : current.milestone();
        if (milestone && !current.milestone() && tasks.countProgressUpdates(List.of(taskId)) > 0) {
            throw ApiException.conflict("Vendors have reported progress on this task, so it cannot become a milestone");
        }
        LocalDateTime start = request.start() != null ? request.start() : current.start();
        // A new duration moves the finish; otherwise the finish given (or the current one) is kept.
        LocalDateTime finish = request.finish() != null ? request.finish()
                : request.durationDays() != null ? null : current.finish();
        TaskDates dates = TaskDates.settle(start, finish, request.durationDays(), milestone);
        tasks.updateLeaf(taskId, request, notes, milestone, dates);
        tree.refresh(projectId);
        return get(projectId, taskId);
    }

    /**
     * Deletes the task and everything under it. If vendors already reported progress on any of them this is a
     * 409 unless force is true, which also deletes that history and its attachments.
     */
    @Transactional
    void delete(long projectId, long taskId, boolean force) {
        lockProject(projectId);
        get(projectId, taskId);
        List<Long> subtree = tasks.subtree(taskId);
        long reports = tasks.countProgressUpdates(subtree);
        if (reports > 0 && !force) {
            throw ApiException.conflict("Task has " + reports + " progress updates; use force=true to delete them too");
        }
        tasks.deleteProgressOf(subtree);
        tasks.delete(taskId);
        tree.refresh(projectId);
    }

    /** Puts the task under parentId (null = top level) at position (0-based among the new siblings). */
    @Transactional
    Task move(long projectId, long taskId, MoveRequest request) {
        lockProject(projectId);
        get(projectId, taskId);
        relocate(projectId, taskId, request.parentId(), request.position());
        return get(projectId, taskId);
    }

    /** Makes the task the last child of the task just before it, at the same level. */
    @Transactional
    Task indent(long projectId, long taskId) {
        lockProject(projectId);
        get(projectId, taskId);
        List<Long> siblings = tasks.siblings(projectId, tasks.parentOf(taskId));
        int index = siblings.indexOf(taskId);
        if (index <= 0) {
            throw ApiException.conflict("There is no task above this one to indent it under");
        }
        relocate(projectId, taskId, siblings.get(index - 1), null);
        return get(projectId, taskId);
    }

    /** Makes the task a sibling placed right after its current parent. */
    @Transactional
    Task outdent(long projectId, long taskId) {
        lockProject(projectId);
        get(projectId, taskId);
        Long parent = tasks.parentOf(taskId);
        if (parent == null) {
            throw ApiException.conflict("The task is already at the top level");
        }
        Long grandparent = tasks.parentOf(parent);
        int after = tasks.siblings(projectId, grandparent).indexOf(parent) + 1;
        relocate(projectId, taskId, grandparent, after);
        return get(projectId, taskId);
    }

    private void relocate(long projectId, long taskId, Long parentId, Integer position) {
        if (parentId != null) {
            if (tasks.subtree(taskId).contains(parentId)) {
                throw ApiException.conflict("A task cannot be moved under itself");
            }
            requireCanHaveChildren(projectId, parentId);
        }
        tasks.setParent(taskId, parentId);
        placeAt(projectId, taskId, parentId, position);
        tree.refresh(projectId);
    }

    /** Writes 0..n positions for the parent's children with the task at index (clamped; null = last). */
    private void placeAt(long projectId, long taskId, Long parentId, Integer index) {
        List<Long> order = new ArrayList<>(tasks.siblings(projectId, parentId));
        order.remove(taskId);
        order.add(index == null ? order.size() : Math.min(index, order.size()), taskId);
        for (int i = 0; i < order.size(); i++) {
            tasks.setPosition(order.get(i), i);
        }
    }

    private void requireNotMilestone(long projectId, long parentId) {
        boolean milestone = tasks.isMilestone(projectId, parentId)
                .orElseThrow(() -> ApiException.badRequest("Parent task not found"));
        if (milestone) {
            throw ApiException.conflict("A milestone cannot have sub-tasks");
        }
    }

    /**
     * A task with progress hands it all to its first subtask, so that subtask must take the task's quantity
     * (it is given none of its own) and cannot be a milestone, which holds no work.
     */
    private void requireProgressCanMove(Task parent, TaskCreate request) {
        if (parent.isSummary()) {
            return;
        }
        boolean progressed = parent.doneQty().signum() > 0 || tasks.countProgressUpdates(List.of(parent.id())) > 0;
        if (progressed && request.milestone()) {
            throw ApiException.conflict("This task has progress; add a normal subtask first, which takes it over");
        }
        if (progressed && request.qty() != null && request.qty().signum() > 0) {
            throw ApiException.conflict(
                    "This task has progress, which its first subtask takes over with its quantity; leave Quantity at 0");
        }
    }

    /** Moving a task under another: a milestone has no sub-tasks, and a task with progress reports stays a leaf. */
    private void requireCanHaveChildren(long projectId, long parentId) {
        requireNotMilestone(projectId, parentId);
        if (tasks.countProgressUpdates(List.of(parentId)) > 0) {
            throw ApiException.conflict("This task already has progress updates, so it cannot have sub-tasks");
        }
    }

    /** Sets the task's vendor and engineer; each must be on the project's team. */
    @Transactional
    Task assign(long projectId, long taskId, TaskAssign request) {
        lockProject(projectId);
        Task task = get(projectId, taskId);
        if (task.isMilestone() && (request.vendorId() != null || request.engineerId() != null)) {
            throw ApiException.conflict("A milestone has no vendor or engineer");
        }
        if (task.isSummary()) {
            throw ApiException.conflict("A task with subtasks has no vendor or engineer; assign its subtasks");
        }
        requireMember(projectId, request.vendorId(), "VENDOR", "vendorId must be a vendor on this project's team");
        requireMember(projectId, request.engineerId(), "ENGINEER", "engineerId must be an engineer on this project's team");
        tasks.assign(taskId, request.vendorId(), request.engineerId());
        return get(projectId, taskId);
    }

    private void requireMember(long projectId, Long userId, String role, String message) {
        if (userId != null && !tasks.isTeamMember(projectId, userId, role)) {
            throw ApiException.badRequest(message);
        }
    }

    /** Serializes edits of one project's tree. 404 if the project does not exist. */
    private void lockProject(long projectId) {
        projects.lock(projectId).orElseThrow(() -> ApiException.notFound("Project not found"));
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private static ApiException notFound() {
        return ApiException.notFound("Task not found");
    }
}
