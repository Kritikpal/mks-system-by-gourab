package com.dam.task;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** One row of the task tree as the API shows it. Components map to the aliases in {@link TaskRepository}. */
public record Task(long id, Long parentId, String parentName, String wbs, int outlineLevel, String name, String notes, boolean isSummary,
        String status, String priority, Long assigneeId, String assigneeName,
        Long engineerId, String engineerName, Long predecessorId,
        LocalDateTime start, LocalDateTime finish, BigDecimal durationDays,
        BigDecimal qty, String unit, BigDecimal doneQty, BigDecimal percentComplete, LocalDateTime actualStart,
        LocalDateTime actualFinish, int notifyCount) {

    public static final String PRIORITY = "LOW|NORMAL|HIGH";
    public static final String STATUS = "NOT_STARTED|IN_PROGRESS|COMPLETED|BLOCKED";

    /**
     * A delayed task is a leaf that is not completed and is at least afterDays past its planned finish date (the
     * delayAfterDays setting). {@link TaskRepository#IS_DELAYED} is the same rule in SQL.
     */
    public boolean isDelayed(LocalDate today, int afterDays) {
        return !isSummary && finish != null && !finish.toLocalDate().plusDays(afterDays).isAfter(today)
                && !"COMPLETED".equals(status) && percentComplete.compareTo(BigDecimal.valueOf(100)) < 0;
    }
}
