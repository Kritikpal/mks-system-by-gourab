package com.dam.project;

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

/** Project details. ADMIN only, enforced by SecurityConfig. */
@RestController
@RequestMapping("/api/admin/projects")
public class ProjectController {

    private final ProjectService projects;

    ProjectController(ProjectService projects) {
        this.projects = projects;
    }

    /** Creates an empty project; its tasks are added through the task endpoints. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ProjectSummary create(@Valid @RequestBody ProjectRequest request) {
        return projects.create(request);
    }

    @GetMapping
    public List<ProjectSummary> list() {
        return projects.list();
    }

    @GetMapping("/{id}")
    ProjectSummary get(@PathVariable long id) {
        return projects.get(id);
    }

    @PutMapping("/{id}")
    ProjectSummary update(@PathVariable long id, @Valid @RequestBody ProjectRequest request) {
        return projects.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long id, @RequestParam(defaultValue = "false") boolean force) {
        projects.delete(id, force);
    }
}
