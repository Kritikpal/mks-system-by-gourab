package com.dam.account;

/**
 * One row of the account list. pending: a vendor's own reports waiting for an engineer, or for an engineer
 * the reports waiting on their projects. onTimePercent: vendors only, the share of the last 30 days' reports
 * received by their due date; null when there is none.
 */
public record AccountSummary(long id, String name, String email, String phone, boolean active, long projects,
        long pending, Integer onTimePercent) {}
