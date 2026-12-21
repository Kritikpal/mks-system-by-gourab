package com.dam;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

/** API response models. Components map to the snake_case or camelCase columns of the same name. */
final class Responses {

    private Responses() {}

    record Task(long id, Long parentId, String wbs, int outlineLevel, String name, boolean isSummary,
            boolean isMilestone, LocalDateTime start, LocalDateTime finish, BigDecimal durationDays,
            BigDecimal qty, String unit, BigDecimal doneQty, BigDecimal percentComplete, LocalDateTime actualStart,
            LocalDateTime actualFinish, int notifyCount) {}

    record Project(long id, String title, LocalDateTime startDate, LocalDateTime finishDate) {}

    record ProjectSummary(long id, String title, LocalDateTime startDate, LocalDateTime finishDate, long taskCount) {}

    record ScheduleImport(long id, long projectId, String projectTitle, String fileName, String fileSha256,
            OffsetDateTime uploadedAt, Integer tasksAdded, Integer tasksUpdated, Integer tasksRemoved) {}

    record Attachment(long id, String fileName, String contentType, long size) {}

    /**
     * doneQty is the quantity this update adds; oldDoneQty is the task's done quantity before it (only while PENDING, else null);
     * taskQty is the task's total quantity.
     * status is PENDING, APPROVED or REJECTED; applied is true once the values were written to the task. */
    record ProgressEntry(long id, long taskId, String wbs, String taskName, String projectTitle, String updatedBy, String status,
            BigDecimal doneQty, BigDecimal oldDoneQty, BigDecimal taskQty, BigDecimal percentComplete, LocalDateTime actualStart,
            LocalDateTime actualFinish, String remark, OffsetDateTime recordedAt, OffsetDateTime receivedAt, String reviewedBy, OffsetDateTime reviewedAt,
            String reviewRemark, boolean applied, OffsetDateTime lastRemindedAt, java.util.List<Attachment> attachments) {

        ProgressEntry withAttachments(java.util.List<Attachment> files) {
            return new ProgressEntry(id, taskId, wbs, taskName, projectTitle, updatedBy, status, doneQty, oldDoneQty, taskQty, percentComplete,
                    actualStart, actualFinish, remark, recordedAt, receivedAt, reviewedBy, reviewedAt, reviewRemark, applied,
                    lastRemindedAt, files);
        }
    }
}
