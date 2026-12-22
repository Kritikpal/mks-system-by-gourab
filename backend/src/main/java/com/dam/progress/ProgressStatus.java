package com.dam.progress;

import com.dam.common.ApiException;
import java.util.Set;

/** The states a progress update moves through. */
final class ProgressStatus {

    private static final Set<String> ALL = Set.of("PENDING", "APPROVED", "REJECTED");

    private ProgressStatus() {}

    /** Null means "any". */
    static void requireValidFilter(String status) {
        if (status != null && !ALL.contains(status)) {
            throw ApiException.badRequest("status must be PENDING, APPROVED or REJECTED");
        }
    }
}
