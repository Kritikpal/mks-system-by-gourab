package com.dam;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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

        List<Row> rows = rows(projectId);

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

    /** Parents come before children: ordering by mpp_id follows the outline order of the source schedule. */
    private List<Row> rows(long projectId) {
        return db.query("""
                SELECT id, parent_id, wbs, name, notes, outline_level, is_milestone, start, finish, duration_days,
                       percent_complete, qty, unit, done_qty
                FROM task WHERE project_id = ? AND removed_in_import_id IS NULL ORDER BY mpp_id""",
                (r, i) -> new Row(r.getLong("id"), r.getObject("parent_id", Long.class), r.getString("wbs"),
                        r.getString("name"), r.getString("notes"), r.getInt("outline_level"),
                        r.getBoolean("is_milestone"), time(r.getTimestamp("start")), time(r.getTimestamp("finish")),
                        r.getBigDecimal("duration_days"), r.getBigDecimal("percent_complete"), r.getBigDecimal("qty"),
                        r.getString("unit"), r.getBigDecimal("done_qty")),
                projectId);
    }

    /** The same tasks and progress as an Excel workbook (.xlsx), or null when the project does not exist. */
    byte[] exportExcel(long projectId) throws IOException {
        if (db.queryForList("SELECT 1 FROM project WHERE id = ?", Integer.class, projectId).isEmpty()) {
            return null;
        }
        String[] headers = {"WBS", "Task", "Start", "Finish", "Duration (days)", "QTY", "Unit", "Done QTY"};
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = book.createSheet("Schedule");
            CellStyle bold = book.createCellStyle();
            Font font = book.createFont();
            font.setBold(true);
            bold.setFont(font);
            CellStyle date = book.createCellStyle();
            date.setDataFormat(book.getCreationHelper().createDataFormat().getFormat("yyyy-mm-dd hh:mm"));
            org.apache.poi.ss.usermodel.Row head = sheet.createRow(0);
            for (int c = 0; c < headers.length; c++) {
                head.createCell(c).setCellValue(headers[c]);
                head.getCell(c).setCellStyle(bold);
            }
            int line = 1;
            for (Row row : rows(projectId)) {
                org.apache.poi.ss.usermodel.Row cells = sheet.createRow(line++);
                cells.createCell(0).setCellValue(row.wbs() == null ? "" : row.wbs());
                cells.createCell(1).setCellValue("  ".repeat(Math.max(0, row.outlineLevel() - 1)) + row.name());
                dateCell(cells, 2, row.start(), date);
                dateCell(cells, 3, row.finish(), date);
                numberCell(cells, 4, row.durationDays());
                numberCell(cells, 5, row.qty());
                cells.createCell(6).setCellValue(row.unit() == null ? "" : row.unit());
                numberCell(cells, 7, row.doneQty());
            }
            sheet.createFreezePane(0, 1);
            for (int c = 0; c < headers.length; c++) {
                sheet.autoSizeColumn(c);
            }
            book.write(out);
            return out.toByteArray();
        }
    }

    private static void dateCell(org.apache.poi.ss.usermodel.Row row, int column, LocalDateTime value, CellStyle style) {
        if (value != null) {
            org.apache.poi.ss.usermodel.Cell cell = row.createCell(column);
            cell.setCellValue(value);
            cell.setCellStyle(style);
        }
    }

    private static void numberCell(org.apache.poi.ss.usermodel.Row row, int column, BigDecimal value) {
        if (value != null) {
            row.createCell(column).setCellValue(value.doubleValue());
        }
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
