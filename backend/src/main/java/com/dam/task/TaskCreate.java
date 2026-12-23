package com.dam.task;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Where the new task goes: under parentId (null = top level) at position (0-based among its siblings; null =
 * last). Dates: give start and finish, or start and durationDays (finish follows), or neither. predecessorId is an
 * optional task of the same project that must finish before this task starts.
 */
public record TaskCreate(Long parentId, @DecimalMin("0") Integer position, @NotBlank @Size(max = 500) String name,
        @Size(max = 4000) String notes, LocalDateTime start, LocalDateTime finish,
        @DecimalMin("0") BigDecimal durationDays, @DecimalMin("0") BigDecimal qty, @Size(max = 20) String unit,
        @Pattern(regexp = Task.PRIORITY) String priority, @Pattern(regexp = Task.STATUS) String status,
        Long predecessorId) {}
