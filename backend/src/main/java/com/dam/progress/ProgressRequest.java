package com.dam.progress;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

/**
 * doneQty is the quantity done since the last approved update, in the task's unit (not the running total);
 * an engineer's approval adds it to the task. The percent is this update's share of the task quantity.
 * A null actualStart or actualFinish keeps the current value. recordedAt is when it was entered on the device.
 */
public record ProgressRequest(
        @NotNull @DecimalMin("0") @Digits(integer = 11, fraction = 3) BigDecimal doneQty,
        LocalDateTime actualStart, LocalDateTime actualFinish,
        @Size(max = 1000) String remark, OffsetDateTime recordedAt) {}
