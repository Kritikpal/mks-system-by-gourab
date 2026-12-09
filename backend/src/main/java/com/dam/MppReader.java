package com.dam;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.mpxj.Duration;
import org.mpxj.FieldType;
import org.mpxj.ProjectField;
import org.mpxj.ProjectFile;
import org.mpxj.ProjectProperties;
import org.mpxj.Task;
import org.mpxj.TaskField;
import org.mpxj.TimeUnit;
import org.mpxj.reader.UniversalProjectReader;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Turns an .mpp file into column-name to value maps matching the database tables. */
@Component
public class MppReader {

    /** parentUniqueId is null for top-level tasks. */
    record MppTask(int uniqueId, Integer parentUniqueId, Map<String, Object> columns) {}

    record MppSchedule(Map<String, Object> project, List<MppTask> tasks) {}

    private final ObjectMapper json;

    MppReader(ObjectMapper json) {
        this.json = json;
    }

    MppSchedule read(byte[] bytes) {
        ProjectFile file;
        try {
            file = new UniversalProjectReader().read(new ByteArrayInputStream(bytes));
        } catch (Exception e) {
            throw unreadable(e);
        }
        if (file == null) {
            throw unreadable(null);
        }
        ProjectProperties properties = file.getProjectProperties();
        List<MppTask> tasks = new ArrayList<>();
        for (Task task : file.getTasks()) {
            // ID 0 is MS Project's own whole-project summary row; blank rows have no name.
            if (task.getID() == null || task.getID() == 0 || task.getName() == null) {
                continue;
            }
            Task parent = task.getParentTask();
            Integer parentId = parent == null || parent.getID() == null || parent.getID() == 0
                    ? null : parent.getUniqueID();
            tasks.add(new MppTask(task.getUniqueID(), parentId, taskColumns(task, properties)));
        }
        if (tasks.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The file has no tasks");
        }
        return new MppSchedule(projectColumns(file), tasks);
    }

    private static ResponseStatusException unreadable(Exception cause) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a readable Microsoft Project file", cause);
    }

    private Map<String, Object> projectColumns(ProjectFile file) {
        ProjectProperties p = file.getProjectProperties();
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("guid", p.getGUID());
        c.put("title", p.getProjectTitle());
        c.put("subject", p.getSubject());
        c.put("company", p.getCompany());
        c.put("author", p.getAuthor());
        c.put("last_author", p.getLastAuthor());
        c.put("creation_date", p.getCreationDate());
        c.put("last_saved", p.getLastSaved());
        c.put("revision", p.getRevision());
        c.put("currency_code", p.getCurrencyCode());
        c.put("start_date", p.getStartDate());
        c.put("finish_date", p.getFinishDate());
        c.put("actual_start", p.getActualStart());
        c.put("duration_days", days(p.getDuration(), p));
        c.put("default_calendar_unique_id",
                file.getDefaultCalendar() == null ? null : file.getDefaultCalendar().getUniqueID());
        c.put("mpp_raw", raw(ProjectField.values(), p::get));
        return c;
    }

    private Map<String, Object> taskColumns(Task t, ProjectProperties p) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("mpp_unique_id", t.getUniqueID());
        c.put("guid", t.getGUID());
        c.put("mpp_id", t.getID());
        c.put("wbs", t.getWBS() == null ? "" : t.getWBS());
        c.put("outline_number", t.getOutlineNumber());
        c.put("outline_level", t.getOutlineLevel() == null ? 1 : t.getOutlineLevel());
        c.put("name", t.getName());
        c.put("notes", t.getNotes());
        c.put("is_summary", t.getSummary());
        c.put("is_milestone", t.getMilestone());
        c.put("is_critical", t.getCritical());
        c.put("is_active", t.getActive());
        c.put("task_type", name(t.getType()));
        c.put("task_mode", name(t.getTaskMode()));
        c.put("constraint_type", name(t.getConstraintType()));
        c.put("constraint_date", t.getConstraintDate());
        c.put("priority", t.getPriority() == null ? null : t.getPriority().getValue());
        c.put("calendar_unique_id", t.getCalendar() == null ? null : t.getCalendar().getUniqueID());
        c.put("created_in_mpp", t.getCreateDate());
        c.put("start", t.getStart());
        c.put("finish", t.getFinish());
        c.put("duration_days", days(t.getDuration(), p));
        c.put("scheduled_start", t.getScheduledStart());
        c.put("scheduled_finish", t.getScheduledFinish());
        c.put("scheduled_duration_days", days(t.getScheduledDuration(), p));
        c.put("early_start", t.getEarlyStart());
        c.put("early_finish", t.getEarlyFinish());
        c.put("late_start", t.getLateStart());
        c.put("late_finish", t.getLateFinish());
        c.put("total_slack_days", days(t.getTotalSlack(), p));
        c.put("free_slack_days", days(t.getFreeSlack(), p));
        c.put("start_slack_days", days(t.getStartSlack(), p));
        c.put("finish_slack_days", days(t.getFinishSlack(), p));
        c.put("baseline_start", t.getBaselineStart());
        c.put("baseline_finish", t.getBaselineFinish());
        c.put("baseline_duration_days", days(t.getBaselineDuration(), p));
        c.put("percent_complete", percent(t.getPercentageComplete(), BigDecimal.ZERO));
        c.put("actual_start", t.getActualStart());
        c.put("actual_finish", t.getActualFinish());
        c.put("activity_percent_complete", percent(t.getActivityPercentComplete(), null));
        c.put("percent_work_complete", percent(t.getPercentageWorkComplete(), null));
        c.put("actual_duration_days", days(t.getActualDuration(), p));
        c.put("remaining_duration_days", days(t.getRemainingDuration(), p));
        c.put("complete_through", t.getCompleteThrough());
        c.put("resume", t.getResume());
        c.put("stop", t.getStop());
        c.put("work_splits", t.getWorkSplits() == null ? null : toJson(t.getWorkSplits().stream()
                .map(r -> Map.of("start", String.valueOf(r.getStart()), "end", String.valueOf(r.getEnd())))
                .toList()));
        c.put("mpp_raw", raw(TaskField.values(), t::get));
        return c;
    }

    private static String name(Enum<?> value) {
        return value == null ? null : value.name();
    }

    private static BigDecimal days(Duration duration, ProjectProperties p) {
        return duration == null ? null
                : BigDecimal.valueOf(duration.convertUnits(TimeUnit.DAYS, p).getDuration())
                        .setScale(4, RoundingMode.HALF_UP);
    }

    private static BigDecimal percent(Number value, BigDecimal fallback) {
        return value == null ? fallback : BigDecimal.valueOf(value.doubleValue()).setScale(2, RoundingMode.HALF_UP);
    }

    /** Every field with a value, for the mpp_raw column. */
    private <T extends FieldType> String raw(T[] fields, Function<T, Object> value) {
        Map<String, Object> all = new LinkedHashMap<>();
        for (T field : fields) {
            Object v = value.apply(field);
            if (v != null) {
                all.put(((Enum<?>) field).name(), v instanceof Number || v instanceof Boolean ? v : v.toString());
            }
        }
        // PostgreSQL jsonb cannot store the NUL character.
        return toJson(all).replace("\\u0000", "");
    }

    private String toJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
