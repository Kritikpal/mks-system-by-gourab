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
    record Current(boolean summary, LocalDateTime start, LocalDateTime finish) {}

    record Activity(long taskId, OffsetDateTime lastReportAt, OffsetDateTime lastNoticeAt) {}

    /** Selects every {@link Task} component from task t; append WHERE and ORDER BY (t.seq is the outline order). */
    private static final String SELECT = """
            SELECT t.id, t.parent_id AS "parentId", pt.name AS "parentName", t.wbs, t.outline_level AS "outlineLevel", t.name, t.notes,
                   t.is_summary AS "isSummary", t.status, t.priority,
                   t.assignee_id AS "assigneeId", a.name AS "assigneeName",
                   t.engineer_id AS "engineerId", e.name AS "engineerName", t.start, t.finish,
                   t.duration_days AS "durationDays", t.qty, t.unit, t.done_qty AS "doneQty",
                   t.percent_complete AS "percentComplete",
                   t.actual_start AS "actualStart", t.actual_finish AS "actualFinish",
                   t.notify_count AS "notifyCount", t.predecessor_id AS "predecessorId"
            FROM task t LEFT JOIN app_user a ON a.id = t.assignee_id LEFT JOIN app_user e ON e.id = t.engineer_id
                 LEFT JOIN task pt ON pt.id = t.parent_id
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

    /** The project's tasks assigned to this engineer, in outline order. */
    public List<Task> forEngineer(long projectId, long engineerId) {
        return db.sql(SELECT + " WHERE t.project_id = :project AND t.engineer_id = :engineer ORDER BY t.seq")
                .param("project", projectId).param("engineer", engineerId).query(Task.class).list();
    }

    /** The project's tasks assigned to this vendor, in outline order. */
    public List<Task> forVendor(long projectId, long vendorId) {
        return db.sql(SELECT + " WHERE t.project_id = :project AND t.assignee_id = :vendor ORDER BY t.seq")
                .param("project", projectId).param("vendor", vendorId).query(Task.class).list();
    }

    public Optional<Task> find(long projectId, long taskId) {
        return db.sql(SELECT + " WHERE t.project_id = :project AND t.id = :task")
                .param("project", projectId).param("task", taskId).query(Task.class).optional();
    }

    /**
     * Tasks whose name contains the text, or whose WBS number is the text. A null projectId searches every project;
     * an empty text matches every task of the project. leafOnly drops summary tasks; excludeId drops one task.
     */
    List<TaskMatch> search(String text, Long projectId, boolean leafOnly, Long excludeId, int limit) {
        return db.sql("""
                        SELECT t.id, t.wbs, t.name, p.id AS "projectId", p.title AS "projectTitle"
                        FROM task t JOIN project p ON p.id = t.project_id
                        WHERE (position(lower(:text) IN lower(t.name)) > 0 OR t.wbs = :text)
                          AND (CAST(:project AS bigint) IS NULL OR t.project_id = CAST(:project AS bigint))
                          AND (NOT CAST(:leafOnly AS boolean) OR NOT t.is_summary)
                          AND (CAST(:exclude AS bigint) IS NULL OR t.id <> CAST(:exclude AS bigint))
                        ORDER BY p.title, t.seq LIMIT :limit""")
                .param("text", text).param("project", projectId).param("leafOnly", leafOnly)
                .param("exclude", excludeId).param("limit", limit).query(TaskMatch.class).list();
    }

    /**
     * Leaf tasks of any project. A blank filter is not checked: q matches the task name or the WBS, vendor and engineer
     * match part of their names, and the dates must overlap the range (inclusive). Earliest first, at most limit.
     */
    public List<PersonTask> forTasks(String q, String vendor, String engineer, Long project, String status,
            LocalDate from, LocalDate to, int limit) {
        return db.sql("""
                        SELECT t.id, t.project_id AS "projectId", p.title AS "projectTitle", t.wbs, t.name, v.name AS "vendorName", e.name AS "engineerName",
                               t.start, t.finish, t.status, t.percent_complete AS "percentComplete",
                               TRIM(CONCAT(CASE WHEN t.qty = trunc(t.qty) THEN trunc(t.qty)::bigint::text
                                                ELSE t.qty::text END, ' ', t.unit)) AS "totalQty"
                        FROM task t JOIN project p ON p.id = t.project_id
                             LEFT JOIN app_user v ON v.id = t.assignee_id LEFT JOIN app_user e ON e.id = t.engineer_id
                        WHERE NOT t.is_summary
                          AND (NOT CAST(:useQ AS boolean) OR t.name ILIKE :qPattern OR t.wbs = :q)
                          AND (NOT CAST(:useVendor AS boolean) OR v.name ILIKE :vendorPattern)
                          AND (NOT CAST(:useEngineer AS boolean) OR e.name ILIKE :engineerPattern)
                          AND (CAST(:project AS bigint) IS NULL OR t.project_id = :project)
                          AND (CAST(:status AS text) IS NULL OR t.status = :status)
                          AND t.start < :rangeEnd AND t.finish >= :rangeStart
                        ORDER BY t.start, p.title, t.seq LIMIT :limit""")
                .param("useQ", !q.isEmpty()).param("q", q).param("qPattern", "%" + q + "%")
                .param("useVendor", !vendor.isEmpty()).param("vendorPattern", "%" + vendor + "%")
                .param("useEngineer", !engineer.isEmpty()).param("engineerPattern", "%" + engineer + "%")
                .param("project", project).param("status", status)
                .param("rangeStart", from.atStartOfDay())
                .param("rangeEnd", to.plusDays(1).atStartOfDay())
                .param("limit", limit)
                .query(PersonTask.class).list();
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

    /** The task's predecessor, then its predecessor's, and so on: used to find a loop before a link is made. */
    List<Long> predecessorChain(long taskId) {
        return db.sql("""
                        WITH RECURSIVE chain AS (
                            SELECT id, predecessor_id FROM task WHERE id = :id
                            UNION ALL
                            SELECT t.id, t.predecessor_id FROM task t JOIN chain c ON t.id = c.predecessor_id)
                        SELECT id FROM chain""")
                .param("id", taskId).query(Long.class).list();
    }

    /** The tasks that name this one as their predecessor, in outline order. */
    List<Task> dependents(long taskId) {
        return db.sql(SELECT + " WHERE t.predecessor_id = :task ORDER BY t.seq")
                .param("task", taskId).query(Task.class).list();
    }

    Optional<Current> lockCurrent(long projectId, long taskId) {
        return db.sql("""
                        SELECT is_summary, start, finish FROM task
                        WHERE id = :task AND project_id = :project FOR UPDATE""")
                .param("task", taskId).param("project", projectId)
                .query((r, i) -> new Current(r.getBoolean(1), r.getObject(2, LocalDateTime.class),
                        r.getObject(3, LocalDateTime.class)))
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

    long countProgressUpdates(Collection<Long> taskIds) {
        return db.sql("SELECT count(*) FROM progress_update WHERE task_id IN (:ids)").param("ids", taskIds)
                .query(Long.class).single();
    }

    // ---- writing

    /** The first active team member with the role, in the Team list's order (name, then id); null if none. */
    private static final String FIRST_ON_TEAM = """
            (SELECT u.id FROM user_project up JOIN app_user u ON u.id = up.user_id
             WHERE up.project_id = :project AND u.role = '%s' AND u.is_active ORDER BY u.name, u.id LIMIT 1)""";

    /** A new task starts assigned to the team's first vendor and first engineer. */
    long insert(long projectId, TaskCreate request, TaskDates dates, String notes) {
        return db.sql("""
                        INSERT INTO task (project_id, parent_id, name, notes, start, finish,
                                          duration_days, qty, unit, priority, status, assignee_id, engineer_id,
                                          predecessor_id)
                        VALUES (:project, :parent, :name, :notes, :start, :finish, :days, :qty, :unit,
                                COALESCE(:priority, 'NORMAL'), COALESCE(:status, 'NOT_STARTED'), %s, %s,
                                :predecessor)
                        RETURNING id""".formatted(FIRST_ON_TEAM.formatted("VENDOR"), FIRST_ON_TEAM.formatted("ENGINEER")))
                .param("predecessor", request.predecessorId())
                .param("project", projectId).param("parent", request.parentId()).param("name", request.name().trim())
                .param("notes", notes)
                .param("start", dates.start()).param("finish", dates.finish()).param("days", dates.days())
                .param("qty", request.qty() == null ? BigDecimal.ZERO : request.qty())
                .param("unit", request.unit() == null ? "" : request.unit().trim())
                .param("priority", request.priority()).param("status", request.status())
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

    void updateLeaf(long taskId, TaskUpdate request, String notes, TaskDates dates) {
        db.sql("""
                        UPDATE task SET name = :name, notes = :notes, start = :start,
                               finish = :finish, duration_days = COALESCE(:days, duration_days),
                               qty = :qty, unit = :unit, done_qty = LEAST(done_qty, :qty),
                               priority = COALESCE(:priority, priority), status = COALESCE(:status, status),
                               predecessor_id = :predecessor,
                               actual_start = :actualStart, actual_finish = :actualFinish
                        WHERE id = :task""")
                .param("predecessor", request.predecessorId())
                .param("actualStart", request.actualStart()).param("actualFinish", request.actualFinish())
                .param("name", request.name().trim()).param("notes", notes)
                .param("start", dates.start()).param("finish", dates.finish()).param("days", dates.days())
                .param("qty", request.qty()).param("unit", request.unit().trim())
                .param("priority", request.priority()).param("status", request.status())
                .param("task", taskId).update();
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
        return db.sql("SELECT id, parent_id, position, start, finish FROM task WHERE project_id = :id")
                .param("id", projectId)
                .query((r, i) -> new TaskTree.Node(r.getLong("id"), r.getObject("parent_id", Long.class),
                        r.getInt("position"), r.getObject("start", LocalDateTime.class),
                        r.getObject("finish", LocalDateTime.class)))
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
     * is the average of its leaves. Days are not used, so progress is about quantity, not time.
     */
    void recalculatePercents(long projectId) {
        db.sql("""
                UPDATE task SET percent_complete =
                    CASE WHEN qty > 0 THEN LEAST(100, ROUND(done_qty * 100 / qty, 2))
                         WHEN status = 'COMPLETED' THEN 100 ELSE 0 END
                WHERE project_id = :id AND NOT is_summary""").param("id", projectId).update();
        // Each leaf is linked to all of its ancestors, then every summary averages its leaves by duration.
        db.sql("""
                WITH RECURSIVE up AS (
                    SELECT id AS leaf, parent_id AS anc FROM task
                    WHERE project_id = :id AND NOT is_summary
                    UNION ALL
                    SELECT up.leaf, t.parent_id FROM up JOIN task t ON t.id = up.anc WHERE up.anc IS NOT NULL
                ), rolled AS (
                    SELECT up.anc AS id, ROUND(AVG(l.percent_complete), 2) AS pct
                    FROM up JOIN task l ON l.id = up.leaf
                    WHERE up.anc IS NOT NULL GROUP BY up.anc
                )
                UPDATE task s SET percent_complete = rolled.pct FROM rolled
                WHERE s.id = rolled.id AND s.is_summary""").param("id", projectId).update();
    }

    /**
     * Status follows progress: a summary entirely, a leaf only when it has a quantity to measure. A leaf
     * without one and BLOCKED leaves keep the status an admin gave them until 100%.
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
