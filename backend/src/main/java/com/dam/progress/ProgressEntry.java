package com.dam.progress;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * doneQty is the quantity this update adds; oldDoneQty is the task's done quantity before it (only while PENDING, else null);
 * taskQty is the task's total quantity.
 * status is PENDING, APPROVED or REJECTED; applied is true once the values were written to the task.
 * approvedQty is what the engineer approved (null until decided).
 */
public record ProgressEntry(long id, long taskId, long projectId, String wbs, String taskName, String projectTitle, String updatedBy,
        String status, BigDecimal doneQty, BigDecimal oldDoneQty, BigDecimal taskQty, BigDecimal percentComplete,
        LocalDateTime actualStart, LocalDateTime actualFinish, String remark, OffsetDateTime recordedAt,
        OffsetDateTime receivedAt, String reviewedBy, OffsetDateTime reviewedAt, String reviewRemark, boolean applied,
        OffsetDateTime lastRemindedAt, BigDecimal approvedQty, List<Attachment> attachments) {

    ProgressEntry withAttachments(List<Attachment> files) {
        return new ProgressEntry(id, taskId, projectId, wbs, taskName, projectTitle, updatedBy, status, doneQty, oldDoneQty,
                taskQty, percentComplete, actualStart, actualFinish, remark, recordedAt, receivedAt, reviewedBy,
                reviewedAt, reviewRemark, applied, lastRemindedAt, approvedQty, files);
    }
}
