package com.dam.report;

import com.dam.task.TaskRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Figures across projects for the Reports pages. A null project means all; a null date leaves that end open. */
@Repository
public class ReportRepository {

    /** A late task with its project and vendor; delayDays counts from the planned finish. */
    record DelayedRow(long projectId, String projectTitle, long taskId, String wbs, String name, String vendor,
            LocalDateTime finish, int percent, long delayDays) {}

    /**
     * One vendor over the period: tasks running in it, how many of those are late now, the reports received in it,
     * how many were rejected, and the share received by their due date (null when none had one).
     */
    public record VendorRow(long id, String name, long tasks, long delayed, long sent, long rejected, Integer onTimePercent) {}

    /** Tasks started by the end of the period. A late task stays in however recent the period's start. */
    private static final String STARTED_FILTER = """
            (CAST(:project AS bigint) IS NULL OR t.project_id = :project)
            AND (CAST(:to AS date) IS NULL OR t.start IS NULL OR t.start::date <= CAST(:to AS date))""";

    /** Tasks whose schedule touches the period. */
    private static final String TASK_FILTER = STARTED_FILTER + """

            AND (CAST(:from AS date) IS NULL OR t.finish IS NULL OR t.finish::date >= CAST(:from AS date))""";

    private final JdbcClient db;

    ReportRepository(JdbcClient db) {
        this.db = db;
    }

    List<DelayedRow> delayed(Long project, LocalDate from, LocalDate to, LocalDate today, int after) {
        return db.sql("""
                        SELECT p.id AS "projectId", p.title AS "projectTitle", t.id AS "taskId", t.wbs, t.name,
                               u.name AS vendor, t.finish, round(t.percent_complete)::int AS percent,
                               (CAST(:today AS date) - t.finish::date) AS "delayDays"
                        FROM task t JOIN project p ON p.id = t.project_id LEFT JOIN app_user u ON u.id = t.assignee_id
                        WHERE %s AND %s
                        ORDER BY "delayDays" DESC, p.title, t.seq""".formatted(TaskRepository.IS_DELAYED, STARTED_FILTER))
                .param("project", project).param("from", from).param("to", to)
                .param("today", today).param("after", after).query(DelayedRow.class).list();
    }

    public List<VendorRow> vendors(Long project, LocalDate from, LocalDate to, LocalDate today, int after) {
        return db.sql("""
                        SELECT u.id, u.name, w.tasks, w.delayed, r.sent, r.rejected, r.on_time AS "onTimePercent"
                        FROM app_user u
                             CROSS JOIN LATERAL (
                                 SELECT count(*) AS tasks, count(*) FILTER (WHERE %s) AS delayed
                                 FROM task t WHERE t.assignee_id = u.id AND NOT t.is_summary AND %s) w
                             CROSS JOIN LATERAL (
                                 SELECT count(*) AS sent, count(*) FILTER (WHERE p.status = 'REJECTED') AS rejected,
                                        round(100 * avg(CASE WHEN (p.received_at AT TIME ZONE 'Asia/Kolkata')::date
                                                                  <= p.due_date::date THEN 1 ELSE 0 END)
                                            FILTER (WHERE p.due_date IS NOT NULL))::int AS on_time
                                 FROM progress_update p JOIN task t ON t.id = p.task_id
                                 WHERE p.user_id = u.id
                                   AND (CAST(:project AS bigint) IS NULL OR t.project_id = :project)
                                   AND (CAST(:from AS date) IS NULL
                                        OR (p.received_at AT TIME ZONE 'Asia/Kolkata')::date >= CAST(:from AS date))
                                   AND (CAST(:to AS date) IS NULL
                                        OR (p.received_at AT TIME ZONE 'Asia/Kolkata')::date <= CAST(:to AS date))) r
                        WHERE u.role = 'VENDOR' AND w.tasks > 0
                        ORDER BY r.on_time ASC NULLS LAST, u.name, u.id""".formatted(TaskRepository.IS_DELAYED, TASK_FILTER))
                .param("project", project).param("from", from).param("to", to)
                .param("today", today).param("after", after).query(VendorRow.class).list();
    }
}
