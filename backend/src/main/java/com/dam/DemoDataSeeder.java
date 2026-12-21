package com.dam;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Seeds 3 dam construction sample projects with WBS tasks, dummy vendors, and dummy engineers on startup.
 * Idempotent: skips any user (by email) or project (by title) that already exists.
 */
@Component
public class DemoDataSeeder implements ApplicationRunner {

    private final JdbcClient db;
    private final PasswordEncoder passwords;
    private final ProgressRollup rollup;

    DemoDataSeeder(JdbcClient db, PasswordEncoder passwords, ProgressRollup rollup) {
        this.db = db;
        this.passwords = passwords;
        this.rollup = rollup;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String hash = passwords.encode("Password@123");

        long v1 = ensureUser("Kalinga Infra Works", "vendor.kalinga@dam.local", "9000000101", hash, "VENDOR");
        long v2 = ensureUser("Mahanadi Civil Contractors", "vendor.mahanadi@dam.local", "9000000102", hash, "VENDOR");
        long v3 = ensureUser("Odisha Hydro Builders", "vendor.hydro@dam.local", "9000000103", hash, "VENDOR");

        long e1 = ensureUser("Er. Rajesh Panda", "eng.rajesh@dam.local", "9000000201", hash, "ENGINEER");
        long e2 = ensureUser("Er. Subhashree Das", "eng.subhashree@dam.local", "9000000202", hash, "ENGINEER");
        long e3 = ensureUser("Er. Bikash Mohanty", "eng.bikash@dam.local", "9000000203", hash, "ENGINEER");

        seedHirakudProject(List.of(v1, v2), List.of(e1, e2));
        seedRengaliProject(List.of(v2, v3), List.of(e2, e3));
        seedIndravatiProject(List.of(v1, v3), List.of(e1, e3));
    }

    private long ensureUser(String name, String email, String phone, String hash, String role) {
        return db.sql("SELECT id FROM app_user WHERE email = :email")
                .param("email", email)
                .query(Long.class)
                .optional()
                .orElseGet(() -> db.sql("""
                        INSERT INTO app_user (name, email, phone, password_hash, role, is_active)
                        VALUES (:name, :email, :phone, :hash, :role, true)
                        RETURNING id""")
                        .param("name", name)
                        .param("email", email)
                        .param("phone", phone)
                        .param("hash", hash)
                        .param("role", role)
                        .query(Long.class)
                        .single());
    }

    private Long createProjectIfMissing(String title, LocalDateTime start, LocalDateTime finish) {
        boolean exists = db.sql("SELECT count(*) FROM project WHERE title = :t")
                .param("t", title).query(Long.class).single() > 0;
        if (exists) {
            return null;
        }
        return db.sql("INSERT INTO project (title, start_date, finish_date) VALUES (:t, :s, :f) RETURNING id")
                .param("t", title).param("s", start).param("f", finish)
                .query(Long.class).single();
    }

    private void assignPeople(long projectId, List<Long> users) {
        for (long userId : users) {
            db.sql("INSERT INTO user_project (user_id, project_id) VALUES (:u, :p) ON CONFLICT DO NOTHING")
                    .param("u", userId).param("p", projectId).update();
        }
    }

    private long insertTask(long projectId, int mppId, Long parentId, String wbs, int level, String name,
            boolean summary, boolean milestone, LocalDateTime start, LocalDateTime finish,
            int days, double qty, String unit, double doneQty) {
        return db.sql("""
                INSERT INTO task (project_id, mpp_unique_id, mpp_id, parent_id, wbs, outline_level, name,
                                  is_summary, is_milestone, start, finish, duration_days, qty, unit, done_qty)
                VALUES (:pid, :uid, :mid, :parent, :wbs, :lvl, :name,
                        :sum, :mile, :s, :f, :days, :qty, :unit, :done)
                RETURNING id""")
                .param("pid", projectId)
                .param("uid", mppId)
                .param("mid", mppId)
                .param("parent", parentId)
                .param("wbs", wbs)
                .param("lvl", level)
                .param("name", name)
                .param("sum", summary)
                .param("mile", milestone)
                .param("s", start)
                .param("f", finish)
                .param("days", BigDecimal.valueOf(days))
                .param("qty", BigDecimal.valueOf(qty))
                .param("unit", unit)
                .param("done", BigDecimal.valueOf(doneQty))
                .query(Long.class)
                .single();
    }

    private void seedHirakudProject(List<Long> vendors, List<Long> engineers) {
        LocalDateTime now = LocalDateTime.now().withHour(9).withMinute(0).withSecond(0).withNano(0);
        Long pid = createProjectIfMissing("Hirakud Spillway Rehabilitation", now.minusDays(90), now.plusDays(120));
        if (pid == null) return;

        long p1 = insertTask(pid, 1, null, "1", 1, "SURVEY & COFFERDAM WORKS", true, false,
                now.minusDays(90), now.plusDays(10), 100, 0, "", 0);
        insertTask(pid, 2, p1, "1.1", 2, "Bathymetric & upstream bed survey", false, false,
                now.minusDays(90), now.minusDays(65), 25, 100, "Ha", 100);
        insertTask(pid, 3, p1, "1.2", 2, "Sheet pile cofferdam driving", false, false,
                now.minusDays(64), now.minusDays(20), 45, 1200, "Sqm", 950);
        insertTask(pid, 4, p1, "1.3", 2, "Dewatering & silt excavation", false, false,
                now.minusDays(19), now.plusDays(10), 30, 3500, "Cum", 1800);

        long p2 = insertTask(pid, 5, null, "2", 1, "SPILLWAY CONCRETE & GATES", true, false,
                now.minusDays(10), now.plusDays(120), 130, 0, "", 0);
        insertTask(pid, 6, p2, "2.1", 2, "High-strength M40 apron concreting", false, false,
                now.minusDays(10), now.plusDays(45), 55, 2400, "Cum", 600);
        insertTask(pid, 7, p2, "2.2", 2, "Radial gate trunnion & seal replacement", false, false,
                now.plusDays(20), now.plusDays(95), 75, 12, "Nos", 0);
        insertTask(pid, 8, p2, "2.3", 2, "Spillway commissioning test", false, true,
                now.plusDays(120), now.plusDays(120), 1, 1, "Lot", 0);

        assignPeople(pid, vendors);
        assignPeople(pid, engineers);
        rollup.recalculate(pid);
    }

    private void seedRengaliProject(List<Long> vendors, List<Long> engineers) {
        LocalDateTime now = LocalDateTime.now().withHour(9).withMinute(0).withSecond(0).withNano(0);
        Long pid = createProjectIfMissing("Rengali Barrage & Canal Headworks", now.minusDays(75), now.plusDays(150));
        if (pid == null) return;

        long p1 = insertTask(pid, 1, null, "1", 1, "FOUNDATION & CUTOFF WALL", true, false,
                now.minusDays(75), now.plusDays(25), 100, 0, "", 0);
        insertTask(pid, 2, p1, "1.1", 2, "Rock anchor drilling & grouting", false, false,
                now.minusDays(75), now.minusDays(35), 40, 800, "Rmt", 800);
        insertTask(pid, 3, p1, "1.2", 2, "Diaphragm cutoff wall concreting", false, false,
                now.minusDays(34), now.minusDays(5), 30, 1500, "Sqm", 1100);
        insertTask(pid, 4, p1, "1.3", 2, "Barrage pier shuttering & reinforcement", false, false,
                now.minusDays(4), now.plusDays(25), 30, 420, "MT", 190);

        long p2 = insertTask(pid, 5, null, "2", 1, "HEAD REGULATOR & EMBANKMENT", true, false,
                now.plusDays(10), now.plusDays(150), 140, 0, "", 0);
        insertTask(pid, 6, p2, "2.1", 2, "Canal head regulator hoist erection", false, false,
                now.plusDays(10), now.plusDays(85), 75, 8, "Sets", 0);
        insertTask(pid, 7, p2, "2.2", 2, "Riprap & stone pitching protection", false, false,
                now.plusDays(60), now.plusDays(150), 90, 5000, "Cum", 0);

        assignPeople(pid, vendors);
        assignPeople(pid, engineers);
        rollup.recalculate(pid);
    }

    private void seedIndravatiProject(List<Long> vendors, List<Long> engineers) {
        LocalDateTime now = LocalDateTime.now().withHour(9).withMinute(0).withSecond(0).withNano(0);
        Long pid = createProjectIfMissing("Indravati Cofferdam & Intake Tunnel", now.minusDays(60), now.plusDays(180));
        if (pid == null) return;

        long p1 = insertTask(pid, 1, null, "1", 1, "DIVERSION & TUNNEL EXCAVATION", true, false,
                now.minusDays(60), now.plusDays(60), 120, 0, "", 0);
        insertTask(pid, 2, p1, "1.1", 2, "Approach channel rock blasting", false, false,
                now.minusDays(60), now.minusDays(25), 35, 4800, "Cum", 4800);
        insertTask(pid, 3, p1, "1.2", 2, "Intake tunnel heading & benching", false, false,
                now.minusDays(24), now.minusDays(3), 21, 320, "Rmt", 210);
        insertTask(pid, 4, p1, "1.3", 2, "Shotcrete & steel rib support", false, false,
                now.minusDays(2), now.plusDays(60), 62, 1800, "Sqm", 450);

        long p2 = insertTask(pid, 5, null, "2", 1, "INTAKE STRUCTURE & TRASH RACK", true, false,
                now.plusDays(40), now.plusDays(180), 140, 0, "", 0);
        insertTask(pid, 6, p2, "2.1", 2, "Intake bellmouth RCC lining", false, false,
                now.plusDays(40), now.plusDays(120), 80, 1950, "Cum", 0);
        insertTask(pid, 7, p2, "2.2", 2, "Trash rack & stoplog gate installation", false, false,
                now.plusDays(115), now.plusDays(180), 65, 6, "Units", 0);

        assignPeople(pid, vendors);
        assignPeople(pid, engineers);
        rollup.recalculate(pid);
    }
}
