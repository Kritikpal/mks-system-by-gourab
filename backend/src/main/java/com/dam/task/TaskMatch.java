package com.dam.task;

/** A task found by the search box, with the project it belongs to. */
public record TaskMatch(long id, String wbs, String name, long projectId, String projectTitle) {}
