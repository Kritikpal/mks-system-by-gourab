package com.dam.task;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/** Percent complete is calculated, never typed: leaf = done / qty, summary = duration-weighted leaves. Status follows. */
@Component
public class ProgressRollup {

    private final TaskRepository tasks;

    ProgressRollup(TaskRepository tasks) {
        this.tasks = tasks;
    }

    /** Same formula as the SQL below: done / qty as a percent, at most 100, 0 when there is no quantity. */
    public static BigDecimal percent(BigDecimal done, BigDecimal qty) {
        if (qty.signum() == 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return done.multiply(BigDecimal.valueOf(100)).divide(qty, 2, RoundingMode.HALF_UP)
                .min(BigDecimal.valueOf(100).setScale(2));
    }

    /** Recalculates every task percent and status of the project. A leaf with no quantity stays at 0%. */
    public void recalculate(long projectId) {
        tasks.recalculatePercents(projectId);
        tasks.recalculateStatuses(projectId);
    }
}
