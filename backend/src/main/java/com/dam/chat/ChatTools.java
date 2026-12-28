package com.dam.chat;

import com.dam.common.ApiException;
import com.dam.common.IndiaTime;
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
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What the admin chat assistant may look at. Read-only: every tool calls the same services and queries the screens
 * use, so the bot sees exactly what an admin sees and nothing it could change.
 */
class ChatTools {

    private static final Logger log = LoggerFactory.getLogger(ChatTools.class);
    /** Keeps one answer's data (and token cost) bounded. */
    private static final int MAX_ROWS = 100;
    /** Rows returned when the model gives no usable limit. */
    private static final int DEFAULT_ROWS = 20;

    /** One vendor report, trimmed to what a question about progress needs. */
    record ReportLine(String projectTitle, String wbs, String taskName, String vendor, String status,
            BigDecimal doneQty, BigDecimal percentComplete, OffsetDateTime receivedAt, String remark,
            String reviewRemark) {

        static ReportLine from(ProgressEntry entry) {
            return new ReportLine(entry.projectTitle(), entry.wbs(), entry.taskName(), entry.updatedBy(),
                    entry.status(), entry.doneQty(), entry.percentComplete(), entry.receivedAt(), entry.remark(),
                    entry.reviewRemark());
        }
    }

    private final ProjectService projects;
    private final TaskService tasks;
    private final ProgressRepository progress;
    private final ReportRepository reports;
    private final SettingsRepository settings;
    private final ObjectMapper json;

    ChatTools(ProjectService projects, TaskService tasks, ProgressRepository progress, ReportRepository reports,
            SettingsRepository settings, ObjectMapper json) {
        this.projects = projects;
        this.tasks = tasks;
        this.progress = progress;
        this.reports = reports;
        this.settings = settings;
        this.json = json;
    }

    @Tool("Lists every project with its id, title, status, start and finish dates and task counts.")
    String listProjects() {
        return toJson("listProjects", projects.list());
    }

    @Tool("Gets one project's figures: percent complete, planned percent, health (ON_TRACK, AT_RISK, DELAYED, NOT_STARTED or COMPLETED), delayed task count and lead engineer.")
    String getProject(@P("project id") long projectId) {
        try {
            return toJson("getProject", projects.get(projectId));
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
        return toJson("findTasks", tasks.forTasks(text, vendor, engineer, projectId == 0 ? null : projectId,
                wanted.isEmpty() ? null : wanted, from, to, rows));
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    @Tool("Lists the overdue tasks of one project (planned finish has passed, under 100% done) with days late and any pending progress request.")
    String listDelayedTasks(@P("project id") long projectId) {
        List<ChatDelayedTask> late = tasks.delayed(projectId).stream().map(ChatDelayedTask::from).toList();
        return toJson("listDelayedTasks", cap(late));
    }

    @Tool("Lists vendor progress requests waiting for an engineer's decision, newest first. Pass a project id to narrow it, or 0 for all projects.")
    String listPendingProgress(@P("project id, or 0 for all") long projectId) {
        return toJson("listPendingProgress", cap(progress.search("PENDING", projectId == 0 ? null : projectId)));
    }

    @Tool("Lists vendor progress reports, newest first: what each vendor reported, its status, remarks and the engineer's review remark. Pass a task id to get one task's reports, or else a project id (0 for all projects).")
    String listProgressReports(@P("task id, or 0 to use the project") long taskId,
            @P("project id, or 0 for all projects; ignored when taskId is set") long projectId) {
        List<ProgressEntry> entries = taskId > 0 ? progress.forTask(taskId)
                : progress.search(null, projectId == 0 ? null : projectId);
        return toJson("listProgressReports", cap(entries.stream().map(ReportLine::from).toList()));
    }

    @Tool("Lists each vendor's performance across all projects: tasks they run, how many are late, reports sent, reports rejected, and the share of reports received by their due date (lowest on-time first).")
    String vendorPerformance() {
        return toJson("vendorPerformance", cap(reports.vendors(null, null, null, IndiaTime.today(),
                settings.get().delayAfterDays())));
    }

    private static <T> List<T> cap(List<T> rows) {
        return rows.size() > MAX_ROWS ? rows.subList(0, MAX_ROWS) : rows;
    }

    private String toJson(String tool, Object value) {
        try {
            String text = json.writeValueAsString(value);
            log.info("chat-tool name={} chars={}", tool, text.length());
            return text;
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Could not read the data", failure);
        }
    }
}
