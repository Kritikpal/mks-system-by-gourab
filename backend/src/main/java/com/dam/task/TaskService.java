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

    /**
     * Leaf tasks matching the filters whose dates overlap the range. Blank text filters and a null project or
     * status are not checked; status is one of NOT_STARTED, IN_PROGRESS, COMPLETED, BLOCKED.
     */
    public List<PersonTask> forTasks(String q, String vendor, String engineer, Long project, String status,
            LocalDate from, LocalDate to, int limit) {
        return tasks.forTasks(q.trim(), vendor.trim(), engineer.trim(), project, status, from, to, limit);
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
            requireParent(projectId, request.parentId());
            parent = get(projectId, request.parentId());
            requireProgressCanMove(parent, request);
            requireNoPredecessor(parent);
        }
        // A subtask given no dates starts with its parent's, so it never blanks the parent's schedule.
        boolean undated = request.start() == null && request.finish() == null && request.durationDays() == null;
        TaskDates dates = parent != null && undated
                ? TaskDates.settle(parent.start(), parent.finish(), null)
                : TaskDates.settle(request.start(), request.finish(), request.durationDays());
        requirePredecessor(projectId, null, request.predecessorId(), dates.start());
        long id = tasks.insert(projectId, request, dates, blankToNull(request.notes()));
        if (parent != null && !parent.isSummary()) {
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
            if (request.predecessorId() != null) {
                throw ApiException.badRequest("A task with subtasks cannot have a predecessor");
            }
            tasks.updateSummary(taskId, request, notes);
            return get(projectId, taskId);
        }
        LocalDateTime start = request.start() != null ? request.start() : current.start();
        // A new duration moves the finish; otherwise the finish given (or the current one) is kept.
        LocalDateTime finish = request.finish() != null ? request.finish()
                : request.durationDays() != null ? null : current.finish();
        TaskDates dates = TaskDates.settle(start, finish, request.durationDays());
        if (request.actualStart() != null && request.actualFinish() != null
                && request.actualFinish().isBefore(request.actualStart())) {
            throw ApiException.badRequest("The actual finish is before the actual start");
        }
        requirePredecessor(projectId, taskId, request.predecessorId(), dates.start());
        requireDependentsStillFit(taskId, current.finish(), dates.finish());
        tasks.updateLeaf(taskId, request, notes, dates);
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

    private void requireParent(long projectId, long parentId) {
        if (tasks.find(projectId, parentId).isEmpty()) {
            throw ApiException.badRequest("Parent task not found");
        }
    }

    /**
     * A task with progress hands it all to its first subtask, so that subtask must take the task's quantity
     * (it is given none of its own).
     */
    private void requireProgressCanMove(Task parent, TaskCreate request) {
        if (parent.isSummary()) {
            return;
        }
        boolean progressed = parent.doneQty().signum() > 0 || tasks.countProgressUpdates(List.of(parent.id())) > 0;
        if (progressed && request.qty() != null && request.qty().signum() > 0) {
            throw ApiException.conflict(
                    "This task has progress, which its first subtask takes over with its quantity; leave Quantity at 0");
        }
    }

    /** Moving a task under another: a task with progress reports stays a leaf. */
    private void requireCanHaveChildren(long projectId, long parentId) {
        requireParent(projectId, parentId);
        if (tasks.countProgressUpdates(List.of(parentId)) > 0) {
            throw ApiException.conflict("This task already has progress updates, so it cannot have sub-tasks");
        }
        requireNoPredecessor(get(projectId, parentId));
    }

    /** A task with subtasks has its dates rolled up, so it cannot keep a predecessor. */
    private static void requireNoPredecessor(Task parent) {
        if (parent.predecessorId() != null) {
            throw ApiException.conflict("Remove the predecessor of \"" + parent.name() + "\" before giving it subtasks");
        }
    }

    /**
     * The predecessor must be a leaf of this project, must not make a loop, and the task may not start before it
     * finishes. taskId is null for a task that does not exist yet; start may be null when the task is undated.
     */
    private void requirePredecessor(long projectId, Long taskId, Long predecessorId, LocalDateTime start) {
        if (predecessorId == null) {
            return;
        }
        Task predecessor = tasks.find(projectId, predecessorId)
                .orElseThrow(() -> ApiException.badRequest("Predecessor task not found in this project"));
        if (predecessor.isSummary()) {
            throw ApiException.badRequest("A task with subtasks cannot be a predecessor");
        }
        if (taskId != null && tasks.predecessorChain(predecessorId).contains(taskId)) {
            throw ApiException.conflict("That predecessor depends on this task, so the link would form a loop");
        }
        if (start != null && predecessor.finish() != null
                && start.toLocalDate().isBefore(predecessor.finish().toLocalDate())) {
            throw ApiException.badRequest("The start cannot be before the predecessor finishes on "
                    + predecessor.finish().toLocalDate());
        }
    }

    /**
     * Moving a task's finish later must not put a dependent task's start before it. Finishing earlier is always fine.
     */
    private void requireDependentsStillFit(long taskId, LocalDateTime currentFinish, LocalDateTime newFinish) {
        if (newFinish == null || (currentFinish != null
                && !newFinish.toLocalDate().isAfter(currentFinish.toLocalDate()))) {
            return;
        }
        List<String> blocked = tasks.dependents(taskId).stream()
                .filter(dependent -> dependent.start() != null
                        && dependent.start().toLocalDate().isBefore(newFinish.toLocalDate()))
                .map(Task::name)
                .toList();
        if (!blocked.isEmpty()) {
            throw ApiException.conflict("Finishing on " + newFinish.toLocalDate() + " would start " + String.join(", ", blocked)
                    + " before this task finishes");
        }
    }

    /** Sets the task's vendor and engineer; each must be on the project's team. */
    @Transactional
    Task assign(long projectId, long taskId, TaskAssign request) {
        lockProject(projectId);
        Task task = get(projectId, taskId);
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
