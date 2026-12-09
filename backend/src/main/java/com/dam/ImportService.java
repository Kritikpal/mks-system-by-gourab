package com.dam;

import com.dam.MppReader.MppSchedule;
import com.dam.MppReader.MppTask;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ImportService {

    private final JdbcTemplate db;
    private final MppReader reader;

    ImportService(JdbcTemplate db, MppReader reader) {
        this.db = db;
        this.reader = reader;
    }

    /**
     * Creates the project on first upload, otherwise updates it. The file wins over mobile progress.
     * Tasks missing from the file are kept and marked as removed.
     */
    @Transactional
    public long importFile(String fileName, byte[] bytes) {
        MppSchedule schedule = reader.read(bytes);
        Map<String, Object> project = schedule.project();
        if (project.get("title") == null) {
            project.put("title", fileName);
        }
        // ponytail: one global lock so concurrent uploads cannot create duplicate projects; lock per project if slow.
        db.execute("SELECT pg_advisory_xact_lock(1)");

        long projectId = saveProject(project);
        long importId = db.queryForObject("""
                INSERT INTO schedule_import (project_id, file_name, file_sha256, file_bytes)
                VALUES (?, ?, ?, ?) RETURNING id""", Long.class, projectId, fileName, sha256(bytes), bytes);

        Map<Integer, Long> existing = new HashMap<>();
        db.query("SELECT id, mpp_unique_id FROM task WHERE project_id = ?",
                row -> { existing.put(row.getInt("mpp_unique_id"), row.getLong("id")); }, projectId);

        Map<Integer, Long> ids = new HashMap<>();
        int added = 0;
        int updated = 0;
        int overwritten = 0;
        for (MppTask task : schedule.tasks()) {
            Map<String, Object> columns = task.columns();
            columns.put("last_import_id", importId);
            columns.put("removed_in_import_id", null);
            columns.put("progress_source", "MPP");
            Long id = existing.get(task.uniqueId());
            if (id == null) {
                columns.put("project_id", projectId);
                id = insert("task", columns);
                added++;
            } else {
                overwritten += replacesMobileProgress(id, columns) ? 1 : 0;
                update("task", id, columns);
                updated++;
            }
            db.update("UPDATE task SET progress_updated_at = now() WHERE id = ?", id);
            ids.put(task.uniqueId(), id);
        }
        // Parents are linked after every task has its database ID.
        for (MppTask task : schedule.tasks()) {
            db.update("UPDATE task SET parent_id = ? WHERE id = ?",
                    ids.get(task.parentUniqueId()), ids.get(task.uniqueId()));
        }

        int removed = 0;
        for (Map.Entry<Integer, Long> old : existing.entrySet()) {
            if (!ids.containsKey(old.getKey())) {
                removed += db.update(
                        "UPDATE task SET removed_in_import_id = ? WHERE id = ? AND removed_in_import_id IS NULL",
                        importId, old.getValue());
            }
        }

        db.update("""
                UPDATE schedule_import SET tasks_added = ?, tasks_updated = ?, tasks_removed = ?,
                       progress_overwritten = ? WHERE id = ?""", added, updated, removed, overwritten, importId);
        return importId;
    }

    /** A project is the same one if its GUID matches, or its title when the file has no GUID. */
    private long saveProject(Map<String, Object> project) {
        Object guid = project.get("guid");
        List<Long> found = guid != null
                ? db.queryForList("SELECT id FROM project WHERE guid = ?", Long.class, guid)
                : db.queryForList("SELECT id FROM project WHERE guid IS NULL AND title = ?",
                        Long.class, project.get("title"));
        if (found.isEmpty()) {
            return insert("project", project);
        }
        update("project", found.get(0), project);
        return found.get(0);
    }

    private boolean replacesMobileProgress(long taskId, Map<String, Object> file) {
        return db.queryForObject("""
                SELECT count(*) FROM task WHERE id = ? AND progress_source <> 'MPP'
                  AND (percent_complete IS DISTINCT FROM ?
                    OR actual_start IS DISTINCT FROM ?::timestamp
                    OR actual_finish IS DISTINCT FROM ?::timestamp)""",
                Integer.class, taskId, file.get("percent_complete"),
                file.get("actual_start"), file.get("actual_finish")) > 0;
    }

    // Table and column names come only from code, never from the uploaded file; values are bound parameters.
    private long insert(String table, Map<String, Object> columns) {
        String names = String.join(", ", columns.keySet());
        String marks = columns.keySet().stream().map(ImportService::mark).collect(Collectors.joining(", "));
        return db.queryForObject("INSERT INTO " + table + " (" + names + ") VALUES (" + marks + ") RETURNING id",
                Long.class, columns.values().toArray());
    }

    private void update(String table, long id, Map<String, Object> columns) {
        String sets = columns.keySet().stream().map(c -> c + " = " + mark(c)).collect(Collectors.joining(", "));
        List<Object> values = new ArrayList<>(columns.values());
        values.add(id);
        db.update("UPDATE " + table + " SET " + sets + " WHERE id = ?", values.toArray());
    }

    private static String mark(String column) {
        return column.equals("mpp_raw") || column.equals("work_splits") ? "?::jsonb" : "?";
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
