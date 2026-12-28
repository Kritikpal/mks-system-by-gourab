package com.dam.export;

import com.dam.common.IndiaTime;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.dam.settings.SettingsRepository;
import com.dam.task.TaskRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Builds an Excel workbook (.xlsx) from the current database state, including progress reported by vendors: a
 * "Schedule" sheet ({@link ScheduleSheet}) with the project's details, its people and the task table, and a "Gantt"
 * sheet that draws each task as coloured cells, one column a week.
 */
@Component
public class ProjectExporter {

    /** Bar colours as RRGGBB: the part done, the part left, a summary task, and the line for today. */
    static final String DONE_COLOR = "1F4E79";
    static final String REST_COLOR = "BDD7EE";
    static final String SUMMARY_COLOR = "404040";
    static final String TODAY_COLOR = "C00000";

    private static final String[] GANTT_HEADERS = {"WBS", "Task", "Start", "Finish", "% done"};
    /** The Gantt's bars start under two header rows (month, then the day each week starts). */
    private static final int GANTT_HEADER_ROWS = 2;
    /** Week columns are narrow so a multi-year project fits; in 1/256ths of a character. */
    private static final int WEEK_COLUMN_WIDTH = 3 * 256;
    private static final int TASK_COLUMN_WIDTH = 48 * 256;
    // ponytail: weeks past ten years are not drawn; switch to month columns if a project ever runs longer.
    private static final int MAX_WEEKS = 520;
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** A task. delayed is the app's delay rule ({@link TaskRepository#IS_DELAYED}) as of today. */
    record Row(String wbs, String name, int outlineLevel, boolean summary, String status, LocalDateTime start,
            LocalDateTime finish, LocalDateTime actualStart, LocalDateTime actualFinish, BigDecimal durationDays,
            BigDecimal percentComplete, BigDecimal qty, String unit, BigDecimal doneQty, Long assigneeId,
            Long engineerId, boolean delayed) {

        String indentedName() {
            return "  ".repeat(Math.max(0, outlineLevel - 1)) + name;
        }

        boolean isCompleted() {
            return !summary && ("COMPLETED".equals(status) || percentComplete.compareTo(HUNDRED) >= 0);
        }
    }

    /** The project's own details. percent is the plain average of its tasks' progress, as on the project page. */
    record Info(String title, String status, LocalDateTime startDate, LocalDateTime finishDate, String agreementNo,
            BigDecimal agreementAmountCr, BigDecimal executedAmountCr, int percent) {}

    /** A vendor or engineer mapped to the project. */
    record Person(long id, String name, String phone, String email, String role) {}

    /** The cell styles of the Gantt's bars: one per colour, each with and without the today line. */
    private record BarStyles(CellStyle done, CellStyle rest, CellStyle summary, CellStyle doneToday,
            CellStyle restToday, CellStyle summaryToday, CellStyle emptyToday) {

        static BarStyles of(XSSFWorkbook book) {
            return new BarStyles(bar(book, DONE_COLOR, false), bar(book, REST_COLOR, false),
                    bar(book, SUMMARY_COLOR, false), bar(book, DONE_COLOR, true), bar(book, REST_COLOR, true),
                    bar(book, SUMMARY_COLOR, true), bar(book, null, true));
        }

        /** The style of one week of a task's bar. */
        CellStyle of(Row row, boolean isDone, boolean isToday) {
            if (row.summary()) {
                return isToday ? summaryToday : summary;
            }
            if (isDone) {
                return isToday ? doneToday : done;
            }
            return isToday ? restToday : rest;
        }
    }

    private final JdbcClient db;
    private final SettingsRepository settings;

    ProjectExporter(JdbcClient db, SettingsRepository settings) {
        this.db = db;
        this.settings = settings;
    }

    /** Returns the workbook's bytes, or null when the project does not exist. */
    public byte[] export(long projectId) throws IOException {
        Info project = info(projectId);
        if (project == null) {
            return null;
        }
        LocalDate today = IndiaTime.today();
        List<Row> rows = rows(projectId, today);
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle bold = book.createCellStyle();
            Font font = book.createFont();
            font.setBold(true);
            bold.setFont(font);
            ScheduleSheet.write(book, project, people(projectId), rows, today, bold);
            writeGantt(book, rows, bold);
            book.write(out);
            return out.toByteArray();
        }
    }

    /** Parents come before children: seq is the depth-first outline order. */
    private List<Row> rows(long projectId, LocalDate today) {
        return db.sql("""
                SELECT t.wbs, t.name, t.outline_level AS "outlineLevel", t.is_summary AS summary, t.status,
                       t.start, t.finish, t.actual_start AS "actualStart", t.actual_finish AS "actualFinish",
                       t.duration_days AS "durationDays", t.percent_complete AS "percentComplete", t.qty, t.unit,
                       t.done_qty AS "doneQty", t.assignee_id AS "assigneeId", t.engineer_id AS "engineerId",
                       COALESCE((%s), false) AS delayed
                FROM task t WHERE t.project_id = :id ORDER BY t.seq""".formatted(TaskRepository.IS_DELAYED))
                .param("id", projectId).param("today", today).param("after", settings.get().delayAfterDays())
                .query(Row.class).list();
    }

    private Info info(long projectId) {
        return db.sql("""
                SELECT p.title, p.status, p.start_date AS "startDate", p.finish_date AS "finishDate",
                       p.agreement_no AS "agreementNo", p.agreement_amount_cr AS "agreementAmountCr",
                       p.executed_amount_cr AS "executedAmountCr",
                       COALESCE((SELECT ROUND(AVG(t.percent_complete))::int FROM task t
                                 WHERE t.project_id = p.id AND NOT t.is_summary), 0) AS percent
                FROM project p WHERE p.id = :id""")
                .param("id", projectId).query(Info.class).optional().orElse(null);
    }

    private List<Person> people(long projectId) {
        return db.sql("""
                SELECT u.id, u.name, u.phone, u.email, u.role
                FROM user_project up JOIN app_user u ON u.id = up.user_id
                WHERE up.project_id = :id AND u.role IN ('VENDOR', 'ENGINEER') ORDER BY u.name, u.id""")
                .param("id", projectId).query(Person.class).list();
    }

    /**
     * One row a task and one column a week, from the week of the earliest start to the week of the latest finish.
     * A task's weeks are filled: dark for the share done, light for the rest, grey for a summary task. The week
     * holding today has a red line down its left edge.
     */
    private static void writeGantt(XSSFWorkbook book, List<Row> rows, CellStyle bold) {
        Sheet sheet = book.createSheet("Gantt");
        CellStyle date = book.createCellStyle();
        date.setDataFormat(book.getCreationHelper().createDataFormat().getFormat("dd mmm yyyy"));
        int firstWeekColumn = GANTT_HEADERS.length;
        header(sheet.createRow(0), GANTT_HEADERS, bold);
        org.apache.poi.ss.usermodel.Row days = sheet.createRow(1);

        LocalDate first = rows.stream().map(Row::start).filter(Objects::nonNull).map(ProjectExporter::weekOf)
                .min(LocalDate::compareTo).orElse(null);
        LocalDate last = rows.stream().map(Row::finish).filter(Objects::nonNull).map(ProjectExporter::weekOf)
                .max(LocalDate::compareTo).orElse(null);
        int weeks = first == null || last == null || last.isBefore(first) ? 0
                : (int) Math.min(MAX_WEEKS, ChronoUnit.WEEKS.between(first, last) + 1);
        int todayWeek = first == null ? -1 : (int) ChronoUnit.WEEKS.between(first, weekOf(IndiaTime.today()));

        BarStyles bars = BarStyles.of(book);
        CellStyle centred = book.createCellStyle();
        centred.cloneStyleFrom(bold);
        centred.setAlignment(HorizontalAlignment.CENTER);
        weekHeaders(sheet, days, first, weeks, firstWeekColumn, centred);

        int line = GANTT_HEADER_ROWS;
        for (Row row : rows) {
            org.apache.poi.ss.usermodel.Row cells = sheet.createRow(line++);
            cells.createCell(0).setCellValue(row.wbs() == null ? "" : row.wbs());
            cells.createCell(1).setCellValue(row.indentedName());
            if (row.summary()) {
                cells.getCell(1).setCellStyle(bold);
            }
            dateCell(cells, 2, row.start(), date);
            dateCell(cells, 3, row.finish(), date);
            numberCell(cells, 4, row.percentComplete());
            drawBar(cells, row, first, weeks, todayWeek, firstWeekColumn, bars);
        }
        legend(sheet, line + 1, bars);

        sheet.createFreezePane(firstWeekColumn, GANTT_HEADER_ROWS);
        sheet.autoSizeColumn(0);
        sheet.setColumnWidth(1, TASK_COLUMN_WIDTH);
        sheet.setColumnWidth(2, 13 * 256);
        sheet.setColumnWidth(3, 13 * 256);
        sheet.autoSizeColumn(4);
        for (int week = 0; week < weeks; week++) {
            sheet.setColumnWidth(firstWeekColumn + week, WEEK_COLUMN_WIDTH);
        }
    }

    /** Row 0 names each month over its weeks; row 1 gives the day of the month each week starts on. */
    private static void weekHeaders(Sheet sheet, org.apache.poi.ss.usermodel.Row days, LocalDate first, int weeks,
            int firstWeekColumn, CellStyle style) {
        int monthStart = 0;
        for (int week = 0; week < weeks; week++) {
            LocalDate monday = first.plusWeeks(week);
            days.createCell(firstWeekColumn + week).setCellValue(monday.getDayOfMonth());
            boolean isLastOfMonth = week == weeks - 1 || monday.plusWeeks(1).getMonth() != monday.getMonth();
            if (isLastOfMonth) {
                Cell month = sheet.getRow(0).createCell(firstWeekColumn + monthStart);
                month.setCellValue(first.plusWeeks(monthStart).format(MONTH));
                month.setCellStyle(style);
                if (week > monthStart) {
                    sheet.addMergedRegion(
                            new CellRangeAddress(0, 0, firstWeekColumn + monthStart, firstWeekColumn + week));
                }
                monthStart = week + 1;
            }
        }
    }

    private static void drawBar(org.apache.poi.ss.usermodel.Row cells, Row row, LocalDate first, int weeks,
            int todayWeek, int firstWeekColumn, BarStyles bars) {
        boolean hasBar = row.start() != null && row.finish() != null && !row.finish().isBefore(row.start());
        int from = hasBar ? (int) ChronoUnit.WEEKS.between(first, weekOf(row.start())) : 0;
        int to = hasBar ? (int) Math.min(weeks - 1, ChronoUnit.WEEKS.between(first, weekOf(row.finish()))) : -1;
        BigDecimal percent = row.percentComplete() == null ? BigDecimal.ZERO : row.percentComplete().min(HUNDRED);
        long weeksDone = Math.round((to - from + 1) * percent.doubleValue() / 100);
        for (int week = from; week <= to; week++) {
            cells.createCell(firstWeekColumn + week)
                    .setCellStyle(bars.of(row, week - from < weeksDone, week == todayWeek));
        }
        if (todayWeek >= 0 && todayWeek < weeks && (todayWeek < from || todayWeek > to)) {
            cells.createCell(firstWeekColumn + todayWeek).setCellStyle(bars.emptyToday());
        }
    }

    /** A key under the tasks: a swatch in the first column and what it means beside it. */
    private static void legend(Sheet sheet, int line, BarStyles bars) {
        CellStyle[] swatches = {bars.done(), bars.rest(), bars.summary(), bars.emptyToday()};
        String[] meanings = {"Done", "Remaining", "Summary task", "Red line: this week"};
        for (int i = 0; i < swatches.length; i++) {
            org.apache.poi.ss.usermodel.Row row = sheet.createRow(line + i);
            row.createCell(0).setCellStyle(swatches[i]);
            row.createCell(1).setCellValue(meanings[i]);
        }
    }

    /** A solid fill (or none), with the red today line on its left edge when asked. */
    private static CellStyle bar(XSSFWorkbook book, String color, boolean isToday) {
        XSSFCellStyle style = book.createCellStyle();
        if (color != null) {
            style.setFillForegroundColor(rgb(color));
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        if (isToday) {
            style.setBorderLeft(BorderStyle.MEDIUM);
            style.setLeftBorderColor(rgb(TODAY_COLOR));
        }
        return style;
    }

    static XSSFColor rgb(String hex) {
        int value = Integer.parseInt(hex, 16);
        return new XSSFColor(new byte[] {(byte) (value >> 16), (byte) (value >> 8), (byte) value}, null);
    }

    /** The Monday of the week a moment falls in. */
    private static LocalDate weekOf(LocalDateTime moment) {
        return weekOf(moment.toLocalDate());
    }

    private static LocalDate weekOf(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    static void header(org.apache.poi.ss.usermodel.Row row, String[] headers, CellStyle bold) {
        for (int c = 0; c < headers.length; c++) {
            row.createCell(c).setCellValue(headers[c]);
            row.getCell(c).setCellStyle(bold);
        }
    }

    static void dateCell(org.apache.poi.ss.usermodel.Row row, int column, LocalDateTime value, CellStyle style) {
        if (value != null) {
            Cell cell = row.createCell(column);
            cell.setCellValue(value);
            cell.setCellStyle(style);
        }
    }

    private static void numberCell(org.apache.poi.ss.usermodel.Row row, int column, BigDecimal value) {
        if (value != null) {
            row.createCell(column).setCellValue(value.doubleValue());
        }
    }
}
