package com.dam.task;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Full edit of one task. Omitted (null) start, finish, priority, status and milestone keep their current
 * value; notes are replaced (null clears them). Send durationDays without finish to move
 * the finish. A summary task takes only name, notes and priority: the rest is rolled up.
 * The vendor and engineer are set apart, with {@link TaskAssign}.
 * Lowering the quantity below what is done caps the done quantity.
 */
public record TaskUpdate(@NotBlank @Size(max = 500) String name, @Size(max = 4000) String notes, LocalDateTime start,
        LocalDateTime finish, @DecimalMin("0") BigDecimal durationDays, Boolean milestone,
        @NotNull @DecimalMin("0") BigDecimal qty, @NotNull @Size(max = 20) String unit,
        @Pattern(regexp = Task.PRIORITY) String priority, @Pattern(regexp = Task.STATUS) String status) {}
