package com.dam.progress;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.web.multipart.MultipartFile;

/** Every SQL statement about progress updates and their attachments. */
@Repository
public class ProgressRepository {

    /** What a vendor needs to know about one of their tasks before reporting on it. */
    record ReportableTask(boolean summary, BigDecimal qty, BigDecimal doneQty, LocalDateTime actualStart,
            LocalDateTime actualFinish) {}

    /** A pending update read under a lock, ready to be decided. */
    record PendingUpdate(long taskId, String status, BigDecimal doneQty, LocalDateTime start, LocalDateTime finish) {}

    /** The task an update is about, read under a lock. */
    record LockedTask(boolean summary, long projectId, LocalDateTime actualStart, LocalDateTime actualFinish,
            BigDecimal qty, BigDecimal doneQty) {}

    private static final String SELECT = """
            SELECT p.id, p.task_id AS "taskId", t.project_id AS "projectId", t.wbs, t.name AS "taskName", pr.title AS "projectTitle", u.name AS "updatedBy", p.status,
                   p.done_qty AS "doneQty",
                   CASE WHEN p.status = 'PENDING' THEN t.done_qty END AS "oldDoneQty", t.qty AS "taskQty",
                   p.percent_complete AS "percentComplete", p.actual_start AS "actualStart",
                   p.actual_finish AS "actualFinish", p.remark, p.recorded_at AS "recordedAt",
                   p.received_at AS "receivedAt", r.name AS "reviewedBy", p.reviewed_at AS "reviewedAt",
                   p.review_remark AS "reviewRemark", p.applied, p.last_reminded_at AS "lastRemindedAt",
                   p.approved_qty AS "approvedQty", NULL AS attachments
            FROM progress_update p JOIN task t ON t.id = p.task_id JOIN project pr ON pr.id = t.project_id
                 JOIN app_user u ON u.id = p.user_id LEFT JOIN app_user r ON r.id = p.reviewed_by
            """;

    private static final int LIMIT = 200;

    private final JdbcClient db;

    ProgressRepository(JdbcClient db) {
        this.db = db;
    }

    // ---- reading entries

    public Optional<ProgressEntry> findById(long id) {
        return find("WHERE p.id = ?", id).stream().findFirst();
    }

    public List<ProgressEntry> forTask(long taskId) {
        return find("WHERE p.task_id = ? ORDER BY p.recorded_at DESC, p.id DESC", taskId);
    }

    /** The requests still waiting for an engineer, oldest first. */
    public List<ProgressEntry> pendingOfProject(long projectId) {
        return find("WHERE t.project_id = ? AND p.status = 'PENDING' ORDER BY p.received_at, p.id", projectId);
    }

    /** Newest first, at most 200, across all projects. */
    public List<ProgressEntry> search(String status, Long projectId) {
        return find("""
                WHERE (?::text IS NULL OR p.status = ?) AND (?::bigint IS NULL OR t.project_id = ?)
                ORDER BY p.received_at DESC, p.id DESC LIMIT %d""".formatted(LIMIT), status, status, projectId, projectId);
    }

    /**
     * Newest first, at most 200: the updates the engineer reviews. That is tasks assigned to them, plus tasks with no
     * engineer, on projects mapped to them.
     */
    List<ProgressEntry> searchForUser(long userId, String status, Long projectId) {
        return find("""
                WHERE t.project_id IN (SELECT project_id FROM user_project WHERE user_id = ?)
                  AND (t.engineer_id IS NULL OR t.engineer_id = ?)
                  AND (?::text IS NULL OR p.status = ?) AND (?::bigint IS NULL OR t.project_id = ?)
                ORDER BY p.received_at DESC, p.id DESC LIMIT %d""".formatted(LIMIT),
                userId, userId, status, status, projectId, projectId);
    }

    /** Runs SELECT plus the given WHERE/ORDER clause with positional parameters, and attaches the file list. */
    private List<ProgressEntry> find(String clause, Object... args) {
        List<ProgressEntry> rows = db.sql(SELECT + clause).params(Arrays.asList(args)).query(ProgressEntry.class).list();
        if (rows.isEmpty()) {
            return rows;
        }
        Map<Long, List<Attachment>> files = new HashMap<>();
        db.sql("""
                        SELECT id, progress_update_id AS "progressUpdateId", file_name AS "fileName",
                               content_type AS "contentType", size
                        FROM progress_attachment WHERE progress_update_id IN (:ids) ORDER BY id""")
                .param("ids", rows.stream().map(ProgressEntry::id).toList())
                .query((rs, i) -> Map.entry(rs.getLong("progressUpdateId"), new Attachment(rs.getLong("id"),
                        rs.getString("fileName"), rs.getString("contentType"), rs.getLong("size"))))
                .list()
                .forEach(e -> files.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue()));
        return rows.stream().map(r -> r.withAttachments(files.getOrDefault(r.id(), List.of()))).toList();
    }

    /** True if the update belongs to a task in a project mapped to the user. */
    boolean visibleTo(long progressId, long userId) {
        return !db.sql("""
                        SELECT 1 FROM progress_update p JOIN task t ON t.id = p.task_id
                        JOIN user_project up ON up.project_id = t.project_id
                        WHERE p.id = :id AND up.user_id = :user""")
                .param("id", progressId).param("user", userId).query().listOfRows().isEmpty();
    }

    // ---- attachments

    void saveFiles(long progressId, List<MultipartFile> files) throws IOException {
        for (MultipartFile file : files) {
            db.sql("""
                    INSERT INTO progress_attachment (progress_update_id, file_name, content_type, size, file_bytes)
                    VALUES (:id, :name, :type, :size, :bytes)""")
                    .param("id", progressId).param("name", baseName(file.getOriginalFilename()))
                    .param("type", file.getContentType()).param("size", file.getSize())
                    .param("bytes", file.getBytes()).update();
        }
    }

    public Optional<StoredFile> file(long progressId, long attachmentId) {
        return db.sql("SELECT file_name, file_bytes FROM progress_attachment WHERE id = :id AND progress_update_id = :p")
                .param("id", attachmentId).param("p", progressId)
                .query((rs, i) -> new StoredFile(rs.getString("file_name"), rs.getBytes("file_bytes")))
                .optional();
    }

    private static String baseName(String path) {
        String name = path == null ? "" : path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
        return name.isBlank() ? "attachment" : name;
    }

    // ---- a vendor reporting

    /** A task assigned to the vendor, on a project the vendor is still mapped to. */
    Optional<ReportableTask> findMyTask(long taskId, long userId) {
        return db.sql("""
                        SELECT t.is_summary, t.qty, t.done_qty, t.actual_start, t.actual_finish
                        FROM task t JOIN user_project up ON up.project_id = t.project_id
                        WHERE t.id = :task AND up.user_id = :user AND t.assignee_id = :user""")
                .param("task", taskId).param("user", userId)
                .query((row, i) -> new ReportableTask(row.getBoolean(1), row.getBigDecimal(2), row.getBigDecimal(3),
                        row.getObject(4, LocalDateTime.class), row.getObject(5, LocalDateTime.class)))
                .optional();
    }

    boolean isMyProject(long userId, long projectId) {
        return db.sql("SELECT count(*) FROM user_project WHERE user_id = :user AND project_id = :project")
                .param("user", userId).param("project", projectId).query(Long.class).single() > 0;
    }

    /** Locks the task row so two simultaneous reports cannot both pass the pending check. */
    void lockTask(long taskId) {
        db.sql("SELECT id FROM task WHERE id = :id FOR UPDATE").param("id", taskId).query(Long.class).single();
    }

    boolean hasPending(long taskId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM progress_update WHERE task_id = :id AND status = 'PENDING')")
                .param("id", taskId).query(Boolean.class).single();
    }

    long insert(long userId, long taskId, BigDecimal doneQty, BigDecimal percent, LocalDateTime actualStart,
            LocalDateTime actualFinish, String remark, OffsetDateTime recordedAt) {
        return db.sql("""
                INSERT INTO progress_update
                    (user_id, task_id, done_qty, percent_complete, actual_start, actual_finish, remark, recorded_at,
                     due_date)
                VALUES (:user, :task, :done, :pct, :start, :finish, :remark, :at,
                        (SELECT finish FROM task WHERE id = :task)) RETURNING id""")
                .param("user", userId).param("task", taskId).param("done", doneQty).param("pct", percent)
                .param("start", actualStart).param("finish", actualFinish).param("remark", remark).param("at", recordedAt)
                .query(Long.class).single();
    }

    // ---- an engineer deciding

    /**
     * Locks the update so two engineers cannot decide it twice. Empty unless the user reviews the task: its engineer,
     * or any engineer of the project when the task has none.
     */
    Optional<PendingUpdate> lockUpdateOf(long id, long userId) {
        return db.sql("""
                        SELECT p.task_id, p.status, p.done_qty, p.actual_start, p.actual_finish
                        FROM progress_update p JOIN task t ON t.id = p.task_id
                        JOIN user_project up ON up.project_id = t.project_id
                        WHERE p.id = :id AND up.user_id = :user
                          AND (t.engineer_id IS NULL OR t.engineer_id = :user) FOR UPDATE OF p""")
                .param("id", id).param("user", userId)
                .query((row, i) -> new PendingUpdate(row.getLong(1), row.getString(2), row.getBigDecimal(3),
                        row.getObject(4, LocalDateTime.class), row.getObject(5, LocalDateTime.class)))
                .optional();
    }

    LockedTask lockTaskOf(long taskId) {
        return db.sql("SELECT is_summary, project_id, actual_start, actual_finish, qty, done_qty FROM task WHERE id = :id FOR UPDATE")
                .param("id", taskId)
                .query((row, i) -> new LockedTask(row.getBoolean(1), row.getLong(2), row.getObject(3, LocalDateTime.class),
                        row.getObject(4, LocalDateTime.class), row.getBigDecimal(5), row.getBigDecimal(6)))
                .single();
    }

    void review(long id, long reviewerId, String status, String remark, boolean applied, BigDecimal approvedQty) {
        db.sql("""
                UPDATE progress_update SET status = :status, reviewed_by = :by, reviewed_at = now(),
                       review_remark = :remark, applied = :applied, approved_qty = :approved WHERE id = :id""")
                .param("status", status).param("by", reviewerId).param("remark", remark).param("applied", applied)
                .param("approved", approvedQty).param("id", id).update();
    }

    /**
     * Records the part of a report that was not approved as its own REJECTED row, so the history shows it. It is
     * copied from the report (same vendor, task, dates and due date) and is never applied to the task.
     */
    void insertRejectedRemainder(long reportId, long reviewerId, BigDecimal doneQty, BigDecimal percent, String remark) {
        db.sql("""
                INSERT INTO progress_update
                    (user_id, task_id, done_qty, percent_complete, actual_start, actual_finish, remark, recorded_at,
                     due_date, status, reviewed_by, reviewed_at, review_remark, applied, approved_qty)
                SELECT user_id, task_id, :done, :pct, actual_start, actual_finish, remark, recorded_at, due_date,
                       'REJECTED', :by, now(), :remark, false, 0
                FROM progress_update WHERE id = :id""")
                .param("done", doneQty).param("pct", percent).param("by", reviewerId).param("remark", remark)
                .param("id", reportId).update();
    }

    /**
     * Adds the approved quantity to the task. The actual start is set once, by the first approved update that has one.
     * The actual finish is set only when this approval brings the task to its full quantity (100%), using the finish
     * date sent with that update. Until then the finish date stays in the progress log only.
     * The planned start and finish never change.
     */
    void applyToTask(long taskId, BigDecimal doneQty, LocalDateTime actualStart, LocalDateTime actualFinish) {
        db.sql("""
                UPDATE task SET done_qty = done_qty + :done,
                       actual_start = COALESCE(actual_start, :start),
                       actual_finish = CASE WHEN done_qty + :done >= qty THEN COALESCE(:finish, actual_finish)
                                            ELSE actual_finish END,
                       progress_source = 'MOBILE', progress_updated_at = now()
                WHERE id = :id""")
                .param("done", doneQty).param("start", actualStart).param("finish", actualFinish).param("id", taskId).update();
    }

    // ---- an admin reminding

    Optional<String> lockStatusOf(long id) {
        return db.sql("SELECT status FROM progress_update WHERE id = :id FOR UPDATE").param("id", id)
                .query(String.class).optional();
    }

    long taskIdOf(long id) {
        return db.sql("SELECT task_id FROM progress_update WHERE id = :id").param("id", id).query(Long.class).single();
    }

    OffsetDateTime markReminded(long id) {
        return db.sql("UPDATE progress_update SET last_reminded_at = now() WHERE id = :id RETURNING last_reminded_at")
                .param("id", id).query(OffsetDateTime.class).single();
    }
}
