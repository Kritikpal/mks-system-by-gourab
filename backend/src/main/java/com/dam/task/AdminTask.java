package com.dam.task;

import com.dam.progress.ProgressEntry;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

/** A task plus the vendor's request still waiting for an engineer (at most one per task), or null. */
public record AdminTask(@JsonUnwrapped Task task, ProgressEntry pendingRequest) {}
