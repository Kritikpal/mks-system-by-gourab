package com.dam.task;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Finds tasks by name or WBS number, at most 5 at a time. Across every project by default; projectId narrows it
 * to one project, and with a projectId an empty q lists the project's first tasks. ADMIN only (SecurityConfig).
 */
@RestController
public class TaskSearchController {

    static final int MAX_RESULTS = 5;

    private final TaskRepository tasks;

    TaskSearchController(TaskRepository tasks) {
        this.tasks = tasks;
    }

    @GetMapping("/api/admin/tasks/search")
    List<TaskMatch> search(@RequestParam String q, @RequestParam(required = false) Long projectId,
            @RequestParam(defaultValue = "false") boolean leafOnly,
            @RequestParam(required = false) Long excludeId) {
        String text = q.strip();
        if (text.isEmpty() && projectId == null) {
            return List.of();
        }
        return tasks.search(text, projectId, leafOnly, excludeId, MAX_RESULTS);
    }
}
