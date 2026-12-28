package com.dam.export;

import com.dam.common.ApiException;
import com.dam.common.IndiaTime;
import com.dam.progress.ProgressRepository;
import com.dam.project.ProjectService;
import com.dam.report.ReportRepository;
import com.dam.settings.SettingsRepository;
import com.dam.task.TaskService;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.apache.poi.ss.usermodel.BorderExtent;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.PropertyTemplate;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

/**
 * A filtered list as an Excel table. Each dataset reads the same service or query its screen and its chat lookup
 * use, so an export shows what the app shows; a new report is one more case in {@link #table}.
 */
@Component
public class DataExport {

    public static final List<String> DATASETS =
            List.of("tasks", "delayedTasks", "progressReports", "vendorPerformance");

    /** What to narrow a dataset by. Blank text and null are "any"; each dataset uses the filters that apply to it. */
    public record Filters(String q, String vendor, String engineer, Long projectId, String status, LocalDate from,
            LocalDate to) {

        public Filters {
            q = q == null ? "" : q.trim();
            vendor = vendor == null ? "" : vendor.trim();
            engineer = engineer == null ? "" : engineer.trim();
            status = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        }

        /** The filters in use as one line, such as "Vendor: Acme; Status: Completed"; "None" when there are none. */
        public String describe() {
            List<String> parts = new ArrayList<>();
            if (!q.isEmpty()) {
                parts.add("Task: " + q);
            }
            if (!vendor.isEmpty()) {
                parts.add("Vendor: " + vendor);
            }
            if (!engineer.isEmpty()) {
                parts.add("Engineer: " + engineer);
            }
            if (status != null) {
                parts.add("Status: " + ScheduleSheet.words(status));
            }
            if (from != null) {
                parts.add("From: " + from.format(DAY));
            }
            if (to != null) {
                parts.add("To: " + to.format(DAY));
            }
            return parts.isEmpty() ? "None" : String.join("; ", parts);
        }
    }

    /** A titled table. A cell is text, a number, a date or null. */
    public record Table(String title, List<String> headers, List<List<Object>> rows) {}

    // ponytail: one request builds one sheet in memory; page or stream it if a list ever passes this many rows.
    private static final int MAX_TASK_ROWS = 50_000;
    /** Stand-ins for "any date": the task query needs both ends of a range. */
    private static final LocalDate EARLIEST = LocalDate.of(1900, 1, 1);
    private static final LocalDate LATEST = LocalDate.of(2999, 12, 31);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final String DATE_FORMAT = "dd-mm-yyyy";
    /** The table starts under the title, the filters line and a blank row. */
    private static final int HEADER_ROW = 3;
    private static final int MAX_COLUMN_WIDTH = 60 * 256;

    private final ProjectService projects;
    private final TaskService tasks;
    private final ProgressRepository progress;
    private final ReportRepository reports;
    private final SettingsRepository settings;

    DataExport(ProjectService projects, TaskService tasks, ProgressRepository progress, ReportRepository reports,
            SettingsRepository settings) {
        this.projects = projects;
        this.tasks = tasks;
        this.progress = progress;
        this.reports = reports;
        this.settings = settings;
    }

    /** The dataset's rows. An unknown dataset or a missing required filter is a bad request; a missing project is not found. */
    public Table table(String dataset, Filters filters) {
        Long project = filters.projectId();
        String suffix = project == null ? "" : " - " + projects.get(project).title();
        return switch (dataset == null ? "" : dataset) {
            case "tasks" -> new Table("Tasks" + suffix,
                    List.of("Project", "WBS", "Task", "Vendor", "Engineer", "Start", "Finish", "Status", "% done",
                            "Quantity"),
                    tasks.forTasks(filters.q(), filters.vendor(), filters.engineer(), project, filters.status(),
                                    filters.from() == null ? EARLIEST : filters.from(),
                                    filters.to() == null ? LATEST : filters.to(), MAX_TASK_ROWS).stream()
                            .map(task -> row(task.projectTitle(), task.wbs(), task.name(), task.vendorName(),
                                    task.engineerName(), task.start(), task.finish(),
                                    ScheduleSheet.words(task.status()), task.percentComplete(), task.totalQty()))
                            .toList());
            case "delayedTasks" -> {
                if (project == null) {
                    throw ApiException.badRequest("Delayed tasks are exported for one project: give a project.");
                }
                yield new Table("Delayed tasks" + suffix,
                        List.of("WBS", "Task", "Vendor", "Engineer", "Finish", "Days late", "% done", "Status",
                                "Request pending"),
                        tasks.delayed(project).stream()
                                .map(late -> row(late.task().wbs(), late.task().name(), late.task().assigneeName(),
                                        late.task().engineerName(), late.task().finish(), late.delayDays(),
                                        late.task().percentComplete(), ScheduleSheet.words(late.task().status()),
                                        late.pendingRequest() == null ? "No" : "Yes"))
                                .toList());
            }
            // ponytail: the progress search returns its newest 200; give it a date range if older reports are needed.
            case "progressReports" -> new Table("Progress reports" + suffix,
                    List.of("Project", "WBS", "Task", "Vendor", "Status", "Reported QTY", "% done", "Received",
                            "Vendor remark", "Reviewed by", "Engineer remark"),
                    progress.search(filters.status(), project).stream()
                            .map(entry -> row(entry.projectTitle(), entry.wbs(), entry.taskName(), entry.updatedBy(),
                                    ScheduleSheet.words(entry.status()), entry.doneQty(), entry.percentComplete(),
                                    entry.receivedAt(), entry.remark(), entry.reviewedBy(), entry.reviewRemark()))
                            .toList());
            case "vendorPerformance" -> new Table("Vendor performance" + suffix,
                    List.of("Vendor", "Tasks", "Late", "Reports sent", "Rejected", "On time %"),
                    reports.vendors(project, filters.from(), filters.to(), IndiaTime.today(),
                                    settings.get().delayAfterDays()).stream()
                            .map(vendor -> row(vendor.name(), vendor.tasks(), vendor.delayed(), vendor.sent(),
                                    vendor.rejected(), vendor.onTimePercent()))
                            .toList());
            default -> throw ApiException.badRequest("Unknown export. Use one of: " + String.join(", ", DATASETS));
        };
    }

    /** The table as a one-sheet workbook: its title, the filters used and the export day, then a bordered grid. */
    public byte[] workbook(Table table, Filters filters) throws IOException {
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle bold = book.createCellStyle();
            Font font = book.createFont();
            font.setBold(true);
            bold.setFont(font);
            CellStyle date = book.createCellStyle();
            date.setDataFormat(book.getCreationHelper().createDataFormat().getFormat(DATE_FORMAT));

            Sheet sheet = book.createSheet("Export");
            Cell title = sheet.createRow(0).createCell(0);
            title.setCellValue(table.title());
            title.setCellStyle(bold);
            sheet.createRow(1).createCell(0).setCellValue("Filters: " + filters.describe() + "    Exported on: "
                    + IndiaTime.today().format(DAY) + "    Rows: " + table.rows().size());
            ProjectExporter.header(sheet.createRow(HEADER_ROW), table.headers().toArray(String[]::new), bold);
            int line = HEADER_ROW + 1;
            for (List<Object> values : table.rows()) {
                Row row = sheet.createRow(line++);
                for (int c = 0; c < values.size(); c++) {
                    put(row.createCell(c), values.get(c), date);
                }
            }

            PropertyTemplate grid = new PropertyTemplate();
            grid.drawBorders(new CellRangeAddress(HEADER_ROW, line - 1, 0, table.headers().size() - 1),
                    BorderStyle.THIN, IndexedColors.GREY_40_PERCENT.getIndex(), BorderExtent.ALL);
            grid.applyBorders(sheet);
            sheet.createFreezePane(0, HEADER_ROW + 1);
            for (int c = 0; c < table.headers().size(); c++) {
                sheet.autoSizeColumn(c);
                sheet.setColumnWidth(c, Math.min(sheet.getColumnWidth(c) + 512, MAX_COLUMN_WIDTH));
            }
            // The title and filters lines are long text in the first column; they must not widen it.
            sheet.setColumnWidth(0, Math.min(sheet.getColumnWidth(0), 24 * 256));
            book.write(out);
            return out.toByteArray();
        }
    }

    /** A row that may hold nulls, which List.of does not allow. */
    private static List<Object> row(Object... values) {
        return Arrays.asList(values);
    }

    private static void put(Cell cell, Object value, CellStyle date) {
        if (value instanceof Number number) {
            cell.setCellValue(number.doubleValue());
        } else if (value instanceof LocalDateTime moment) {
            cell.setCellValue(moment);
            cell.setCellStyle(date);
        } else if (value instanceof OffsetDateTime moment) {
            cell.setCellValue(moment.atZoneSameInstant(IndiaTime.ZONE).toLocalDateTime());
            cell.setCellStyle(date);
        } else if (value != null) {
            cell.setCellValue(value.toString());
        }
    }
}
