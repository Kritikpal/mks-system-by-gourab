package com.dam.project;

import com.dam.project.Team.EngineerFigures;
import com.dam.project.Team.VendorFigures;
import com.dam.task.TaskRepository;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Which vendors and engineers are mapped to which project (the user_project table). */
@Repository
class AssignmentRepository {

    private final JdbcClient db;

    AssignmentRepository(JdbcClient db) {
        this.db = db;
    }

    List<Member> members(long projectId, String role) {
        return db.sql("""
                        SELECT u.id, u.name, u.email, u.phone, u.is_active AS active
                        FROM user_project up JOIN app_user u ON u.id = up.user_id
                        WHERE up.project_id = :id AND u.role = :role ORDER BY u.name, u.id""")
                .param("id", projectId).param("role", role).query(Member.class).list();
    }

    /**
     * The project's engineers with their figures. Pending requests wait with the project's engineer: the lead, or the
     * first by name when no lead is set. Decisions count for the last 30 days.
     */
    List<EngineerFigures> engineers(long projectId) {
        return db.sql("""
                        SELECT e.id, e.name, e.email, e.phone, e.active,
                               CASE WHEN e.rank = 1 THEN w.pending ELSE 0 END AS pending,
                               CASE WHEN e.rank = 1 THEN w.oldest END AS "oldestPendingAt",
                               d.decided, d.median AS "medianDaysToDecide"
                        FROM (SELECT u.id, u.name, u.email, u.phone, u.is_active AS active,
                                     row_number() OVER (ORDER BY up.is_lead DESC, u.name, u.id) AS rank
                              FROM user_project up JOIN app_user u ON u.id = up.user_id
                              WHERE up.project_id = :id AND u.role = 'ENGINEER') e
                             CROSS JOIN LATERAL (
                                 SELECT count(*) AS pending, min(p.received_at) AS oldest
                                 FROM progress_update p JOIN task t ON t.id = p.task_id
                                 WHERE t.project_id = :id AND p.status = 'PENDING') w
                             CROSS JOIN LATERAL (
                                 SELECT count(*) AS decided,
                                        round((percentile_cont(0.5) WITHIN GROUP (ORDER BY
                                            extract(epoch FROM p.reviewed_at - p.received_at)) / 86400)::numeric, 1)
                                            AS median
                                 FROM progress_update p JOIN task t ON t.id = p.task_id
                                 WHERE t.project_id = :id AND p.reviewed_by = e.id
                                   AND p.reviewed_at > now() - INTERVAL '30 days') d
                        ORDER BY e.rank""")
                .param("id", projectId).query(EngineerFigures.class).list();
    }

    /** The project's vendors with their figures. A report is on time when received by the task's planned finish. */
    List<VendorFigures> vendors(long projectId, LocalDate today, int delayAfterDays) {
        return db.sql("""
                        SELECT u.id, u.name, u.email, u.phone, u.is_active AS active, w.tasks, w.delayed, r.pending,
                               r.on_time AS "onTimePercent", r.last AS "lastReportAt"
                        FROM user_project up JOIN app_user u ON u.id = up.user_id
                             CROSS JOIN LATERAL (
                                 SELECT count(*) AS tasks, count(*) FILTER (WHERE %s) AS delayed
                                 FROM task t WHERE t.project_id = :id AND t.assignee_id = u.id AND NOT t.is_summary) w
                             CROSS JOIN LATERAL (
                                 SELECT count(*) FILTER (WHERE p.status = 'PENDING') AS pending, max(p.received_at) AS last,
                                        round(100 * avg(CASE WHEN (p.received_at AT TIME ZONE 'Asia/Kolkata')::date
                                                                  <= p.due_date::date THEN 1 ELSE 0 END)
                                            FILTER (WHERE p.due_date IS NOT NULL
                                                      AND p.received_at > now() - INTERVAL '30 days'))::int AS on_time
                                 FROM progress_update p JOIN task t ON t.id = p.task_id
                                 WHERE t.project_id = :id AND p.user_id = u.id) r
                        WHERE up.project_id = :id AND u.role = 'VENDOR' ORDER BY u.name, u.id"""
                        .formatted(TaskRepository.IS_DELAYED))
                .param("id", projectId).param("today", today).param("after", delayAfterDays)
                .query(VendorFigures.class).list();
    }

    /** Unassigns the vendors and engineers that are not in the list. */
    void removeFieldUsersExcept(long projectId, List<Long> keep) {
        db.sql("""
                DELETE FROM user_project WHERE project_id = :id AND NOT (user_id = ANY (:keep))
                  AND user_id IN (SELECT id FROM app_user WHERE role IN ('VENDOR', 'ENGINEER'))""")
                .param("id", projectId).param("keep", keep.toArray(Long[]::new)).update();
    }

    /** Does nothing when the user is already on the project, so the lead engineer stays the lead. */
    void assign(long userId, long projectId) {
        db.sql("INSERT INTO user_project (user_id, project_id) VALUES (:user, :id) ON CONFLICT DO NOTHING")
                .param("user", userId).param("id", projectId).update();
    }
}
