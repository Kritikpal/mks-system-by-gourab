package com.dam;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Runs against the configured database; every change is rolled back. */
@SpringBootTest
@Transactional
class ProgressRollupTest {

    @Autowired JdbcTemplate db;
    @Autowired ProgressRollup rollup;

    private long task(long project, int id, Long parent, boolean summary, int days, int qty, int done) {
        return db.queryForObject("""
                INSERT INTO task (project_id, mpp_unique_id, mpp_id, parent_id, wbs, outline_level, name,
                                  is_summary, duration_days, qty, unit, done_qty)
                VALUES (?, ?, ?, ?, '1', 1, 't', ?, ?, ?, ?, ?) RETURNING id""", Long.class,
                project, id, id, parent, summary, days, qty, qty > 0 ? "Cum" : "", done);
    }

    private BigDecimal percent(long id) {
        return db.queryForObject("SELECT percent_complete FROM task WHERE id = ?", BigDecimal.class, id);
    }

    @Test
    void leafIsDoneOverQtyAndSummaryIsDurationWeighted() {
        long project = db.queryForObject("INSERT INTO project (title) VALUES ('p') RETURNING id", Long.class);
        long top = task(project, 1, null, true, 0, 0, 0);
        long mid = task(project, 2, top, true, 0, 0, 0);
        long half = task(project, 3, mid, false, 10, 200, 100);   // 50% over 10 days
        long done = task(project, 4, mid, false, 30, 40, 40);     // 100% over 30 days
        long noQty = task(project, 5, top, false, 20, 0, 0);      // no quantity: stays 0% over 20 days
        long over = task(project, 6, top, false, 10, 10, 15);     // done above qty is capped at 100%

        rollup.recalculate(project);

        assertEquals(0, new BigDecimal("50").compareTo(percent(half)));
        assertEquals(0, new BigDecimal("100").compareTo(percent(done)));
        assertEquals(0, BigDecimal.ZERO.compareTo(percent(noQty)));
        assertEquals(0, new BigDecimal("100").compareTo(percent(over)));
        assertEquals(0, new BigDecimal("87.50").compareTo(percent(mid)));  // (50*10 + 100*30) / 40
        assertEquals(0, new BigDecimal("64.29").compareTo(percent(top)));  // 4500 / 70
    }

    @Test
    void percentFormulaMatchesSql() {
        assertEquals(0, new BigDecimal("33.33").compareTo(ProgressRollup.percent(new BigDecimal(1), new BigDecimal(3))));
        assertEquals(0, BigDecimal.ZERO.compareTo(ProgressRollup.percent(new BigDecimal(5), BigDecimal.ZERO)));
        assertEquals(0, new BigDecimal("100").compareTo(ProgressRollup.percent(new BigDecimal(9), new BigDecimal(3))));
    }
}
