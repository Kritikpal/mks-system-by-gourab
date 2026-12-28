package com.dam.export;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** The exported workbook: the schedule table and the Gantt drawn with coloured cells. Rolled back. */
@SpringBootTest
@Transactional
class ProjectExporterTest {

    /** Where the Gantt sheet's bars start: after the two header rows and the five task columns. */
    private static final int FIRST_TASK_ROW = 2;
    private static final int FIRST_WEEK_COLUMN = 5;

    @Autowired ProjectExporter exporter;
    @Autowired JdbcTemplate db;

    /** The fill colour of a cell as RRGGBB, or null when it has no fill. */
    private static String fill(Row row, int column) {
        Cell cell = row.getCell(column);
        if (cell == null || cell.getCellStyle().getFillPattern() != FillPatternType.SOLID_FOREGROUND) {
            return null;
        }
        return ((XSSFCellStyle) cell.getCellStyle()).getFillForegroundColorColor().getARGBHex().substring(2);
    }

    @Test
    void ganttSheetFillsEachTasksWeeksWithTheDonePartDarker() throws Exception {
        long project = db.queryForObject("INSERT INTO project (title) VALUES ('Gantt probe') RETURNING id", Long.class);
        // Three weeks from Monday 5 Jan 2026, a third done; and four weeks, nothing done.
        db.update("""
                INSERT INTO task (project_id, position, seq, wbs, outline_level, name, start, finish, duration_days, percent_complete)
                VALUES (?, 0, 1, '1', 1, 'Pour', '2026-01-05 08:00', '2026-01-25 17:00', 21, 34)""", project);
        db.update("""
                INSERT INTO task (project_id, position, seq, wbs, outline_level, name, start, finish, duration_days)
                VALUES (?, 1, 2, '2', 1, 'Cure', '2026-01-05 08:00', '2026-02-01 17:00', 28)""", project);

        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(exporter.export(project)))) {
            assertEquals("Schedule", book.getSheetName(0));
            Sheet gantt = book.getSheet("Gantt");
            assertEquals("Jan 2026", gantt.getRow(0).getCell(FIRST_WEEK_COLUMN).getStringCellValue());
            assertEquals(5, (int) gantt.getRow(1).getCell(FIRST_WEEK_COLUMN).getNumericCellValue());

            Row pour = gantt.getRow(FIRST_TASK_ROW);
            assertTrue(pour.getCell(1).getStringCellValue().contains("Pour"));
            assertEquals(ProjectExporter.DONE_COLOR, fill(pour, FIRST_WEEK_COLUMN));
            assertEquals(ProjectExporter.REST_COLOR, fill(pour, FIRST_WEEK_COLUMN + 1));
            assertEquals(ProjectExporter.REST_COLOR, fill(pour, FIRST_WEEK_COLUMN + 2));
            assertNull(fill(pour, FIRST_WEEK_COLUMN + 3));

            Row cure = gantt.getRow(FIRST_TASK_ROW + 1);
            assertEquals(ProjectExporter.REST_COLOR, fill(cure, FIRST_WEEK_COLUMN));
            assertEquals(ProjectExporter.REST_COLOR, fill(cure, FIRST_WEEK_COLUMN + 3));
        }
    }

    /** The first row of the sheet whose first cell holds the text, or -1. */
    private static int rowOf(Sheet sheet, String firstCell) {
        for (Row row : sheet) {
            Cell cell = row.getCell(0);
            if (cell != null && cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING
                    && firstCell.equals(cell.getStringCellValue())) {
                return row.getRowNum();
            }
        }
        return -1;
    }

    private long user(String role, String name) {
        return db.queryForObject("""
                INSERT INTO app_user (name, email, password_hash, role)
                VALUES (?, ?, 'x', ?) RETURNING id""", Long.class, name, name.replace(' ', '.') + "@probe.test", role);
    }

    @Test
    void scheduleSheetOpensWithTheProjectItsPeopleAndColoursLateAndCompletedTasks() throws Exception {
        long project = db.queryForObject("""
                INSERT INTO project (title, status, start_date, agreement_no, agreement_amount_cr)
                VALUES ('Sheet probe', 'ACTIVE', '2020-01-01 08:00', 'AG/7', 12.5) RETURNING id""", Long.class);
        long vendor = user("VENDOR", "Probe Vendor");
        long engineer = user("ENGINEER", "Probe Engineer");
        db.update("INSERT INTO user_project (user_id, project_id) VALUES (?, ?), (?, ?)",
                vendor, project, engineer, project);
        String insert = """
                INSERT INTO task (project_id, position, seq, wbs, outline_level, name, start, finish, duration_days,
                                  status, percent_complete, actual_start, actual_finish, assignee_id, engineer_id)
                VALUES (?, ?, ?, ?, 1, ?, ?::timestamp, ?::timestamp, 10, ?, ?, ?::timestamp, ?::timestamp, ?, ?)""";
        db.update(insert, project, 0, 1, "1", "Finished", "2020-01-01 08:00", "2020-01-10 17:00", "COMPLETED", 100,
                "2020-01-02 08:00", "2020-01-09 17:00", vendor, engineer);
        db.update(insert, project, 1, 2, "2", "Overdue", "2020-02-01 08:00", "2020-02-10 17:00", "IN_PROGRESS", 40,
                "2020-02-03 08:00", null, vendor, engineer);
        db.update(insert, project, 2, 3, "3", "Ahead", "2090-01-01 08:00", "2090-01-10 17:00", "NOT_STARTED", 0,
                null, null, null, null);
        // A task with no dates yet is neither late nor a reason to fail.
        db.update(insert, project, 3, 4, "4", "Undated", null, null, "NOT_STARTED", 0, null, null, null, null);

        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(exporter.export(project)))) {
            Sheet sheet = book.getSheet("Schedule");
            assertEquals("Project", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("Sheet probe", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals("AG/7", sheet.getRow(0).getCell(3).getStringCellValue());
            assertEquals("Active", sheet.getRow(1).getCell(1).getStringCellValue());
            // Tasks at 100, 40, 0 and 0: the plain average.
            assertEquals("35%", sheet.getRow(4).getCell(1).getStringCellValue());

            Row vendorRow = sheet.getRow(rowOf(sheet, "Vendors") + 1);
            assertEquals("Probe Vendor", vendorRow.getCell(1).getStringCellValue());
            assertEquals("Probe.Vendor@probe.test", vendorRow.getCell(3).getStringCellValue());
            assertEquals(2, (int) vendorRow.getCell(5).getNumericCellValue());
            assertEquals(1, (int) vendorRow.getCell(6).getNumericCellValue());
            Row engineerRow = sheet.getRow(rowOf(sheet, "Engineers") + 1);
            assertEquals("Probe Engineer", engineerRow.getCell(1).getStringCellValue());
            assertEquals(1, (int) engineerRow.getCell(6).getNumericCellValue());

            int header = rowOf(sheet, "WBS");
            assertTrue(header > rowOf(sheet, "Engineers"));
            assertEquals("Actual start", sheet.getRow(header).getCell(4).getStringCellValue());
            assertEquals("Status", sheet.getRow(header).getCell(10).getStringCellValue());

            Row finished = sheet.getRow(header + 1);
            assertEquals("Completed", finished.getCell(10).getStringCellValue());
            assertEquals(9, finished.getCell(5).getLocalDateTimeCellValue().getDayOfMonth());
            assertEquals(ScheduleSheet.COMPLETED_FILL, fill(finished, 0));
            assertEquals(ScheduleSheet.COMPLETED_FILL, fill(finished, 10));
            Row overdue = sheet.getRow(header + 2);
            assertEquals("In progress", overdue.getCell(10).getStringCellValue());
            assertEquals(ScheduleSheet.DELAYED_FILL, fill(overdue, 1));
            assertNull(fill(sheet.getRow(header + 3), 1));
            assertNull(fill(sheet.getRow(header + 4), 1));

            // Every block is a grid: an empty cell inside one is bordered too, the gap rows between are not.
            var thin = org.apache.poi.ss.usermodel.BorderStyle.THIN;
            assertEquals(thin, sheet.getRow(0).getCell(4).getCellStyle().getBorderRight());
            assertEquals(thin, vendorRow.getCell(0).getCellStyle().getBorderLeft());
            assertEquals(thin, overdue.getCell(5).getCellStyle().getBorderBottom());
            assertEquals(ScheduleSheet.DELAYED_FILL, fill(overdue, 5));
            assertTrue(sheet.getRow(5) == null || sheet.getRow(5).getCell(0) == null
                    || sheet.getRow(5).getCell(0).getCellStyle().getBorderBottom() != thin);
        }
    }

    @Test
    void unknownProjectHasNoFile() throws Exception {
        assertNull(exporter.export(-1));
    }
}
