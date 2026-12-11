package com.dam;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Percent complete is calculated, never typed: leaf = done / qty, summary = duration-weighted leaves. */
@Component
class ProgressRollup {

    private final JdbcTemplate db;

    ProgressRollup(JdbcTemplate db) {
        this.db = db;
    }

    /** Same formula as the SQL below: done / qty as a percent, at most 100, 0 when there is no quantity. */
    static BigDecimal percent(BigDecimal done, BigDecimal qty) {
        if (qty.signum() == 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return done.multiply(BigDecimal.valueOf(100)).divide(qty, 2, RoundingMode.HALF_UP)
                .min(BigDecimal.valueOf(100).setScale(2));
    }

    /** Recalculates every task percent of the project. A leaf with no quantity stays at 0%. */
    void recalculate(long projectId) {
        db.update("""
                UPDATE task SET percent_complete =
                    CASE WHEN qty > 0 THEN LEAST(100, ROUND(done_qty * 100 / qty, 2)) ELSE 0 END
                WHERE project_id = ? AND NOT is_summary""", projectId);
        // Each leaf is linked to all of its ancestors, then every summary averages its leaves by duration.
        db.update("""
                WITH RECURSIVE up AS (
                    SELECT id AS leaf, parent_id AS anc FROM task
                    WHERE project_id = ? AND NOT is_summary AND removed_in_import_id IS NULL
                    UNION ALL
                    SELECT up.leaf, t.parent_id FROM up JOIN task t ON t.id = up.anc WHERE up.anc IS NOT NULL
                ), rolled AS (
                    SELECT up.anc AS id,
                           ROUND(SUM(l.percent_complete * GREATEST(COALESCE(l.duration_days, 0), 1))
                                 / SUM(GREATEST(COALESCE(l.duration_days, 0), 1)), 2) AS pct
                    FROM up JOIN task l ON l.id = up.leaf WHERE up.anc IS NOT NULL GROUP BY up.anc
                )
                UPDATE task s SET percent_complete = rolled.pct FROM rolled
                WHERE s.id = rolled.id AND s.is_summary""", projectId);
    }
}
