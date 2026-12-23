package com.dam.demo;

import com.dam.task.TaskTree;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Seeds sample data on startup: 4 projects (one per status), each with about 730 WBS tasks over 8 months to 1.3 years,
 * plus 50 vendors and 20 engineers. Every project gets its own slice of vendors and engineers, and every task has one
 * vendor and one engineer. Progress is generated from each project's as-of day, so the data looks like real work.
 * Idempotent: skips any user (by email) or project (by title) that already exists.
 */
@Component
@ConditionalOnProperty(name = "app.demo-data.enabled", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {

    private static final String PASSWORD = "Password@123";
    private static final int PHASES = 8;
    private static final int WORK_PACKAGES = 9;
    private static final int ACTIVITIES = 9;
    /** Vendors [bounds[k], bounds[k+1]) work on project k; the bounds cover all 50 vendors once. */
    private static final int[] VENDOR_BOUNDS = {0, 13, 26, 37, 50};
    /** Five engineers per project, so each engineer works on exactly one project. */
    private static final int ENGINEERS_PER_PROJECT = 5;

    private static final String[] WORK_PACKAGE_NAMES = {
        "Survey & layout", "Excavation & dewatering", "Reinforcement fixing", "Concrete pouring",
        "Formwork & shuttering", "Steel fabrication & erection", "Embedded parts & anchors",
        "Testing & quality checks", "Cleaning & restoration"};
    private static final String[] UNITS = {"Cum", "Sqm", "Rmt", "MT", "Nos", "Sets", "Job"};
    private static final String[] VENDOR_PREFIXES = {
        "Kalinga", "Mahanadi", "Hirakud", "Bhubaneswar", "Cuttack", "Puri", "Sambalpur", "Ganjam", "Koraput",
        "Balasore", "Jajpur", "Angul", "Talcher", "Rourkela", "Bargarh", "Dhenkanal", "Kendrapara", "Khurda",
        "Nayagarh", "Keonjhar", "Mayurbhanj", "Bolangir", "Kandhamal", "Sundargarh", "Jharsuguda"};
    private static final String[] VENDOR_SUFFIXES = {
        "Infra Works", "Civil Contractors", "Hydro Builders", "Construction Co.", "Engineering Pvt Ltd",
        "Earthworks", "Concrete Services", "Steel & Civil", "Power Projects", "Builders"};
    private static final String[] ENGINEER_NAMES = {
        "Er. Rajesh Panda", "Er. Subhashree Das", "Er. Bikash Mohanty", "Er. Priyanka Sahoo", "Er. Anil Behera",
        "Er. Sanjay Nayak", "Er. Ipsita Rout", "Er. Debasish Swain", "Er. Manoj Pradhan", "Er. Sasmita Jena",
        "Er. Pradeep Patra", "Er. Lipika Biswal", "Er. Tapan Dash", "Er. Sudhanshu Mishra", "Er. Madhusmita Acharya",
        "Er. Ranjan Parida", "Er. Jyotirmayee Sethi", "Er. Ashok Kar", "Er. Biswajit Tripathy", "Er. Namita Mallick"};

    /**
     * A sample project. startDay and spanDays are relative to today; asOfDay is the day the progress was recorded
     * (a project on hold stopped at asOfDay, so nothing after it has started).
     */
    private record Plan(String title, String status, int startDay, int spanDays, int asOfDay, String[] phases) {}

    private static final List<Plan> PLANS = List.of(
            new Plan("Mahanadi Barrage Gate Modernisation", "ACTIVE", -170, 420, 0, new String[] {
                "SITE MOBILISATION & SURVEY", "COFFERDAM & DIVERSION", "PIER & FOUNDATION WORKS",
                "GATE FABRICATION", "GATE INSTALLATION", "HOIST & ELECTRICALS", "TESTING & COMMISSIONING",
                "DEMOBILISATION & HANDOVER"}),
            new Plan("Kuakhai Canal Lining Rehabilitation", "COMPLETED", -330, 270, 0, new String[] {
                "MOBILISATION", "CANAL DEWATERING", "DESILTING & GRADING", "LINING CONCRETE", "JOINT SEALING",
                "DRAINAGE WORKS", "CROSS-DRAINAGE STRUCTURES", "FINISHING & CLOSEOUT"}),
            new Plan("Indravati Intake Tunnel & Head Works", "ON_HOLD", -200, 460, -60, new String[] {
                "ENABLING WORKS", "PORTAL & ADIT EXCAVATION", "TUNNEL SUPPORT", "LINING & GROUTING",
                "INTAKE STRUCTURE", "TRASH RACK & GATES", "HYDRO-MECHANICAL FIT-OUT", "TRIAL RUN"}),
            new Plan("Hirakud Left Bank Embankment Raising", "PLANNING", 20, 250, 0, new String[] {
                "LAND & PERMITS", "ALIGNMENT SURVEY", "BORROW AREA DEVELOPMENT", "EARTHWORK & COMPACTION",
                "REVETMENT & PITCHING", "CULVERTS & SLUICES", "ROAD ACCESS", "QUALITY & HANDOVER"}));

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
        String hash = passwords.encode(PASSWORD);

        List<Long> vendors = new ArrayList<>();
        for (int i = 0; i < VENDOR_BOUNDS[VENDOR_BOUNDS.length - 1]; i++) {
            String name = VENDOR_PREFIXES[i % VENDOR_PREFIXES.length] + " " + VENDOR_SUFFIXES[i % VENDOR_SUFFIXES.length];
            vendors.add(ensureUser(name, "vendor%02d@dam.local".formatted(i + 1), "9100%06d".formatted(i + 1), hash,
                    "VENDOR"));
        }
        List<Long> engineers = new ArrayList<>();
        for (int i = 0; i < ENGINEER_NAMES.length; i++) {
            engineers.add(ensureUser(ENGINEER_NAMES[i], "engineer%02d@dam.local".formatted(i + 1),
                    "9200%06d".formatted(i + 1), hash, "ENGINEER"));
        }

        for (int k = 0; k < PLANS.size(); k++) {
            List<Long> projectVendors = vendors.subList(VENDOR_BOUNDS[k], VENDOR_BOUNDS[k + 1]);
            List<Long> projectEngineers = engineers.subList(k * ENGINEERS_PER_PROJECT,
                    (k + 1) * ENGINEERS_PER_PROJECT);
            seed(PLANS.get(k), projectVendors, projectEngineers, new Random(7 + k));
        }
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

    private void seed(Plan plan, List<Long> vendors, List<Long> engineers, Random rnd) {
        boolean exists = db.sql("SELECT count(*) FROM project WHERE title = :t").param("t", plan.title())
                .query(Long.class).single() > 0;
        if (exists) {
            return;
        }
        LocalDateTime today = LocalDateTime.now().withHour(9).withMinute(0).withSecond(0).withNano(0);
        long project = db.sql("INSERT INTO project (title, status, start_date) VALUES (:t, :s, :d) RETURNING id")
                .param("t", plan.title()).param("s", plan.status()).param("d", today.plusDays(plan.startDay()))
                .query(Long.class).single();
        for (long vendor : vendors) {
            addMember(vendor, project, false);
        }
        for (int i = 0; i < engineers.size(); i++) {
            addMember(engineers.get(i), project, i == 0);
        }

        int leaves = PHASES * WORK_PACKAGES * ACTIVITIES;
        int leaf = 0;
        for (int p = 0; p < plan.phases().length; p++) {
            long phase = insert(project, null, p, plan.phases()[p], null, null, 0, "", 0, null, null);
            for (int w = 0; w < WORK_PACKAGES; w++) {
                long wp = insert(project, phase, w, WORK_PACKAGE_NAMES[w], null, null, 0, "", 0, null, null);
                int team = p * WORK_PACKAGES + w;
                long vendor = vendors.get(team % vendors.size());
                long engineer = engineers.get(team % engineers.size());
                for (int a = 0; a < ACTIVITIES; a++, leaf++) {
                    int start = plan.startDay() + leaf * plan.spanDays() / leaves;
                    int finish = start + rnd.nextInt(4);
                    double qty = 50 + rnd.nextInt(4950);
                    double done = Math.round(qty * progress(plan, start, finish, rnd));
                    insert(project, wp, a, WORK_PACKAGE_NAMES[w] + " - section " + (a + 1),
                            today.plusDays(start), today.plusDays(finish), qty,
                            UNITS[rnd.nextInt(UNITS.length)], done, vendor, engineer);
                }
            }
        }
        tree.refresh(project);
    }

    /**
     * Share of a leaf's quantity done by the plan's as-of day. A few finished leaves lag behind,
     * so they stay late, and a leaf in progress gets a share of its window that is roughly on pace.
     */
    private static double progress(Plan plan, int start, int finish, Random rnd) {
        if (plan.status().equals("COMPLETED")) {
            return 1;
        }
        if (start > plan.asOfDay()) {
            return 0;
        }
        if (finish <= plan.asOfDay()) {
            return 0.85 + 0.15 * rnd.nextDouble();
        }
        double elapsed = (plan.asOfDay() - start + 1.0) / (finish - start + 1.0);
        return Math.min(0.95, elapsed * (0.7 + 0.4 * rnd.nextDouble()));
    }

    private void addMember(long user, long project, boolean lead) {
        db.sql("INSERT INTO user_project (user_id, project_id, is_lead) VALUES (:u, :p, :lead) ON CONFLICT DO NOTHING")
                .param("u", user).param("p", project).param("lead", lead).update();
    }

    private long insert(long project, Long parent, int position, String name, LocalDateTime start,
            LocalDateTime finish, double qty, String unit, double done, Long vendor, Long engineer) {
        BigDecimal days = start == null ? null
                : BigDecimal.valueOf(java.time.temporal.ChronoUnit.DAYS.between(start.toLocalDate(),
                        finish.toLocalDate()) + 1);
        return db.sql("""
                INSERT INTO task (project_id, parent_id, position, name, start, finish, duration_days,
                                  qty, unit, done_qty, assignee_id, engineer_id)
                VALUES (:project, :parent, :pos, :name, :start, :finish, :days, :qty, :unit, :done, :vendor, :engineer)
                RETURNING id""")
                .param("project", project).param("parent", parent).param("pos", position).param("name", name)
                .param("start", start).param("finish", finish).param("days", days)
                .param("qty", BigDecimal.valueOf(qty)).param("unit", unit).param("done", BigDecimal.valueOf(done))
                .param("vendor", vendor).param("engineer", engineer).query(Long.class).single();
    }
}
