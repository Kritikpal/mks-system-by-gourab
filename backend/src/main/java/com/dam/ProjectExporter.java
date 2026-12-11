package com.dam;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.mpxj.Duration;
import org.mpxj.ProjectFile;
import org.mpxj.Task;
import org.mpxj.TaskField;
import org.mpxj.TimeUnit;
import org.mpxj.writer.FileFormat;
import org.mpxj.writer.UniversalProjectWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Builds a Microsoft Project file from the current database state (including progress reported by vendors).
 * MPXJ cannot write the binary .mpp format, so the output is MS Project XML (MSPDI), which MS Project opens
 * directly and can "Save As" .mpp.
 */
@Component
public class ProjectExporter {

    private record Row(long id, Long parentId, String wbs, String name, String notes, int outlineLevel,
            boolean milestone, LocalDateTime start, LocalDateTime finish, BigDecimal durationDays,
            BigDecimal percentComplete, BigDecimal qty, String unit, BigDecimal doneQty) {}

    /**
     * MS Project recalculates % Complete from dates and durations, so the progress we hold is also written to a
     * custom Number1 column that MS Project never recomputes. Number slot 1 is TaskField.NUMBER1.
     */
    private static final int REPORTED_PERCENT_SLOT = 1;
    private static final String REPORTED_PERCENT_ALIAS = "Reported % Complete";
    // Same names the import looks for, so an exported file can be imported again.
    private static final String QTY_ALIAS = "QTY";
    private static final String UNIT_ALIAS = "Unit";
    private static final String DONE_QTY_ALIAS = "Done QTY";

    private final JdbcTemplate db;

    ProjectExporter(JdbcTemplate db) {
        this.db = db;
    }

    /** Returns the file bytes, or null when the project does not exist. */
    byte[] export(long projectId) throws IOException {
        List<String> titles = db.queryForList("SELECT title FROM project WHERE id = ?", String.class, projectId);
        if (titles.isEmpty()) {
            return null;
        }
        ProjectFile file = new ProjectFile();
        file.addDefaultBaseCalendar();
        file.getProjectProperties().setProjectTitle(titles.get(0));
        file.getCustomFields().getOrCreate(TaskField.NUMBER1).setAlias(REPORTED_PERCENT_ALIAS);
        file.getCustomFields().getOrCreate(TaskField.NUMBER2).setAlias(QTY_ALIAS);
        file.getCustomFields().getOrCreate(TaskField.TEXT1).setAlias(UNIT_ALIAS);
        file.getCustomFields().getOrCreate(TaskField.NUMBER6).setAlias(DONE_QTY_ALIAS);
        file.getProjectProperties().setStatusDate(LocalDateTime.now()); // progress is "as of" the export

        // Parents come before children: ordering by mpp_id follows the outline order of the source schedule.
        List<Row> rows = db.query("""
                SELECT id, parent_id, wbs, name, notes, outline_level, is_milestone, start, finish, duration_days,
                       percent_complete, qty, unit, done_qty
                FROM task WHERE project_id = ? AND removed_in_import_id IS NULL ORDER BY mpp_id""",
                (r, i) -> new Row(r.getLong("id"), r.getObject("parent_id", Long.class), r.getString("wbs"),
                        r.getString("name"), r.getString("notes"), r.getInt("outline_level"),
                        r.getBoolean("is_milestone"), time(r.getTimestamp("start")), time(r.getTimestamp("finish")),
                        r.getBigDecimal("duration_days"), r.getBigDecimal("percent_complete"), r.getBigDecimal("qty"),
                        r.getString("unit"), r.getBigDecimal("done_qty")),
                projectId);

        Map<Long, Task> created = new HashMap<>();
        for (Row row : rows) {
            Task parent = row.parentId() == null ? null : created.get(row.parentId());
            Task task = parent == null ? file.addTask() : parent.addTask();
            task.setName(row.name());
            task.setWBS(row.wbs());
            task.setNotes(row.notes());
            task.setMilestone(row.milestone());
            task.setStart(row.start());
            task.setFinish(row.finish());
            if (row.durationDays() != null) {
                task.setDuration(Duration.getInstance(row.durationDays().doubleValue(), TimeUnit.DAYS));
            }
            applyProgress(task, row);
            created.put(row.id(), task);
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new UniversalProjectWriter(FileFormat.MSPDI).write(file, out);
        return out.toByteArray();
    }

    /**
     * Progress goes only into the custom "Reported % Complete" and "Done QTY" columns, next to QTY and Unit. The standard % Complete, actual dates and
     * actual/remaining duration are left untouched so MS Project's own progress fields stay as they were.
     */
    private static void applyProgress(Task task, Row row) {
        task.setNumber(REPORTED_PERCENT_SLOT, row.percentComplete() == null ? BigDecimal.ZERO : row.percentComplete());
        task.setNumber(2, row.qty());
        task.setText(1, row.unit());
        task.setNumber(6, row.doneQty());
    }

    private static LocalDateTime time(Timestamp t) {
        return t == null ? null : t.toLocalDateTime();
    }
}
