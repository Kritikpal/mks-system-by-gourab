package com.dam.export;

import com.dam.export.ProjectExporter.Info;
import com.dam.export.ProjectExporter.Person;
import com.dam.export.ProjectExporter.Row;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import org.apache.poi.ss.usermodel.BorderExtent;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.PropertyTemplate;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * The workbook's first sheet: the project's details, its vendors and its engineers, then the task table. A delayed
 * task's row is pale red and a completed task's pale green; summary tasks are never coloured. Each of the four blocks
 * is a grid of thin grey lines.
 */
final class ScheduleSheet {

    /** Row fills as RRGGBB, kept pale so the text stays easy to read. */
    static final String DELAYED_FILL = "FCEBEB";
    static final String COMPLETED_FILL = "EAF3DE";
    private static final String DELAYED_TEXT = "791F1F";
    private static final String COMPLETED_TEXT = "27500A";

    private static final String[] HEADERS = {"WBS", "Task", "Start", "Finish", "Actual start", "Actual finish",
            "Duration (days)", "QTY", "Unit", "Done QTY", "Status"};
    private static final String DATE_FORMAT = "dd-mm-yyyy";
    private static final String NONE = "-";
    /** The project's details fill the first five rows; one blank row follows each block. */
    private static final int PROJECT_ROWS = 5;
    /** In a list of people the email spans these two columns, and the counts follow. */
    private static final int EMAIL_COLUMN = 3;
    private static final int TASKS_COLUMN = 5;
    private static final int LATE_COLUMN = 6;
    private static final int TASK_COLUMN_WIDTH = 48 * 256;
    private static final int DATE_COLUMN_WIDTH = 16 * 256;

    /** The two cell styles a task row needs: one for text and numbers, one for dates. */
    private record Tone(CellStyle text, CellStyle date) {

        /** A fill and text colour, or neither for an ordinary row. */
        static Tone of(XSSFWorkbook book, String fill, String ink) {
            XSSFCellStyle text = book.createCellStyle();
            if (fill != null) {
                text.setFillForegroundColor(ProjectExporter.rgb(fill));
                text.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                XSSFFont font = book.createFont();
                font.setColor(ProjectExporter.rgb(ink));
                text.setFont(font);
            }
            XSSFCellStyle date = book.createCellStyle();
            date.cloneStyleFrom(text);
            date.setDataFormat(book.getCreationHelper().createDataFormat().getFormat(DATE_FORMAT));
            return new Tone(text, date);
        }
    }

    private ScheduleSheet() {}

    static void write(XSSFWorkbook book, Info project, List<Person> people, List<Row> rows, LocalDate today,
            CellStyle bold) {
        Sheet sheet = book.createSheet("Schedule");
        Tone plain = Tone.of(book, null, null);
        Tone delayed = Tone.of(book, DELAYED_FILL, DELAYED_TEXT);
        Tone completed = Tone.of(book, COMPLETED_FILL, COMPLETED_TEXT);

        PropertyTemplate grid = new PropertyTemplate();
        projectRows(sheet, project, today, plain.date(), bold);
        box(grid, 0, PROJECT_ROWS - 1, EMAIL_COLUMN + 1);
        int vendors = PROJECT_ROWS + 1;
        int engineers = people(sheet, vendors, "Vendors", "VENDOR", people, rows, Row::assigneeId, bold) + 1;
        box(grid, vendors, engineers - 2, LATE_COLUMN);
        int header = people(sheet, engineers, "Engineers", "ENGINEER", people, rows, Row::engineerId, bold) + 1;
        box(grid, engineers, header - 2, LATE_COLUMN);

        int line = header;
        ProjectExporter.header(sheet.createRow(line++), HEADERS, bold);
        for (Row row : rows) {
            Tone tone = row.delayed() ? delayed : row.isCompleted() ? completed : plain;
            taskRow(sheet.createRow(line++), row, tone, bold);
        }
        box(grid, header, line - 1, HEADERS.length - 1);
        grid.applyBorders(sheet);

        sheet.autoSizeColumn(0);
        sheet.setColumnWidth(1, TASK_COLUMN_WIDTH);
        for (int c = 2; c < HEADERS.length; c++) {
            if (c <= 5) {
                sheet.setColumnWidth(c, DATE_COLUMN_WIDTH);
            } else {
                sheet.autoSizeColumn(c);
            }
        }
    }

    /** Thin grey lines around every cell from the first column to lastColumn, on the rows given. */
    private static void box(PropertyTemplate grid, int firstRow, int lastRow, int lastColumn) {
        grid.drawBorders(new CellRangeAddress(firstRow, lastRow, 0, lastColumn), BorderStyle.THIN,
                IndexedColors.GREY_40_PERCENT.getIndex(), BorderExtent.ALL);
    }

    /** Labels in the first and third columns, each with its value beside it. */
    private static void projectRows(Sheet sheet, Info project, LocalDate today, CellStyle date, CellStyle bold) {
        String[] left = {"Project", "Status", "Start", "Finish", "Progress"};
        Object[] leftValues = {project.title(), words(project.status()), project.startDate(), project.finishDate(),
                project.percent() + "%"};
        String[] right = {"Agreement no.", "Agreement (Cr)", "Executed (Cr)", "Exported on"};
        Object[] rightValues = {project.agreementNo(), project.agreementAmountCr(), project.executedAmountCr(),
                today.atStartOfDay()};
        for (int i = 0; i < PROJECT_ROWS; i++) {
            org.apache.poi.ss.usermodel.Row row = sheet.createRow(i);
            row.createCell(0).setCellValue(left[i]);
            put(row.createCell(1), leftValues[i], date);
            if (i < right.length) {
                row.createCell(2).setCellValue(right[i]);
                put(row.createCell(EMAIL_COLUMN), rightValues[i], date);
                sheet.addMergedRegion(new CellRangeAddress(i, i, EMAIL_COLUMN, EMAIL_COLUMN + 1));
            }
        }
        sheet.getRow(0).getCell(1).setCellStyle(bold);
    }

    /**
     * A heading row, then one row for each person of the role with how many tasks they hold and how many of those
     * are delayed. Returns the line after the last one written.
     */
    private static int people(Sheet sheet, int line, String title, String role, List<Person> people, List<Row> rows,
            Function<Row, Long> personOf, CellStyle bold) {
        org.apache.poi.ss.usermodel.Row head = sheet.createRow(line);
        ProjectExporter.header(head, new String[] {title, "Name", "Phone", "Email"}, bold);
        head.createCell(TASKS_COLUMN).setCellValue("Tasks");
        head.createCell(LATE_COLUMN).setCellValue("Late");
        head.getCell(TASKS_COLUMN).setCellStyle(bold);
        head.getCell(LATE_COLUMN).setCellStyle(bold);
        sheet.addMergedRegion(new CellRangeAddress(line, line, EMAIL_COLUMN, EMAIL_COLUMN + 1));
        line++;

        List<Person> ofRole = people.stream().filter(person -> role.equals(person.role())).toList();
        if (ofRole.isEmpty()) {
            sheet.createRow(line++).createCell(1).setCellValue(NONE);
        }
        for (Person person : ofRole) {
            List<Row> theirs = rows.stream()
                    .filter(row -> !row.summary() && Long.valueOf(person.id()).equals(personOf.apply(row))).toList();
            org.apache.poi.ss.usermodel.Row row = sheet.createRow(line);
            row.createCell(1).setCellValue(person.name());
            row.createCell(2).setCellValue(person.phone() == null ? NONE : person.phone());
            row.createCell(EMAIL_COLUMN).setCellValue(person.email() == null ? NONE : person.email());
            row.createCell(TASKS_COLUMN).setCellValue(theirs.size());
            row.createCell(LATE_COLUMN).setCellValue(theirs.stream().filter(Row::delayed).count());
            sheet.addMergedRegion(new CellRangeAddress(line, line, EMAIL_COLUMN, EMAIL_COLUMN + 1));
            line++;
        }
        return line;
    }

    /** Every cell of the row gets the tone, so a coloured row is coloured from end to end. */
    private static void taskRow(org.apache.poi.ss.usermodel.Row cells, Row row, Tone tone, CellStyle bold) {
        for (int c = 0; c < HEADERS.length; c++) {
            cells.createCell(c).setCellStyle(tone.text());
        }
        cells.getCell(0).setCellValue(row.wbs() == null ? "" : row.wbs());
        cells.getCell(1).setCellValue(row.indentedName());
        if (row.summary()) {
            cells.getCell(1).setCellStyle(bold);
        }
        ProjectExporter.dateCell(cells, 2, row.start(), tone.date());
        ProjectExporter.dateCell(cells, 3, row.finish(), tone.date());
        ProjectExporter.dateCell(cells, 4, row.actualStart(), tone.date());
        ProjectExporter.dateCell(cells, 5, row.actualFinish(), tone.date());
        put(cells.getCell(6), row.durationDays(), null);
        // A summary task has no quantity of its own.
        if (!row.summary()) {
            put(cells.getCell(7), row.qty(), null);
            cells.getCell(8).setCellValue(row.unit() == null ? "" : row.unit());
            put(cells.getCell(9), row.doneQty(), null);
        }
        cells.getCell(10).setCellValue(words(row.status()));
    }

    /** Writes a text, number or date; a dash when there is nothing. The date style is used for dates only. */
    private static void put(Cell cell, Object value, CellStyle date) {
        if (value instanceof BigDecimal number) {
            cell.setCellValue(number.doubleValue());
        } else if (value instanceof LocalDateTime moment) {
            cell.setCellValue(moment);
            cell.setCellStyle(date);
        } else if (value != null) {
            cell.setCellValue(value.toString());
        } else if (date != null) {
            cell.setCellValue(NONE);
        }
    }

    /** "NOT_STARTED" as "Not started". */
    private static String words(String code) {
        if (code == null || code.isEmpty()) {
            return "";
        }
        String lower = code.toLowerCase(Locale.ENGLISH).replace('_', ' ');
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }
}
