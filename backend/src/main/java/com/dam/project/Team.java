package com.dam.project;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/** Who works on a project, with their figures on this project only. */
public record Team(List<EngineerFigures> engineers, List<VendorFigures> vendors) {

    /** decided and medianDaysToDecide cover the last 30 days; the median is null when nothing was decided. */
    public record EngineerFigures(long id, String name, String email, String phone, boolean active, long pending,
            OffsetDateTime oldestPendingAt, BigDecimal medianDaysToDecide, long decided) {}

    /** onTimePercent covers the last 30 days; null when no report had a due date. */
    public record VendorFigures(long id, String name, String email, String phone, boolean active, long tasks,
            long delayed, long pending, Integer onTimePercent, OffsetDateTime lastReportAt) {}
}
