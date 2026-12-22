package com.dam.project;

import java.time.LocalDateTime;

/** A project as vendors and engineers see it. */
public record Project(long id, String title, String status, LocalDateTime startDate, LocalDateTime finishDate) {}
