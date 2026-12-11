package com.dam;

import com.dam.Responses.Attachment;
import com.dam.Responses.ProgressEntry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Progress history and its attachments, shared by the vendor and engineer APIs. */
@Component
class ProgressStore {

    static final int MAX_FILES = 5;
    static final long MAX_FILE_BYTES = 10L * 1024 * 1024;

    private static final String SELECT = """
            SELECT p.id, p.task_id AS "taskId", t.wbs, t.name AS "taskName", pr.title AS "projectTitle", u.name AS "updatedBy", p.status,
                   p.done_qty AS "doneQty",
                   CASE WHEN p.status = 'PENDING' THEN t.done_qty END AS "oldDoneQty", t.qty AS "taskQty",
                   p.percent_complete AS "percentComplete", p.actual_start AS "actualStart",
                   p.actual_finish AS "actualFinish", p.remark, p.recorded_at AS "recordedAt",
                   p.received_at AS "receivedAt", r.name AS "reviewedBy", p.reviewed_at AS "reviewedAt",
                   p.review_remark AS "reviewRemark", p.applied, p.last_reminded_at AS "lastRemindedAt", NULL AS attachments
            FROM progress_update p JOIN task t ON t.id = p.task_id JOIN project pr ON pr.id = t.project_id
                 JOIN app_user u ON u.id = p.user_id LEFT JOIN app_user r ON r.id = p.reviewed_by
            """;

    private final JdbcClient db;

    ProgressStore(JdbcClient db) {
        this.db = db;
    }

    /** Runs SELECT plus the given WHERE/ORDER clause with positional parameters, and attaches the file list. */
    List<ProgressEntry> find(String clause, Object... args) {
        List<ProgressEntry> rows = db.sql(SELECT + clause).params(java.util.Arrays.asList(args))
                .query(ProgressEntry.class).list();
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

    /** Rejects empty, too many or oversized files. At least one attachment is required. */
    static List<MultipartFile> checkFiles(List<MultipartFile> files) {
        List<MultipartFile> given = files == null ? List.of() : files.stream().filter(f -> !f.isEmpty()).toList();
        if (given.isEmpty() || given.size() > MAX_FILES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Attach between 1 and " + MAX_FILES + " files in the 'files' field");
        }
        if (given.stream().anyMatch(f -> f.getSize() > MAX_FILE_BYTES)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Each file must be at most 10 MB");
        }
        return given;
    }

    void saveFiles(long progressId, List<MultipartFile> files) {
        for (MultipartFile file : files) {
            StatementSpec insert = db.sql("""
                    INSERT INTO progress_attachment (progress_update_id, file_name, content_type, size, file_bytes)
                    VALUES (:id, :name, :type, :size, :bytes)""");
            try {
                insert.param("id", progressId).param("name", baseName(file.getOriginalFilename()))
                        .param("type", file.getContentType()).param("size", file.getSize())
                        .param("bytes", file.getBytes()).update();
            } catch (IOException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not read an uploaded file", e);
            }
        }
    }

    /** Callers check access first. Always sent as a download so a stored file is never rendered by the browser. */
    ResponseEntity<byte[]> download(long progressId, long attachmentId) {
        return db.sql("SELECT file_name, file_bytes FROM progress_attachment WHERE id = :id AND progress_update_id = :p")
                .param("id", attachmentId).param("p", progressId)
                .query((rs, i) -> ResponseEntity.ok()
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                                .filename(rs.getString("file_name"), StandardCharsets.UTF_8).build().toString())
                        .body(rs.getBytes("file_bytes")))
                .optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Attachment not found"));
    }

    private static String baseName(String path) {
        String name = path == null ? "" : path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
        return name.isBlank() ? "attachment" : name;
    }
}
