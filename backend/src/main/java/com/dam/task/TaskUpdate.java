package com.dam.task;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Full edit of one task. Omitted (null) start, finish, priority and status keep their current
 * value; notes are replaced (null clears them). Send durationDays without finish to move
 * the finish. A summary task takes only name, notes and priority: the rest is rolled up.
 * The vendor and engineer are set apart, with {@link TaskAssign}.
 * Lowering the quantity below what is done caps the done quantity.
 * predecessorId is replaced like notes: null clears the predecessor. A summary task cannot have one.
 * actualStart and actualFinish are the dates the work really started and finished; they are replaced like notes
 * (null clears them). A summary task keeps its own, rolled up from its subtasks.
 */
public record TaskUpdate(@NotBlank @Size(max = 500) String name, @Size(max = 4000) String notes, LocalDateTime start,
        LocalDateTime finish, @DecimalMin("0") BigDecimal durationDays,
        @NotNull @DecimalMin("0") BigDecimal qty, @NotNull @Size(max = 20) String unit,
        @Pattern(regexp = Task.PRIORITY) String priority, @Pattern(regexp = Task.STATUS) String status,
        Long predecessorId, LocalDateTime actualStart, LocalDateTime actualFinish) {}
