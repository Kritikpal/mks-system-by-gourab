package com.dam.demo;

import com.dam.task.TaskTree;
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

    /** A work item; from and to are days relative to today. A milestone has only a date (from). */
    private record Leaf(String name, int from, int to, double qty, String unit, double done, boolean milestone) {
        static Leaf work(String name, int from, int to, double qty, String unit, double done) {
            return new Leaf(name, from, to, qty, unit, done, false);
        }

        static Leaf milestone(String name, int at) {
            return new Leaf(name, at, at, 0, "", 0, true);
        }
    }

    private record Phase(String name, List<Leaf> leaves) {}

    private final JdbcClient db;
    private final PasswordEncoder passwords;
    private final TaskTree tree;

    DemoDataSeeder(JdbcClient db, PasswordEncoder passwords, TaskTree tree) {
        this.db = db;
        this.passwords = passwords;
        this.tree = tree;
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

        seed("Hirakud Spillway Rehabilitation", "ACTIVE", -90, List.of(v1, v2), List.of(e1, e2), List.of(
                new Phase("SURVEY & COFFERDAM WORKS", List.of(
                        Leaf.work("Bathymetric & upstream bed survey", -90, -66, 100, "Ha", 100),
                        Leaf.work("Sheet pile cofferdam driving", -64, -20, 1200, "Sqm", 950),
                        Leaf.work("Dewatering & silt excavation", -19, 10, 3500, "Cum", 1800))),
                new Phase("SPILLWAY CONCRETE & GATES", List.of(
                        Leaf.work("High-strength M40 apron concreting", -10, 45, 2400, "Cum", 600),
                        Leaf.work("Radial gate trunnion & seal replacement", 20, 95, 12, "Nos", 0),
                        Leaf.milestone("Spillway commissioning test", 120)))));

        seed("Rengali Barrage & Canal Headworks", "ACTIVE", -75, List.of(v2, v3), List.of(e2, e3), List.of(
                new Phase("FOUNDATION & CUTOFF WALL", List.of(
                        Leaf.work("Rock anchor drilling & grouting", -75, -36, 800, "Rmt", 800),
                        Leaf.work("Diaphragm cutoff wall concreting", -34, -6, 1500, "Sqm", 1100),
                        Leaf.work("Barrage pier shuttering & reinforcement", -4, 25, 420, "MT", 190))),
                new Phase("HEAD REGULATOR & EMBANKMENT", List.of(
                        Leaf.work("Canal head regulator hoist erection", 10, 85, 8, "Sets", 0),
                        Leaf.work("Riprap & stone pitching protection", 60, 150, 5000, "Cum", 0)))));

        seed("Indravati Cofferdam & Intake Tunnel", "PLANNING", -60, List.of(v1, v3), List.of(e1, e3), List.of(
                new Phase("DIVERSION & TUNNEL EXCAVATION", List.of(
                        Leaf.work("Approach channel rock blasting", -60, -26, 4800, "Cum", 4800),
                        Leaf.work("Intake tunnel heading & benching", -24, -4, 320, "Rmt", 210),
                        Leaf.work("Shotcrete & steel rib support", -2, 60, 1800, "Sqm", 450))),
                new Phase("INTAKE STRUCTURE & TRASH RACK", List.of(
                        Leaf.work("Intake bellmouth RCC lining", 40, 120, 1950, "Cum", 0),
                        Leaf.work("Trash rack & stoplog gate installation", 115, 180, 6, "Units", 0)))));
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

    private void seed(String title, String status, int startDay, List<Long> vendors, List<Long> engineers,
            List<Phase> phases) {
        boolean exists = db.sql("SELECT count(*) FROM project WHERE title = :t").param("t", title)
                .query(Long.class).single() > 0;
        if (exists) {
            return;
        }
        LocalDateTime today = LocalDateTime.now().withHour(9).withMinute(0).withSecond(0).withNano(0);
        long project = db.sql("INSERT INTO project (title, status, start_date) VALUES (:t, :s, :d) RETURNING id")
                .param("t", title).param("s", status).param("d", today.plusDays(startDay)).query(Long.class).single();
        for (long user : concat(vendors, engineers)) {
            db.sql("INSERT INTO user_project (user_id, project_id) VALUES (:u, :p) ON CONFLICT DO NOTHING")
                    .param("u", user).param("p", project).update();
        }
        int leafCount = 0;
        for (int p = 0; p < phases.size(); p++) {
            long phase = insert(project, null, p, phases.get(p).name(), null, null, false, 0, "", 0, null);
            List<Leaf> leaves = phases.get(p).leaves();
            for (int i = 0; i < leaves.size(); i++) {
                Leaf leaf = leaves.get(i);
                Long assignee = leaf.milestone() ? null : vendors.get(leafCount++ % vendors.size());
                insert(project, phase, i, leaf.name(), today.plusDays(leaf.from()), today.plusDays(leaf.to()),
                        leaf.milestone(), leaf.qty(), leaf.unit(), leaf.done(), assignee);
            }
        }
        tree.refresh(project);
    }

    private long insert(long project, Long parent, int position, String name, LocalDateTime start,
            LocalDateTime finish, boolean milestone, double qty, String unit, double done, Long assignee) {
        BigDecimal days = start == null ? null
                : BigDecimal.valueOf(java.time.temporal.ChronoUnit.DAYS.between(start.toLocalDate(),
                        finish.toLocalDate()) + (milestone ? 0 : 1));
        return db.sql("""
                INSERT INTO task (project_id, parent_id, position, name, is_milestone, start, finish, duration_days,
                                  qty, unit, done_qty, assignee_id)
                VALUES (:project, :parent, :pos, :name, :milestone, :start,
                        CASE WHEN :milestone THEN :start ELSE :finish END, :days,
                        CASE WHEN :milestone THEN 0 ELSE :qty END, CASE WHEN :milestone THEN '' ELSE :unit END,
                        CASE WHEN :milestone THEN 0 ELSE :done END, CASE WHEN :milestone THEN NULL ELSE :assignee END)
                RETURNING id""")
                .param("project", project).param("parent", parent).param("pos", position).param("name", name)
                .param("milestone", milestone).param("start", start).param("finish", finish).param("days", days)
                .param("qty", BigDecimal.valueOf(qty)).param("unit", unit).param("done", BigDecimal.valueOf(done))
                .param("assignee", assignee).query(Long.class).single();
    }

    private static List<Long> concat(List<Long> a, List<Long> b) {
        return java.util.stream.Stream.concat(a.stream(), b.stream()).toList();
    }
}
