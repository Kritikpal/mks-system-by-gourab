package com.dam.task;

import com.dam.progress.ProgressEntry;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.time.OffsetDateTime;

/**
 * A delayed leaf task: planned finish passed, under 100% done. lastReportAt is the vendor's latest progress report and
 * lastNoticeAt the latest delay alert that reached somebody; both are null when there is none.
 */
public record DelayedTask(@JsonUnwrapped Task task, long delayDays, ProgressEntry pendingRequest,
        OffsetDateTime lastReportAt, OffsetDateTime lastNoticeAt) {}
