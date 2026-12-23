package com.dam.project;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A project with its figures as of today, all calculated by {@link ProjectRepository}. Percents are whole numbers.
 *
 * @param percent work done so far; plannedPercent is what the dates say should be done by now
 * @param quantityPercent average share of the quantity done per task; null when no task has a quantity
 * @param engineerName the lead engineer, or the first by name when no lead is set
 */
public record ProjectSummary(long id, String title, String status, LocalDateTime startDate, LocalDateTime finishDate,
        long taskCount, long delayedCount, int percent, int plannedPercent, Integer quantityPercent,
        long pendingCount, long memberCount, String engineerName, String agreementNo,
        BigDecimal agreementAmountCr, BigDecimal executedAmountCr) {

    /** Points behind plan from which a project is at risk, and from which it is delayed. */
    private static final int AT_RISK = 3;
    private static final int DELAYED = 8;

    @JsonProperty
    public String health() {
        if ("COMPLETED".equals(status)) {
            return "COMPLETED";
        }
        if (percent == 0 && plannedPercent == 0) {
            return "NOT_STARTED";
        }
        int behind = plannedPercent - percent;
        return behind >= DELAYED ? "DELAYED" : behind >= AT_RISK ? "AT_RISK" : "ON_TRACK";
    }
}
