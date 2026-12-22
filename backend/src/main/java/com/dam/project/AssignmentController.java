package com.dam.project;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Which vendors and engineers work on a project. ADMIN only, enforced by SecurityConfig. */
@RestController
@RequestMapping("/api/admin/projects/{id}")
public class AssignmentController {

    private final AssignmentService assignments;

    AssignmentController(AssignmentService assignments) {
        this.assignments = assignments;
    }

    /** The same people as {@link #get}, with how each of them is doing on this project. */
    @GetMapping("/team")
    Team team(@PathVariable long id) {
        return assignments.team(id);
    }

    @GetMapping("/assignments")
    Assignments get(@PathVariable long id) {
        return assignments.get(id);
    }

    @PutMapping("/assignments")
    Assignments set(@PathVariable long id, @RequestBody AssignRequest request) {
        return assignments.set(id, request);
    }
}
