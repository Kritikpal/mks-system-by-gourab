package com.dam.task;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import com.dam.common.IndiaTime;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Every SQL statement about the task table: reading tasks, writing them, and the derived columns of the tree. */
@Repository
public class TaskRepository {

    /** The typed-in part of a leaf or summary, read under a row lock before an edit. */
    record Current(boolean summary, boolean milestone, LocalDateTime start, LocalDateTime finish) {}

    record Activity(long taskId, OffsetDateTime lastReportAt, OffsetDateTime lastNoticeAt) {}

    /** Selects every {@link Task} component from task t; append WHERE and ORDER BY (t.seq is the outline order). */
    private static final String SELECT = """
            SELECT t.id, t.parent_id AS "parentId", t.wbs, t.outline_level AS "outlineLevel", t.name, t.notes,
                   t.is_summary AS "isSummary", t.is_milestone AS "isMilestone", t.status, t.priority,
                   t.assignee_id AS "assigneeId", a.name AS "assigneeName",
                   t.engineer_id AS "engineerId", e.name AS "engineerName", t.start, t.finish,
                   t.duration_days AS "durationDays", t.qty, t.unit, t.done_qty AS "doneQty",
                   t.percent_complete AS "percentComplete",
                   t.actual_start AS "actualStart", t.actual_finish AS "actualFinish",
                   t.notify_count AS "notifyCount"
            FROM task t LEFT JOIN app_user a ON a.id = t.assignee_id LEFT JOIN app_user e ON e.id = t.engineer_id
            """;

    /** The condition of {@link Task#isDelayed} on task t, with the parameters today and after. */
    public static final String IS_DELAYED = """
            NOT t.is_summary AND t.finish::date + :after <= :today
            AND t.status <> 'COMPLETED' AND t.percent_complete < 100""";

    private final JdbcClient db;

    TaskRepository(JdbcClient db) {
        this.db = db;
    }

    // ---- reading

    /** The project's tasks in outline order. */
    public List<Task> forProject(long projectId) {
        return db.sql(SELECT + " WHERE t.project_id = :id ORDER BY t.seq").param("id", projectId)
                .query(Task.class).list();
    }

    public Optional<Task> find(long projectId, long taskId) {
        return db.sql(SELECT + " WHERE t.project_id = :project AND t.id = :task")
                .param("project", projectId).param("task", taskId).query(Task.class).optional();
    }

    /** Tasks of every project whose name contains the text, or whose WBS number is the text. */
    List<TaskMatch> search(String text, int limit) {
        return db.sql("""
                        SELECT t.id, t.wbs, t.name, p.id AS "projectId", p.title AS "projectTitle"
                        FROM task t JOIN project p ON p.id = t.project_id
                        WHERE position(lower(:text) IN lower(t.name)) > 0 OR t.wbs = :text
                        ORDER BY p.title, t.seq LIMIT :limit""")
                .param("text", text).param("limit", limit).query(TaskMatch.class).list();
    }

    /** The tasks that are late by the delay rule, oldest first. */
    public List<Task> delayed(long projectId, LocalDate today, int afterDays) {
        return db.sql(SELECT + " WHERE t.project_id = :id AND " + IS_DELAYED + " ORDER BY t.finish ASC, t.seq ASC")
                .param("id", projectId).param("today", today).param("after", afterDays).query(Task.class).list();
    }

    /** When each task of the project was last reported on, and last alerted about being late. */
    List<Activity> activity(long projectId) {
        return db.sql("""
                        SELECT t.id AS "taskId",
                               (SELECT max(u.received_at) FROM progress_update u WHERE u.task_id = t.id) AS "lastReportAt",
                               (SELECT max(n.sent_at) FROM task_notification n
                                WHERE n.task_id = t.id AND n.kind = 'DELAY' AND n.recipient_count > 0) AS "lastNoticeAt"
                        FROM task t WHERE t.project_id = :id""")
                .param("id", projectId).query(Activity.class).list();
    }

    public List<Task> findAll(long projectId, Collection<Long> ids) {
        return db.sql(SELECT + " WHERE t.project_id = :id AND t.id IN (:ids)")
                .param("id", projectId).param("ids", ids).query(Task.class).list();
    }

    Optional<Current> lockCurrent(long projectId, long taskId) {
        return db.sql("""
                        SELECT is_summary, is_milestone, start, finish FROM task
                        WHERE id = :task AND project_id = :project FOR UPDATE""")
                .param("task", taskId).param("project", projectId)
                .query((r, i) -> new Current(r.getBoolean(1), r.getBoolean(2), r.getObject(3, LocalDateTime.class),
                        r.getObject(4, LocalDateTime.class)))
                .optional();
    }

    List<Long> siblings(long projectId, Long parentId) {
        return db.sql("""
                        SELECT id FROM task WHERE project_id = :project AND parent_id IS NOT DISTINCT FROM :parent
                        ORDER BY position, id""")
                .param("project", projectId).param("parent", parentId).query(Long.class).list();
    }

    Long parentOf(long taskId) {
        return db.sql("SELECT parent_id FROM task WHERE id = :id").param("id", taskId).query(Long.class)
                .optional().orElse(null);
    }

    /** The task and everything under it. */
    List<Long> subtree(long taskId) {
        return db.sql("""
                        WITH RECURSIVE sub AS (
                            SELECT id FROM task WHERE id = :id
                            UNION ALL
                            SELECT t.id FROM task t JOIN sub ON t.parent_id = sub.id)
                        SELECT id FROM sub""")
                .param("id", taskId).query(Long.class).list();
    }

    /** Empty when the parent is not a task of the project. */
    Optional<Boolean> isMilestone(long projectId, long taskId) {
        return db.sql("SELECT is_milestone FROM task WHERE id = :id AND project_id = :project")
                .param("id", taskId).param("project", projectId).query(Boolean.class).optional();
    }

    long countProgressUpdates(Collection<Long> taskIds) {
        return db.sql("SELECT count(*) FROM progress_update WHERE task_id IN (:ids)").param("ids", taskIds)
                .query(Long.class).single();
    }

    // ---- writing

    /** The first active team member with the role, in the Team list's order (name, then id); null if none. */
    private static final String FIRST_ON_TEAM = """
            (SELECT u.id FROM user_project up JOIN app_user u ON u.id = up.user_id
             WHERE up.project_id = :project AND u.role = '%s' AND u.is_active ORDER BY u.name, u.id LIMIT 1)""";

    /** A new task (not a milestone) starts assigned to the team's first vendor and first engineer. */
    long insert(long projectId, TaskCreate request, TaskDates dates, String notes) {
        return db.sql("""
                        INSERT INTO task (project_id, parent_id, name, notes, is_milestone, start, finish,
                                          duration_days, qty, unit, priority, status, actual_finish, assignee_id,
                                          engineer_id)
                        VALUES (:project, :parent, :name, :notes, :milestone, :start, :finish, :days,
                                CASE WHEN :milestone THEN 0 ELSE :qty END, CASE WHEN :milestone THEN '' ELSE :unit END,
                                COALESCE(:priority, 'NORMAL'), COALESCE(:status, 'NOT_STARTED'),
                                CASE WHEN :milestone AND :status = 'COMPLETED' THEN :now END,
                                CASE WHEN :milestone THEN NULL ELSE %s END,
                                CASE WHEN :milestone THEN NULL ELSE %s END)
                        RETURNING id""".formatted(FIRST_ON_TEAM.formatted("VENDOR"), FIRST_ON_TEAM.formatted("ENGINEER")))
                .param("project", projectId).param("parent", request.parentId()).param("name", request.name().trim())
                .param("notes", notes).param("milestone", request.milestone())
                .param("start", dates.start()).param("finish", dates.finish()).param("days", dates.days())
                .param("qty", request.qty() == null ? BigDecimal.ZERO : request.qty())
                .param("unit", request.unit() == null ? "" : request.unit().trim())
                .param("priority", request.priority()).param("status", request.status())
                .param("now", IndiaTime.now())
                .query(Long.class).single();
    }

    /**
     * Moves a task's quantity, progress, progress reports, vendor and engineer to its new first subtask. A subtask
     * given its own quantity keeps it; the service allows that only when the task has no progress to move.
     */
    void handOver(long parentId, long childId) {
        db.sql("""
                UPDATE task c SET qty = CASE WHEN c.qty = 0 THEN p.qty ELSE c.qty END,
                       unit = CASE WHEN c.qty = 0 THEN p.unit ELSE c.unit END,
                       done_qty = p.done_qty, actual_start = p.actual_start, actual_finish = p.actual_finish,
                       progress_source = p.progress_source, progress_updated_at = p.progress_updated_at,
                       status = CASE WHEN c.qty = 0 AND p.status <> 'NOT_STARTED' THEN p.status ELSE c.status END,
                       assignee_id = COALESCE(p.assignee_id, c.assignee_id),
                       engineer_id = COALESCE(p.engineer_id, c.engineer_id)
                FROM task p WHERE c.id = :child AND p.id = :parent""")
                .param("child", childId).param("parent", parentId).update();
        db.sql("UPDATE progress_update SET task_id = :child WHERE task_id = :parent")
                .param("child", childId).param("parent", parentId).update();
        db.sql("UPDATE task SET qty = 0, unit = '', done_qty = 0 WHERE id = :parent").param("parent", parentId).update();
    }

    void updateSummary(long taskId, TaskUpdate request, String notes) {
        db.sql("""
                UPDATE task SET name = :name, notes = :notes, priority = COALESCE(:priority, priority)
                WHERE id = :task""")
                .param("name", request.name().trim()).param("notes", notes).param("priority", request.priority())
                .param("task", taskId).update();
    }

    void updateLeaf(long taskId, TaskUpdate request, String notes, boolean milestone, TaskDates dates) {
        db.sql("""
                        UPDATE task SET name = :name, notes = :notes, is_milestone = :milestone, start = :start,
                               finish = :finish, duration_days = COALESCE(:days, duration_days),
                               qty = CASE WHEN :milestone THEN 0 ELSE :qty END,
                               unit = CASE WHEN :milestone THEN '' ELSE :unit END,
                               done_qty = CASE WHEN :milestone THEN 0 ELSE LEAST(done_qty, :qty) END,
                               assignee_id = CASE WHEN :milestone THEN NULL ELSE assignee_id END,
                               engineer_id = CASE WHEN :milestone THEN NULL ELSE engineer_id END,
                               -- On a milestone actual_finish is the day it was reached; kept if it already was.
                               actual_finish = CASE
                                   WHEN NOT :milestone THEN CASE WHEN is_milestone THEN NULL ELSE actual_finish END
                                   WHEN COALESCE(:status, status) <> 'COMPLETED' THEN NULL
                                   WHEN is_milestone AND actual_finish IS NOT NULL THEN actual_finish
                                   ELSE :now END,
                               priority = COALESCE(:priority, priority), status = COALESCE(:status, status)
                        WHERE id = :task""")
                .param("name", request.name().trim()).param("notes", notes).param("milestone", milestone)
                .param("start", dates.start()).param("finish", dates.finish()).param("days", dates.days())
                .param("qty", request.qty()).param("unit", request.unit().trim())
                .param("priority", request.priority()).param("status", request.status())
                .param("now", IndiaTime.now()).param("task", taskId).update();
    }

    void assign(long taskId, Long vendorId, Long engineerId) {
        db.sql("UPDATE task SET assignee_id = :vendor, engineer_id = :engineer WHERE id = :task")
                .param("vendor", vendorId).param("engineer", engineerId).param("task", taskId).update();
    }

    /** Whether the user has this role and is on the project's team. */
    boolean isTeamMember(long projectId, long userId, String role) {
        return db.sql("""
                        SELECT count(*) FROM user_project up JOIN app_user u ON u.id = up.user_id
                        WHERE up.project_id = :project AND up.user_id = :user AND u.role = :role""")
                .param("project", projectId).param("user", userId).param("role", role).query(Long.class).single() > 0;
    }

    void setParent(long taskId, Long parentId) {
        db.sql("UPDATE task SET parent_id = :parent WHERE id = :task").param("parent", parentId)
                .param("task", taskId).update();
    }

    void setPosition(long taskId, int position) {
        db.sql("UPDATE task SET position = :pos WHERE id = :id").param("pos", position).param("id", taskId).update();
    }

    /** Removes the progress history of the tasks, attachments first. */
    void deleteProgressOf(Collection<Long> taskIds) {
        db.sql("""
                DELETE FROM progress_attachment WHERE progress_update_id IN
                    (SELECT id FROM progress_update WHERE task_id IN (:ids))""").param("ids", taskIds).update();
        db.sql("DELETE FROM progress_update WHERE task_id IN (:ids)").param("ids", taskIds).update();
    }

    /** Children go with it (ON DELETE CASCADE). */
    void delete(long taskId) {
        db.sql("DELETE FROM task WHERE id = :task").param("task", taskId).update();
    }

    public void incrementNotifyCount(Collection<Long> taskIds) {
        db.sql("UPDATE task SET notify_count = notify_count + 1 WHERE id IN (:ids)").param("ids", taskIds).update();
    }

    // ---- the derived columns of the tree

    List<TaskTree.Node> nodes(long projectId) {
        return db.sql("SELECT id, parent_id, position, start, finish, is_milestone FROM task WHERE project_id = :id")
                .param("id", projectId)
                .query((r, i) -> new TaskTree.Node(r.getLong("id"), r.getObject("parent_id", Long.class),
                        r.getInt("position"), r.getObject("start", LocalDateTime.class),
                        r.getObject("finish", LocalDateTime.class), r.getBoolean("is_milestone")))
                .list();
    }

    void saveLeafLayout(TaskTree.Layout l) {
        db.sql("UPDATE task SET seq = :seq, wbs = :wbs, outline_level = :level, is_summary = false WHERE id = :id")
                .param("seq", l.seq()).param("wbs", l.wbs()).param("level", l.level()).param("id", l.id()).update();
    }

    void saveSummaryLayout(TaskTree.Layout l) {
        db.sql("""
                UPDATE task SET seq = :seq, wbs = :wbs, outline_level = :level, is_summary = true, start = :start,
                       finish = :finish, duration_days = :days, assignee_id = NULL, engineer_id = NULL
                WHERE id = :id""")
                .param("seq", l.seq()).param("wbs", l.wbs()).param("level", l.level()).param("start", l.start())
                .param("finish", l.finish()).param("days", l.durationDays()).param("id", l.id()).update();
    }

    void updateProjectFinish(long projectId) {
        db.sql("UPDATE project SET finish_date = (SELECT max(finish) FROM task WHERE project_id = :id) WHERE id = :id")
                .param("id", projectId).update();
    }

    // ---- progress and status roll-up

    /**
     * Percent complete: a leaf is done / qty, or 100 once an admin completes a leaf that has no quantity; a summary
     * is its leaves weighted by duration.
     */
    void recalculatePercents(long projectId) {
        db.sql("""
                UPDATE task SET percent_complete =
                    CASE WHEN qty > 0 THEN LEAST(100, ROUND(done_qty * 100 / qty, 2))
                         WHEN status = 'COMPLETED' THEN 100 ELSE 0 END
                WHERE project_id = :id AND NOT is_summary""").param("id", projectId).update();
        // Each leaf is linked to all of its ancestors, then every summary averages its leaves by duration.
        // Milestones weigh nothing: they mark a date, not work. A summary holding only milestones shows how many are reached.
        db.sql("""
                WITH RECURSIVE up AS (
                    SELECT id AS leaf, parent_id AS anc FROM task
                    WHERE project_id = :id AND NOT is_summary
                    UNION ALL
                    SELECT up.leaf, t.parent_id FROM up JOIN task t ON t.id = up.anc WHERE up.anc IS NOT NULL
                ), rolled AS (
                    SELECT up.anc AS id,
                           COALESCE(ROUND(SUM(l.percent_complete * w.weight) / NULLIF(SUM(w.weight), 0), 2),
                                    ROUND(AVG(l.percent_complete), 2)) AS pct
                    FROM up JOIN task l ON l.id = up.leaf
                         CROSS JOIN LATERAL (SELECT CASE WHEN l.is_milestone THEN 0
                                                    ELSE GREATEST(COALESCE(l.duration_days, 0), 1) END AS weight) w
                    WHERE up.anc IS NOT NULL GROUP BY up.anc
                )
                UPDATE task s SET percent_complete = rolled.pct FROM rolled
                WHERE s.id = rolled.id AND s.is_summary""").param("id", projectId).update();
    }

    /**
     * Status follows progress: a summary entirely, a leaf only when it has a quantity to measure. A leaf
     * without one (e.g. a milestone) and BLOCKED leaves keep the status an admin gave them until 100%.
     */
    void recalculateStatuses(long projectId) {
        db.sql("""
                UPDATE task SET status = CASE
                    WHEN is_summary THEN CASE WHEN percent_complete >= 100 THEN 'COMPLETED'
                                              WHEN percent_complete > 0 THEN 'IN_PROGRESS' ELSE 'NOT_STARTED' END
                    WHEN qty > 0 AND percent_complete >= 100 THEN 'COMPLETED'
                    WHEN qty > 0 AND percent_complete > 0 AND status IN ('NOT_STARTED', 'COMPLETED') THEN 'IN_PROGRESS'
                    ELSE status END
                WHERE project_id = :id""").param("id", projectId).update();
    }
}
