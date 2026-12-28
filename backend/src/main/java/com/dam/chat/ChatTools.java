package com.dam.chat;

import com.dam.common.ApiException;
import com.dam.common.IndiaTime;
import com.dam.export.DataExport;
import com.dam.progress.ProgressEntry;
import com.dam.progress.ProgressRepository;
import com.dam.project.ProjectService;
import com.dam.report.ReportRepository;
import com.dam.settings.SettingsRepository;
import com.dam.task.TaskService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * What the admin chat assistant may look at. Read-only: every tool calls the same services and queries the screens
 * use, so the bot sees exactly what an admin sees and nothing it could change. The export tools build no file: they
 * offer a link the admin's own browser downloads from.
 */
class ChatTools {

    private static final Logger log = LoggerFactory.getLogger(ChatTools.class);
    /** Keeps one answer's data (and token cost) bounded. */
    private static final int MAX_ROWS = 100;
    /** Rows returned when the model gives no usable limit. */
    private static final int DEFAULT_ROWS = 20;

    /** One vendor report, trimmed to what a question about progress needs. */
    record ReportLine(long taskId, long projectId, String projectTitle, String wbs, String taskName, String vendor, String status,
            BigDecimal doneQty, BigDecimal percentComplete, OffsetDateTime receivedAt, String remark,
            String reviewRemark) {

        static ReportLine from(ProgressEntry entry) {
            return new ReportLine(entry.taskId(), entry.projectId(), entry.projectTitle(), entry.wbs(), entry.taskName(), entry.updatedBy(),
                    entry.status(), entry.doneQty(), entry.percentComplete(), entry.receivedAt(), entry.remark(),
                    entry.reviewRemark());
        }
    }

    /** A file the screen offers as a button. url is an admin-only path of this server; detail is the line under the label. */
    record Download(String label, String detail, String url, String fileName) {}

    private final ProjectService projects;
    private final TaskService tasks;
    private final ProgressRepository progress;
    private final ReportRepository reports;
    private final SettingsRepository settings;
    private final DataExport exports;
    private final ObjectMapper json;
    /** Every lookup that found something, in the order made, for the screen to draw. */
    private final List<ChatReply.Block> shown = new ArrayList<>();

    ChatTools(ProjectService projects, TaskService tasks, ProgressRepository progress, ReportRepository reports,
            SettingsRepository settings, DataExport exports, ObjectMapper json) {
        this.projects = projects;
        this.tasks = tasks;
        this.progress = progress;
        this.reports = reports;
        this.settings = settings;
        this.exports = exports;
        this.json = json;
    }

    @Tool("Lists every project with its id, title, status, start and finish dates and task counts.")
    String listProjects() {
        return toJson("projects", projects.list());
    }

    @Tool("Gets one project's figures: percent complete, planned percent, health (ON_TRACK, AT_RISK, DELAYED, NOT_STARTED or COMPLETED), delayed task count and lead engineer.")
    String getProject(@P("project id") long projectId) {
        try {
            return toJson("project", projects.get(projectId));
        } catch (ApiException missing) {
            return missing.getMessage();
        }
    }

    @Tool("Lists leaf tasks found by task name or WBS, vendor name, engineer name, project and status, whose dates overlap a date range. Give any of q, vendorName or engineerName; blank text is not used. projectId 0 means all projects; status is blank or one of NOT_STARTED, IN_PROGRESS, COMPLETED, BLOCKED. Dates are yyyy-mm-dd.")
    String findTasks(@P("part of the task name or WBS, or blank") String q,
            @P("part of the vendor name, or blank") String vendorName,
            @P("part of the engineer name, or blank") String engineerName,
            @P("project id, or 0 for all projects") long projectId,
            @P("task status, or blank for any") String status,
            @P("maximum rows, 1 to 100") int limit,
            @P("first day, yyyy-mm-dd") String fromDate,
            @P("last day, yyyy-mm-dd") String toDate) {
        String text = clean(q);
        String vendor = clean(vendorName);
        String engineer = clean(engineerName);
        if (text.isEmpty() && vendor.isEmpty() && engineer.isEmpty()) {
            return "Give a task name or WBS, a vendor name, or an engineer name.";
        }
        LocalDate from;
        LocalDate to;
        try {
            from = LocalDate.parse(clean(fromDate));
            to = LocalDate.parse(clean(toDate));
        } catch (DateTimeParseException invalid) {
            return "Dates must be yyyy-mm-dd.";
        }
        if (to.isBefore(from)) {
            return "The last day is before the first day.";
        }
        String wanted = clean(status).toUpperCase(Locale.ROOT);
        int rows = limit <= 0 ? DEFAULT_ROWS : Math.min(limit, MAX_ROWS);
        return toJson("tasks", tasks.forTasks(text, vendor, engineer, projectId == 0 ? null : projectId,
                wanted.isEmpty() ? null : wanted, from, to, rows));
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    @Tool("Lists the overdue tasks of one project (planned finish has passed, under 100% done) with days late and any pending progress request.")
    String listDelayedTasks(@P("project id") long projectId) {
        List<ChatDelayedTask> late = tasks.delayed(projectId).stream()
                .map(task -> ChatDelayedTask.from(task, projectId)).toList();
        return toJson("delayedTasks", cap(late));
    }

    @Tool("Lists vendor progress requests waiting for an engineer's decision, newest first. Pass a project id to narrow it, or 0 for all projects.")
    String listPendingProgress(@P("project id, or 0 for all") long projectId) {
        return toJson("pending", cap(progress.search("PENDING", projectId == 0 ? null : projectId)));
    }

    @Tool("Lists vendor progress reports, newest first: what each vendor reported, its status, remarks and the engineer's review remark. Pass a task id to get one task's reports, or else a project id (0 for all projects).")
    String listProgressReports(@P("task id, or 0 to use the project") long taskId,
            @P("project id, or 0 for all projects; ignored when taskId is set") long projectId) {
        List<ProgressEntry> entries = taskId > 0 ? progress.forTask(taskId)
                : progress.search(null, projectId == 0 ? null : projectId);
        return toJson("reports", cap(entries.stream().map(ReportLine::from).toList()));
    }

    @Tool("Lists each vendor's performance across all projects: tasks they run, how many are late, reports sent, reports rejected, and the share of reports received by their due date (lowest on-time first).")
    String vendorPerformance() {
        return toJson("vendors", cap(reports.vendors(null, null, null, IndiaTime.today(),
                settings.get().delayAfterDays())));
    }

    @Tool("Offers the user a download of one project's full Excel workbook: its details, vendors, engineers, every task with dates, progress and status, and a Gantt sheet. Use it when the whole project is wanted.")
    String exportProject(@P("project id") long projectId) {
        try {
            var project = projects.get(projectId);
            shown.add(new ChatReply.Block("download", new Download("Project workbook - " + project.title(),
                    "Excel, " + project.taskCount() + " tasks, Schedule and Gantt sheets",
                    "/api/admin/projects/" + projectId + "/export", project.title() + ".xlsx")));
            return "A download button for the workbook of " + project.title() + " is shown to the user.";
        } catch (ApiException missing) {
            return missing.getMessage();
        }
    }

    @Tool("Offers the user a download of a filtered list as an Excel sheet. dataset is one of: tasks (filters: q, vendorName, engineerName, projectId, status, dates), delayedTasks (needs projectId), progressReports (filters: projectId, status PENDING, APPROVED or REJECTED), vendorPerformance (filters: projectId, dates). Leave a filter blank, or projectId 0, when it is not wanted. Task status is NOT_STARTED, IN_PROGRESS, COMPLETED or BLOCKED. Dates are yyyy-mm-dd or blank. The rows are not returned to you, only how many there are.")
    String exportData(@P("which list to export") String dataset,
            @P("part of the task name or WBS, or blank") String q,
            @P("part of the vendor name, or blank") String vendorName,
            @P("part of the engineer name, or blank") String engineerName,
            @P("project id, or 0 for all projects") long projectId,
            @P("status, or blank for any") String status,
            @P("first day yyyy-mm-dd, or blank") String fromDate,
            @P("last day yyyy-mm-dd, or blank") String toDate) {
        DataExport.Filters filters;
        try {
            filters = new DataExport.Filters(q, vendorName, engineerName, projectId <= 0 ? null : projectId, status,
                    clean(fromDate).isEmpty() ? null : LocalDate.parse(clean(fromDate)),
                    clean(toDate).isEmpty() ? null : LocalDate.parse(clean(toDate)));
        } catch (DateTimeParseException invalid) {
            return "Dates must be yyyy-mm-dd.";
        }
        DataExport.Table table;
        try {
            table = exports.table(clean(dataset), filters);
        } catch (ApiException refused) {
            return refused.getMessage();
        }
        int rows = table.rows().size();
        if (rows == 0) {
            return "Nothing matches, so there is no file to offer.";
        }
        String count = rows + (rows == 1 ? " row" : " rows");
        String narrowed = "None".equals(filters.describe()) ? "" : ", " + filters.describe();
        shown.add(new ChatReply.Block("download", new Download(table.title(), "Excel, " + count + narrowed,
                exportUrl(clean(dataset), filters), table.title() + ".xlsx")));
        log.info("chat-tool type=download dataset={} rows={}", clean(dataset), rows);
        return "A download button for " + table.title() + " (" + count + ") is shown to the user.";
    }

    /** The export endpoint's path with only the filters in use. */
    private static String exportUrl(String dataset, DataExport.Filters filters) {
        UriComponentsBuilder url = UriComponentsBuilder.fromPath("/api/admin/export").queryParam("dataset", dataset);
        if (!filters.q().isEmpty()) {
            url.queryParam("q", filters.q());
        }
        if (!filters.vendor().isEmpty()) {
            url.queryParam("vendor", filters.vendor());
        }
        if (!filters.engineer().isEmpty()) {
            url.queryParam("engineer", filters.engineer());
        }
        if (filters.projectId() != null) {
            url.queryParam("projectId", filters.projectId());
        }
        if (filters.status() != null) {
            url.queryParam("status", filters.status());
        }
        if (filters.from() != null) {
            url.queryParam("from", filters.from());
        }
        if (filters.to() != null) {
            url.queryParam("to", filters.to());
        }
        return url.build().encode().toUriString();
    }

    private static <T> List<T> cap(List<T> rows) {
        return rows.size() > MAX_ROWS ? rows.subList(0, MAX_ROWS) : rows;
    }

    /**
     * What the screen draws under the answer: every lookup that found something. The project list is left out when
     * anything else was looked up, because then it was only read to find a project's id.
     */
    List<ChatReply.Block> blocks() {
        boolean onlyProjects = shown.stream().allMatch(block -> "projects".equals(block.type()));
        return shown.stream().filter(block -> onlyProjects || !"projects".equals(block.type())).toList();
    }

    /** Gives the model the data as JSON, and keeps it as a block of the given type unless it is an empty list. */
    private String toJson(String type, Object value) {
        try {
            String text = json.writeValueAsString(value);
            log.info("chat-tool type={} chars={}", type, text.length());
            if (!(value instanceof List<?> rows && rows.isEmpty())) {
                shown.add(new ChatReply.Block(type, value));
            }
            return text;
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Could not read the data", failure);
        }
    }
}
