package com.dam.task;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Finds tasks across every project. ADMIN only, enforced by SecurityConfig. */
@RestController
public class TaskSearchController {

    private static final int MAX_RESULTS = 8;

    private final TaskRepository tasks;

    TaskSearchController(TaskRepository tasks) {
        this.tasks = tasks;
    }

    @GetMapping("/api/admin/tasks/search")
    List<TaskMatch> search(@RequestParam String q) {
        String text = q.strip();
        return text.isEmpty() ? List.of() : tasks.search(text, MAX_RESULTS);
    }
}
