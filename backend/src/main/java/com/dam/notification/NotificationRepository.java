package com.dam.notification;

import com.dam.notification.EmailNotifier.DelayedTaskInfo;
import com.dam.notification.EmailNotifier.Recipient;
import com.dam.notification.EmailNotifier.Report;
import com.dam.settings.Settings;
import com.dam.task.TaskRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** What the emails are built from, and the history of the alerts and reminders already sent. */
@Repository
public class NotificationRepository {

    /** One alert or reminder that was sent about a task. vendorName is who the task was assigned to at that time. */
    public record TaskNotification(long id, String kind, String sentBy, int recipientCount, String note,
            OffsetDateTime sentAt, boolean automatic, String vendorName) {}

    /** A late task whose automatic alert is due today. vendorId is null when no vendor is assigned. */
    record DueTask(long id, long projectId, Long vendorId) {}

    private final JdbcClient db;

    NotificationRepository(JdbcClient db) {
        this.db = db;
    }

    List<Recipient> engineerRecipients(long projectId) {
        return recipients(projectId, "= 'ENGINEER'");
    }

    /** The engineers who review this update: the task's engineer, or every project engineer if it has none. */
    List<Recipient> reviewerRecipients(long progressUpdateId) {
        return db.sql("""
                SELECT DISTINCT a.name, a.email FROM progress_update p JOIN task t ON t.id = p.task_id
                JOIN user_project up ON up.project_id = t.project_id JOIN app_user a ON a.id = up.user_id
                WHERE p.id = :id AND a.role = 'ENGINEER' AND (t.engineer_id IS NULL OR t.engineer_id = a.id)
                  AND a.is_active AND a.email IS NOT NULL
                ORDER BY a.email""")
                .param("id", progressUpdateId).query((r, i) -> new Recipient(r.getString(1), r.getString(2))).list();
    }

    List<Recipient> projectMemberRecipients(long projectId) {
        return recipients(projectId, "IN ('VENDOR', 'ENGINEER')");
    }

    private List<Recipient> recipients(long projectId, String roleCondition) {
        return db.sql("""
                SELECT DISTINCT a.name, a.email FROM app_user a JOIN user_project up ON up.user_id = a.id
                WHERE up.project_id = :id AND a.role %s AND a.is_active AND a.email IS NOT NULL
                ORDER BY a.email""".formatted(roleCondition))
                .param("id", projectId).query((r, i) -> new Recipient(r.getString(1), r.getString(2))).list();
    }

    /** One member of the project, if active and with an email. */
    Optional<Recipient> memberRecipient(long projectId, long userId) {
        return db.sql("""
                SELECT a.name, a.email FROM app_user a JOIN user_project up ON up.user_id = a.id
                WHERE up.project_id = :id AND a.id = :user AND a.is_active AND a.email IS NOT NULL""")
                .param("id", projectId).param("user", userId)
                .query((r, i) -> new Recipient(r.getString(1), r.getString(2))).optional();
    }

    List<Recipient> adminRecipients() {
        return db.sql("SELECT name, email FROM app_user WHERE role = 'ADMIN' AND is_active AND email IS NOT NULL ORDER BY email")
                .query((r, i) -> new Recipient(r.getString(1), r.getString(2))).list();
    }

    /**
     * Late tasks to announce today: fewer automatic alerts than the limit, and the last one long enough ago. Only
     * alerts about the current finish date count. Projects on hold or completed are left alone.
     */
    List<DueTask> dueForAlert(Settings rules, LocalDate today) {
        return db.sql("""
                SELECT t.id, t.project_id AS "projectId", v.id AS "vendorId"
                FROM task t JOIN project p ON p.id = t.project_id
                     LEFT JOIN app_user v ON v.id = t.assignee_id AND v.role = 'VENDOR'
                     CROSS JOIN LATERAL (
                         SELECT count(*) AS sent, max(n.sent_at AT TIME ZONE 'Asia/Kolkata')::date AS last
                         FROM task_notification n
                         WHERE n.task_id = t.id AND n.automatic AND n.task_finish = t.finish) n
                WHERE p.status NOT IN ('ON_HOLD', 'COMPLETED') AND n.sent < :max
                  AND (n.last IS NULL OR n.last + :repeat <= :today)
                  AND\s""" + TaskRepository.IS_DELAYED + " ORDER BY t.project_id, t.seq")
                .param("max", rules.maxAlertsPerTask()).param("repeat", rules.repeatEveryDays())
                .param("today", today).param("after", rules.delayAfterDays()).query(DueTask.class).list();
    }

    Optional<Report> report(long progressUpdateId) {
        return db.sql("""
                SELECT p.id, t.project_id, pr.title, u.name, t.wbs, t.name, t.qty, t.unit, p.done_qty,
                       p.percent_complete, p.remark, p.recorded_at
                FROM progress_update p JOIN task t ON t.id = p.task_id JOIN project pr ON pr.id = t.project_id
                     JOIN app_user u ON u.id = p.user_id
                WHERE p.id = :id""")
                .param("id", progressUpdateId)
                .query((r, i) -> new Report(r.getLong(1), r.getLong(2), r.getString(3), r.getString(4),
                        r.getString(5), r.getString(6), r.getBigDecimal(7), r.getString(8), r.getBigDecimal(9),
                        r.getBigDecimal(10), r.getString(11), r.getObject(12, OffsetDateTime.class)))
                .optional();
    }

    List<String> vendorEmails(long progressUpdateId) {
        return db.sql("""
                SELECT u.email FROM progress_update p JOIN app_user u ON u.id = p.user_id
                WHERE p.id = :id AND u.email IS NOT NULL""").param("id", progressUpdateId)
                .query(String.class).list();
    }

    /** The engineer's remark on a decision; null when there is none. */
    String reviewRemark(long progressUpdateId) {
        return db.sql("SELECT review_remark FROM progress_update WHERE id = :id").param("id", progressUpdateId)
                .query((r, i) -> r.getString(1)).list().get(0); // a NULL remark is a null element, which single() rejects
    }

    /** How many reminders were already sent about the task of this progress update. */
    int notifyCountOf(long progressUpdateId) {
        return db.sql("SELECT t.notify_count FROM progress_update p JOIN task t ON t.id = p.task_id WHERE p.id = :id")
                .param("id", progressUpdateId).query(Integer.class).optional().orElse(0);
    }

    List<EmailNotifier.DelayedTaskInfo> delayedTasks(long projectId, Collection<Long> taskIds) {
        return db.sql("""
                SELECT t.id, pr.title, t.wbs, t.name, t.finish, t.percent_complete
                FROM task t JOIN project pr ON pr.id = t.project_id
                WHERE t.project_id = :project AND t.id IN (:ids) ORDER BY t.finish ASC, t.seq ASC""")
                .param("project", projectId).param("ids", taskIds)
                .query((r, i) -> new DelayedTaskInfo(r.getLong(1), r.getString(2), r.getString(3), r.getString(4),
                        r.getObject(5, LocalDateTime.class), r.getBigDecimal(6)))
                .list();
    }

    // ---- history of what was sent

    public void record(long taskId, String kind, String sentBy, int recipientCount, String note) {
        insert(taskId, kind, sentBy, recipientCount, note, false);
    }

    void recordAutomatic(long taskId, String sentBy, int recipientCount) {
        insert(taskId, "DELAY", sentBy, recipientCount, null, true);
    }

    /** Keeps the task's vendor and finish date of this moment, since both can change later. */
    private void insert(long taskId, String kind, String sentBy, int recipientCount, String note, boolean automatic) {
        db.sql("""
                INSERT INTO task_notification (task_id, kind, sent_by, recipient_count, note, automatic, vendor_id,
                                               task_finish)
                SELECT t.id, :kind, :by, :sent, :note, :automatic, v.id, t.finish
                FROM task t LEFT JOIN app_user v ON v.id = t.assignee_id AND v.role = 'VENDOR' WHERE t.id = :task""")
                .param("task", taskId).param("kind", kind).param("by", sentBy).param("sent", recipientCount)
                .param("note", note).param("automatic", automatic).update();
    }

    public List<TaskNotification> history(long taskId) {
        return db.sql("""
                SELECT n.id, n.kind, n.sent_by AS "sentBy", n.recipient_count AS "recipientCount", n.note,
                       n.sent_at AS "sentAt", n.automatic, v.name AS "vendorName"
                FROM task_notification n LEFT JOIN app_user v ON v.id = n.vendor_id
                WHERE n.task_id = :task
                ORDER BY n.sent_at DESC, n.id DESC""")
                .param("task", taskId).query(TaskNotification.class).list();
    }
}
