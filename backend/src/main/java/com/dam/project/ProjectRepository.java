package com.dam.project;

import com.dam.task.TaskRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Every SQL statement about the project table. */
@Repository
public class ProjectRepository {

    /**
     * Selects a {@link ProjectSummary}; append WHERE and ORDER BY. Progress and plan are averages over the tasks that
     * are work (no summaries). Progress is the plain average of the task percentages (quantity based), not weighted by days.
     * A task's plan runs evenly from its start to its finish; without both dates nothing is planned to date.
     */
    private static final String SUMMARY = """
            SELECT p.id, p.title, p.status, p.start_date AS "startDate", p.finish_date AS "finishDate",
                   p.agreement_no AS "agreementNo",
                   p.agreement_amount_cr AS "agreementAmountCr", p.executed_amount_cr AS "executedAmountCr",
                   s.tasks AS "taskCount", s.delayed AS "delayedCount", COALESCE(s.actual, 0) AS percent,
                   COALESCE(s.planned, 0) AS "plannedPercent", s.quantity AS "quantityPercent",
                   (SELECT count(*) FROM progress_update u JOIN task t ON t.id = u.task_id
                    WHERE t.project_id = p.id AND u.status = 'PENDING') AS "pendingCount",
                   (SELECT count(*) FROM user_project up JOIN app_user a ON a.id = up.user_id
                    WHERE up.project_id = p.id AND a.role IN ('VENDOR', 'ENGINEER')) AS "memberCount",
                   (SELECT a.name FROM user_project up JOIN app_user a ON a.id = up.user_id
                    WHERE up.project_id = p.id AND a.role = 'ENGINEER'
                    ORDER BY up.is_lead DESC, a.name, a.id LIMIT 1) AS "engineerName"
            FROM project p CROSS JOIN LATERAL (
                SELECT count(*) AS tasks, count(*) FILTER (WHERE %s) AS delayed,
                       ROUND(AVG(t.percent_complete) FILTER (WHERE NOT t.is_summary))::int AS actual,
                       ROUND(SUM(w.weight * w.planned) / SUM(w.weight))::int AS planned,
                       ROUND(AVG(t.percent_complete) FILTER (WHERE NOT t.is_summary AND t.qty > 0))::int AS quantity
                FROM task t CROSS JOIN LATERAL (
                    SELECT CASE WHEN NOT t.is_summary
                                THEN GREATEST(COALESCE(t.duration_days, 0), 1) END AS weight,
                           CASE WHEN t.finish >= t.start
                                THEN LEAST(100, GREATEST(0, 100.0 * (CAST(:today AS date) - t.start::date)
                                     / (t.finish::date - t.start::date + 1))) ELSE 0 END AS planned) w
                WHERE t.project_id = p.id) s
            """.formatted(TaskRepository.IS_DELAYED);

    private final JdbcClient db;

    ProjectRepository(JdbcClient db) {
        this.db = db;
    }

    long insert(ProjectRequest request) {
        return db.sql("""
                        INSERT INTO project (title, start_date, status, agreement_no,
                                             agreement_amount_cr, executed_amount_cr)
                        VALUES (:t, :s, COALESCE(:st, 'PLANNING'), :agreement, :agreed, :executed)
                        RETURNING id""")
                .param("t", request.title().trim()).param("s", request.startDate()).param("st", request.status())
                .param("agreement", blankToNull(request.agreementNo()))
                .param("agreed", request.agreementAmountCr()).param("executed", request.executedAmountCr())
                .query(Long.class).single();
    }

    /** delayAfterDays is the setting that decides when a task counts as delayed. */
    List<ProjectSummary> list(LocalDate today, int delayAfterDays) {
        return db.sql(SUMMARY + " ORDER BY p.id").param("today", today).param("after", delayAfterDays)
                .query(ProjectSummary.class).list();
    }

    Optional<ProjectSummary> find(long id, LocalDate today, int delayAfterDays) {
        return db.sql(SUMMARY + " WHERE p.id = :id").param("id", id).param("today", today)
                .param("after", delayAfterDays).query(ProjectSummary.class).optional();
    }

    /** The projects a vendor or engineer is mapped to. */
    public List<Project> forUser(long userId) {
        return db.sql("""
                        SELECT p.id, p.title, p.status, p.start_date AS "startDate", p.finish_date AS "finishDate"
                        FROM project p JOIN user_project up ON up.project_id = p.id
                        WHERE up.user_id = :user ORDER BY p.id""")
                .param("user", userId).query(Project.class).list();
    }

    boolean update(long id, ProjectRequest request) {
        return db.sql("""
                        UPDATE project SET title = :t, start_date = :s, status = COALESCE(:st, status),
                               agreement_no = :agreement,
                               agreement_amount_cr = :agreed, executed_amount_cr = :executed
                        WHERE id = :id""")
                .param("t", request.title().trim()).param("s", request.startDate()).param("st", request.status())
                .param("agreement", blankToNull(request.agreementNo()))
                .param("agreed", request.agreementAmountCr()).param("executed", request.executedAmountCr())
                .param("id", id).update() > 0;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** Serializes edits of one project's tree; empty if the project does not exist. */
    public Optional<Long> lock(long id) {
        return db.sql("SELECT id FROM project WHERE id = :id FOR UPDATE").param("id", id).query(Long.class).optional();
    }

    public String titleOf(long id) {
        return db.sql("SELECT title FROM project WHERE id = :id").param("id", id).query(String.class).single();
    }

    long countProgressUpdates(long id) {
        return db.sql("""
                        SELECT count(*) FROM progress_update p JOIN task t ON t.id = p.task_id
                        WHERE t.project_id = :id""").param("id", id).query(Long.class).single();
    }

    /** Removes the project with its tasks, progress history, attachments and assignments. */
    void deleteWithEverything(long id) {
        for (String sql : List.of(
                "DELETE FROM progress_attachment WHERE progress_update_id IN (SELECT p.id FROM progress_update p"
                        + " JOIN task t ON t.id = p.task_id WHERE t.project_id = :id)",
                "DELETE FROM progress_update WHERE task_id IN (SELECT id FROM task WHERE project_id = :id)",
                "DELETE FROM task WHERE project_id = :id",
                "DELETE FROM user_project WHERE project_id = :id",
                "DELETE FROM project WHERE id = :id")) {
            db.sql(sql).param("id", id).update();
        }
    }
}
