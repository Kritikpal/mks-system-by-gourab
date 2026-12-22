package com.dam.task;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A project's task tree. ADMIN only, enforced by SecurityConfig. Re-read the list after any change: derived fields move. */
@RestController
@RequestMapping("/api/admin/projects/{projectId}")
public class TaskController {

    private final TaskService tasks;

    TaskController(TaskService tasks) {
        this.tasks = tasks;
    }

    @GetMapping("/tasks")
    public List<AdminTask> list(@PathVariable long projectId) {
        return tasks.list(projectId);
    }

    @GetMapping("/delayed-tasks")
    public List<DelayedTask> delayed(@PathVariable long projectId) {
        return tasks.delayed(projectId);
    }

    @PostMapping("/tasks")
    @ResponseStatus(HttpStatus.CREATED)
    Task create(@PathVariable long projectId, @Valid @RequestBody TaskCreate request) {
        return tasks.create(projectId, request);
    }

    @PutMapping("/tasks/{taskId}")
    Task update(@PathVariable long projectId, @PathVariable long taskId, @Valid @RequestBody TaskUpdate request) {
        return tasks.update(projectId, taskId, request);
    }

    @PutMapping("/tasks/{taskId}/assignment")
    Task assign(@PathVariable long projectId, @PathVariable long taskId, @RequestBody TaskAssign request) {
        return tasks.assign(projectId, taskId, request);
    }

    @DeleteMapping("/tasks/{taskId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long projectId, @PathVariable long taskId,
            @RequestParam(defaultValue = "false") boolean force) {
        tasks.delete(projectId, taskId, force);
    }

    @PostMapping("/tasks/{taskId}/move")
    Task move(@PathVariable long projectId, @PathVariable long taskId, @Valid @RequestBody MoveRequest request) {
        return tasks.move(projectId, taskId, request);
    }

    @PostMapping("/tasks/{taskId}/indent")
    Task indent(@PathVariable long projectId, @PathVariable long taskId) {
        return tasks.indent(projectId, taskId);
    }

    @PostMapping("/tasks/{taskId}/outdent")
    Task outdent(@PathVariable long projectId, @PathVariable long taskId) {
        return tasks.outdent(projectId, taskId);
    }
}
