package com.dam.task;

import com.dam.common.ApiException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/** Settles start, finish and duration (calendar days, both ends counted) from whichever were given. */
record TaskDates(LocalDateTime start, LocalDateTime finish, BigDecimal days) {

    static TaskDates settle(LocalDateTime start, LocalDateTime finish, BigDecimal days, boolean milestone) {
        if (milestone) {
            LocalDateTime at = start != null ? start : finish;
            return new TaskDates(at, at, BigDecimal.ZERO);
        }
        if (start != null && finish != null) {
            if (finish.isBefore(start)) {
                throw ApiException.badRequest("The finish is before the start");
            }
            return new TaskDates(start, finish,
                    BigDecimal.valueOf(ChronoUnit.DAYS.between(start.toLocalDate(), finish.toLocalDate()) + 1));
        }
        if (days != null) {
            if (days.compareTo(BigDecimal.ONE) < 0) {
                throw ApiException.badRequest("The duration must be at least 1 day");
            }
            long span = days.longValue() - 1;
            if (start != null) {
                return new TaskDates(start, start.plusDays(span), days);
            }
            if (finish != null) {
                return new TaskDates(finish.minusDays(span), finish, days);
            }
        }
        return new TaskDates(start, finish, days);
    }
}
