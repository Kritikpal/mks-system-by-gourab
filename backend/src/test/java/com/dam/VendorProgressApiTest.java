package com.dam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import com.dam.notification.EmailNotifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/** Runs against the configured database; every change is rolled back. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class VendorProgressApiTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired PasswordEncoder passwords;
    @MockitoBean EmailNotifier notifier;
    @Value("${app.admin.email}") String adminEmail;
    @Value("${app.admin.password}") String adminPassword;

    private String logIn(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.token");
    }

    private ResultActions report(String token, long task, String body) throws Exception {
        return mvc.perform(multipart("/api/vendor/tasks/" + task + "/progress")
                .file(new MockMultipartFile("data", "", "application/json", body.getBytes()))
                .file(new MockMultipartFile("files", "site.jpg", "image/jpeg", new byte[] {1, 2, 3}))
                .header("Authorization", token));
    }

    private long user(String role, String email, String password) {
        return insert("INSERT INTO app_user (name, email, password_hash, role) VALUES (?, ?, ?, ?)",
                role, email, passwords.encode(password), role);
    }

    private ResultActions decide(String token, long update, String action, String body) throws Exception {
        return mvc.perform(post("/api/engineer/progress/" + update + "/" + action).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long insert(String sql, Object... args) {
        return db.queryForObject(sql + " RETURNING id", Long.class, args);
    }

    /** Assigned to the project's first vendor, if it has one. */
    private long task(long project, int uniqueId, boolean summary) {
        return insert("""
                INSERT INTO task (project_id, wbs, outline_level, name, is_summary, qty, unit, assignee_id)
                VALUES (?, '1', 1, 'task', ?, 100, 'Cum', (SELECT min(up.user_id) FROM user_project up
                    JOIN app_user u ON u.id = up.user_id WHERE up.project_id = ? AND u.role = 'VENDOR'))""",
                project, summary, project);
    }

    @Test
    void onlyTheTasksOwnEngineerReviewsItWhenOneIsAssigned() throws Exception {
        String password = UUID.randomUUID().toString();
        String vendorEmail = UUID.randomUUID() + "@example.com";
        String ownEmail = UUID.randomUUID() + "@example.com";
        String otherEmail = UUID.randomUUID() + "@example.com";
        long vendor = user("VENDOR", vendorEmail, password);
        long own = user("ENGINEER", ownEmail, password);
        long other = user("ENGINEER", otherEmail, password);
        long project = insert("INSERT INTO project (title) VALUES ('p')");
        for (long member : new long[] {vendor, own, other}) {
            db.update("INSERT INTO user_project VALUES (?, ?)", member, project);
        }
        long leaf = task(project, 1, false);
        db.update("UPDATE task SET engineer_id = ? WHERE id = ?", own, leaf);
        String ownToken = logIn(ownEmail, password);
        String otherToken = logIn(otherEmail, password);

        int update = JsonPath.read(report(logIn(vendorEmail, password), leaf, "{\"doneQty\":10}")
                .andReturn().getResponse().getContentAsString(), "$.id");

        // Another engineer of the same project neither sees nor decides it.
        mvc.perform(get("/api/engineer/progress?status=PENDING").header("Authorization", otherToken))
                .andExpect(jsonPath("$.length()").value(0));
        decide(otherToken, update, "approve", "{}").andExpect(status().isNotFound());
        mvc.perform(get("/api/engineer/progress?status=PENDING").header("Authorization", ownToken))
                .andExpect(jsonPath("$.length()").value(1));
        decide(ownToken, update, "approve", "{}").andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void engineerApprovesOrRejectsVendorProgress() throws Exception {
        String vendorEmail = UUID.randomUUID() + "@example.com";
        String engineerEmail = UUID.randomUUID() + "@example.com";
        String outsiderEmail = UUID.randomUUID() + "@example.com";
        String password = UUID.randomUUID().toString();
        long vendor = user("VENDOR", vendorEmail, password);
        long engineer = user("ENGINEER", engineerEmail, password);
        user("ENGINEER", outsiderEmail, password);
        long project = insert("INSERT INTO project (title) VALUES ('p')");
        db.update("INSERT INTO user_project VALUES (?, ?)", vendor, project);
        db.update("INSERT INTO user_project VALUES (?, ?)", engineer, project);
        long leaf = task(project, 1, false);
        String vendorToken = logIn(vendorEmail, password);
        String engineerToken = logIn(engineerEmail, password);
        String outsiderToken = logIn(outsiderEmail, password);

        String body = report(vendorToken, leaf,
                "{\"doneQty\":40,\"actualStart\":\"2026-02-01T08:00:00\"}")
                .andReturn().getResponse().getContentAsString();
        int first = JsonPath.read(body, "$.id");
        verify(notifier).progressReported(first); // the engineers are told about the new report
        int file = JsonPath.read(body, "$.attachments[0].id");

        mvc.perform(get("/api/engineer/progress?status=PENDING").header("Authorization", engineerToken))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].taskName").value("task"));
        mvc.perform(get("/api/engineer/progress?status=BOGUS").header("Authorization", engineerToken))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/engineer/progress").header("Authorization", outsiderToken))
                .andExpect(jsonPath("$.length()").value(0));
        decide(outsiderToken, first, "approve", "{}").andExpect(status().isNotFound());
        mvc.perform(get("/api/engineer/progress").header("Authorization", vendorToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/engineer/progress/" + first + "/attachments/" + file)
                        .header("Authorization", engineerToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .bytes(new byte[] {1, 2, 3}));
        mvc.perform(get("/api/engineer/progress/" + first + "/attachments/" + file)
                .header("Authorization", outsiderToken)).andExpect(status().isNotFound());

        decide(engineerToken, first, "approve", "{\"remark\":\"checked\"}")
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.applied").value(true))
                .andExpect(jsonPath("$.reviewedBy").value("ENGINEER"));
        assertEquals(40, db.queryForObject("SELECT percent_complete FROM task WHERE id = ?", Integer.class, leaf));
        assertEquals("MOBILE", db.queryForObject("SELECT progress_source FROM task WHERE id = ?", String.class, leaf));
        verify(notifier).progressApproved(first); // the vendor is told
        decide(engineerToken, first, "approve", "{}").andExpect(status().isConflict());
        verify(notifier, times(1)).progressApproved(first); // a refused second approval sends nothing

        // Progress is additive: a second update of 20 takes the task from 40 to 60.
        int second = JsonPath.read(report(vendorToken, leaf, "{\"doneQty\":20}")
                .andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(get("/api/engineer/progress?status=PENDING").header("Authorization", engineerToken))
                .andExpect(jsonPath("$[0].oldDoneQty").value(40.0)).andExpect(jsonPath("$[0].doneQty").value(20.0))
                .andExpect(jsonPath("$[0].taskQty").value(100.0));
        decide(engineerToken, second, "approve", "").andExpect(jsonPath("$.applied").value(true));
        assertEquals(60, db.queryForObject("SELECT percent_complete FROM task WHERE id = ?", Integer.class, leaf));
        assertEquals(60, db.queryForObject("SELECT done_qty FROM task WHERE id = ?", Integer.class, leaf));
        // A rejection needs a reason and leaves the task alone.
        report(vendorToken, leaf, "{\"doneQty\":41}").andExpect(status().isBadRequest()); // only 40 remain
        int bad = JsonPath.read(report(vendorToken, leaf, "{\"doneQty\":30}")
                .andReturn().getResponse().getContentAsString(), "$.id");
        decide(engineerToken, bad, "reject", "{}").andExpect(status().isBadRequest());
        decide(engineerToken, bad, "reject", "{\"remark\":\"photo does not match\"}")
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.reviewRemark").value("photo does not match"));
        assertEquals(60, db.queryForObject("SELECT percent_complete FROM task WHERE id = ?", Integer.class, leaf));
        mvc.perform(get("/api/vendor/tasks/" + leaf + "/progress").header("Authorization", vendorToken))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[?(@.status=='REJECTED')].reviewRemark").value("photo does not match"));
    }

    /** Planned dates drive delays and planned vs actual, so what a vendor reports must never move them. */
    @Test
    void approvalKeepsPlannedDatesAndStoresActualOnes() throws Exception {
        String vendorEmail = UUID.randomUUID() + "@example.com";
        String engineerEmail = UUID.randomUUID() + "@example.com";
        String password = UUID.randomUUID().toString();
        long project = insert("INSERT INTO project (title) VALUES ('p')");
        db.update("INSERT INTO user_project VALUES (?, ?)", user("VENDOR", vendorEmail, password), project);
        db.update("INSERT INTO user_project VALUES (?, ?)", user("ENGINEER", engineerEmail, password), project);
        long leaf = task(project, 1, false);
        db.update("UPDATE task SET start = '2026-01-10', finish = '2026-01-20' WHERE id = ?", leaf);
        String vendorToken = logIn(vendorEmail, password);
        String engineerToken = logIn(engineerEmail, password);

        int first = JsonPath.read(report(vendorToken, leaf, "{\"doneQty\":40,\"actualStart\":\"2026-02-01T08:00:00\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        decide(engineerToken, first, "approve", "{}").andExpect(status().isOk());
        assertDates(leaf, "2026-01-10 00:00:00", "2026-01-20 00:00:00", "2026-02-01 08:00:00", null);

        // Checked against the actual start, not the planned one, which is earlier.
        report(vendorToken, leaf, "{\"doneQty\":60,\"actualFinish\":\"2026-01-25T17:00:00\"}")
                .andExpect(status().isBadRequest());
        // A later report without a start keeps the one already recorded; the finish stays in the log until 100%.
        int middle = JsonPath.read(report(vendorToken, leaf, "{\"doneQty\":20,\"actualFinish\":\"2026-02-09T17:00:00\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        decide(engineerToken, middle, "approve", "{}").andExpect(status().isOk());
        assertDates(leaf, "2026-01-10 00:00:00", "2026-01-20 00:00:00", "2026-02-01 08:00:00", null);
        // The update that reaches 100% stores its finish date on the task.
        int last = JsonPath.read(report(vendorToken, leaf, "{\"doneQty\":40,\"actualFinish\":\"2026-02-15T17:00:00\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        decide(engineerToken, last, "approve", "{}").andExpect(status().isOk());
        assertDates(leaf, "2026-01-10 00:00:00", "2026-01-20 00:00:00", "2026-02-01 08:00:00", "2026-02-15 17:00:00");
        assertEquals("2026-01-20 00:00:00",
                db.queryForObject("SELECT finish_date::text FROM project WHERE id = ?", String.class, project));
    }

    private void assertDates(long task, String start, String finish, String actualStart, String actualFinish) {
        Map<String, Object> row = db.queryForMap("""
                SELECT start::text AS s, finish::text AS f, actual_start::text AS "as", actual_finish::text AS af
                FROM task WHERE id = ?""", task);
        assertEquals(Arrays.asList(start, finish, actualStart, actualFinish),
                Arrays.asList(row.get("s"), row.get("f"), row.get("as"), row.get("af")));
    }

    @Test
    void vendorWorksOnlyOnMappedProjects() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        String password = UUID.randomUUID().toString();
        long vendor = insert("INSERT INTO app_user (name, email, password_hash, role) VALUES ('V', ?, ?, 'VENDOR')",
                email, passwords.encode(password));
        long mine = insert("INSERT INTO project (title) VALUES ('mine')");
        long other = insert("INSERT INTO project (title) VALUES ('other')");
        db.update("INSERT INTO user_project VALUES (?, ?)", vendor, mine);
        long leaf = task(mine, 1, false);
        long summary = task(mine, 2, true);
        long hidden = task(other, 1, false);
        String token = logIn(email, password);

        mvc.perform(get("/api/vendor/projects").header("Authorization", token))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("mine"));
        mvc.perform(get("/api/vendor/projects/" + mine + "/tasks").header("Authorization", token))
                .andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/vendor/projects/" + other + "/tasks").header("Authorization", token))
                .andExpect(status().isNotFound());
        report(token, hidden, "{\"doneQty\":10}").andExpect(status().isNotFound());
        // Another vendor on the same project may see the plan but not report on this vendor's task.
        String otherEmail = UUID.randomUUID() + "@example.com";
        long otherVendor = insert("INSERT INTO app_user (name, email, password_hash, role) VALUES ('W', ?, ?, 'VENDOR')",
                otherEmail, passwords.encode(password));
        db.update("INSERT INTO user_project VALUES (?, ?)", otherVendor, mine);
        String otherToken = logIn(otherEmail, password);
        report(otherToken, leaf, "{\"doneQty\":10}").andExpect(status().isNotFound());
        mvc.perform(get("/api/vendor/tasks/" + leaf + "/progress").header("Authorization", otherToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/vendor/tasks/" + hidden + "/progress").header("Authorization", token))
                .andExpect(status().isNotFound());

        report(token, summary, "{\"doneQty\":10}").andExpect(status().isBadRequest());
        report(token, leaf, "{\"doneQty\":101}").andExpect(status().isBadRequest());
        long noQty = task(mine, 3, false);
        db.update("UPDATE task SET qty = 0, unit = '' WHERE id = ?", noQty);
        report(token, noQty, "{\"doneQty\":1}").andExpect(status().isBadRequest());
        report(token, leaf, "{}").andExpect(status().isBadRequest());
        report(token, leaf, """
                {"doneQty":10,"actualStart":"2026-02-02T08:00:00","actualFinish":"2026-02-01T08:00:00"}""")
                .andExpect(status().isBadRequest());

        // An attachment is required.
        mvc.perform(multipart("/api/vendor/tasks/" + leaf + "/progress")
                .file(new MockMultipartFile("data", "", "application/json", "{\"doneQty\":5}".getBytes()))
                .header("Authorization", token)).andExpect(status().isBadRequest());

        // Reported progress waits for an engineer: the task itself does not change.
        report(token, leaf, "{\"doneQty\":40,\"actualStart\":\"2026-02-01T08:00:00\",\"remark\":\"ok\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.attachments.length()").value(1))
                .andExpect(jsonPath("$.attachments[0].fileName").value("site.jpg"));
        mvc.perform(get("/api/vendor/tasks/" + leaf + "/progress").header("Authorization", token))
                .andExpect(jsonPath("$.length()").value(1));
        // One pending request per task: a second report is refused until an engineer decides the first.
        report(token, leaf, "{\"doneQty\":50}").andExpect(status().isConflict());
        mvc.perform(get("/api/vendor/tasks/" + leaf + "/progress").header("Authorization", token))
                .andExpect(jsonPath("$.length()").value(1));
        assertEquals(0, db.queryForObject("SELECT percent_complete FROM task WHERE id = ?", Integer.class, leaf));
        assertEquals("MANUAL", db.queryForObject("SELECT progress_source FROM task WHERE id = ?", String.class, leaf));

        mvc.perform(get("/api/vendor/projects").header("Authorization", logIn(adminEmail, adminPassword)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/vendor/projects")).andExpect(status().isUnauthorized());

        db.update("DELETE FROM user_project WHERE user_id = ?", vendor);
        report(token, leaf, "{\"doneQty\":70}").andExpect(status().isNotFound());
    }
}
