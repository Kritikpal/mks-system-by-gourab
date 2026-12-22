package com.dam.chat;

import com.dam.progress.ProgressRepository;
import com.dam.project.ProjectService;
import com.dam.task.TaskService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import java.util.List;

/**
 * What the admin chat assistant may look at. Read-only: every tool calls the same services the screens use,
 * so the bot sees exactly what an admin sees and nothing it could change.
 */
class ChatTools {

    /** Keeps one answer's data (and token cost) bounded. */
    private static final int MAX_ROWS = 100;

    private final ProjectService projects;
    private final TaskService tasks;
    private final ProgressRepository progress;
    private final ObjectMapper json;

    ChatTools(ProjectService projects, TaskService tasks, ProgressRepository progress, ObjectMapper json) {
        this.projects = projects;
        this.tasks = tasks;
        this.progress = progress;
        this.json = json;
    }

    @Tool("Lists every project with its id, title, status, start and finish dates and task counts.")
    String listProjects() {
        return toJson(projects.list());
    }

    @Tool("Lists the tasks of one project in outline order: wbs, name, status, priority, assignee, dates, quantity and percent complete.")
    String listTasks(@P("project id") long projectId) {
        return toJson(cap(tasks.list(projectId)));
    }

    @Tool("Lists the overdue tasks of one project (planned finish has passed, under 100% done) with days late and any pending progress request.")
    String listDelayedTasks(@P("project id") long projectId) {
        return toJson(cap(tasks.delayed(projectId)));
    }

    @Tool("Lists vendor progress requests waiting for an engineer's decision, newest first. Pass a project id to narrow it, or 0 for all projects.")
    String listPendingProgress(@P("project id, or 0 for all") long projectId) {
        return toJson(cap(progress.search("PENDING", projectId == 0 ? null : projectId)));
    }

    private static <T> List<T> cap(List<T> rows) {
        return rows.size() > MAX_ROWS ? rows.subList(0, MAX_ROWS) : rows;
    }

    private String toJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Could not read the data", failure);
        }
    }
}
