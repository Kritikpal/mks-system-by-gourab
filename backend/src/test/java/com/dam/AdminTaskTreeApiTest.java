package com.dam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/** Building a task tree through the admin API. Runs against the configured database; every change is rolled back. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminTaskTreeApiTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Value("${app.admin.email}") String adminEmail;
    @Value("${app.admin.password}") String adminPassword;

    private String token;
    private long project;

    private void signInWithNewProject() throws Exception {
        String login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(adminEmail, adminPassword)))
                .andReturn().getResponse().getContentAsString();
        token = "Bearer " + JsonPath.read(login, "$.token");
        project = db.queryForObject("INSERT INTO project (title) VALUES ('tree') RETURNING id", Long.class);
    }

    private String url(String suffix) {
        return "/api/admin/projects/" + project + "/tasks" + suffix;
    }

    private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
            String body) throws Exception {
        return mvc.perform(request.header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content(body == null ? "" : body));
    }

    /** Creates a task and returns its id. */
    private long create(String json) throws Exception {
        String response = send(post(url("")), json).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    /** The outline as "wbs name" lines in display order. */
    private List<String> outline() {
        return db.queryForList("SELECT wbs || ' ' || name FROM task WHERE project_id = ? ORDER BY seq", String.class,
                project);
    }

    @Test
    void createsNestedTasksAndNumbersThemInOrder() throws Exception {
        signInWithNewProject();
        long phase = create("{\"name\":\"Phase\"}");
        create("{\"name\":\"B\",\"parentId\":%d}".formatted(phase));
        create("{\"name\":\"A\",\"parentId\":%d,\"position\":0}".formatted(phase));
        create("{\"name\":\"Second phase\"}");

        assertEquals(List.of("1 Phase", "1.1 A", "1.2 B", "2 Second phase"), outline());
        send(get(url("")), null).andExpect(status().isOk()).andExpect(jsonPath("$[0].isSummary").value(true))
                .andExpect(jsonPath("$[1].wbs").value("1.1"));
    }

    @Test
    void summaryDatesAndProjectFinishAreDerivedFromTheTasks() throws Exception {
        signInWithNewProject();
        long phase = create("{\"name\":\"Phase\"}");
        create("{\"name\":\"A\",\"parentId\":%d,\"start\":\"2026-03-01T09:00:00\",\"durationDays\":5}".formatted(phase));
        create("{\"name\":\"B\",\"parentId\":%d,\"start\":\"2026-03-04T09:00:00\",\"finish\":\"2026-03-12T09:00:00\"}"
                .formatted(phase));

        send(get(url("")), null).andExpect(jsonPath("$[0].start").value("2026-03-01T09:00:00"))
                .andExpect(jsonPath("$[0].finish").value("2026-03-12T09:00:00"))
                .andExpect(jsonPath("$[0].durationDays").value(12.0))
                .andExpect(jsonPath("$[1].finish").value("2026-03-05T09:00:00"))
                .andExpect(jsonPath("$[1].durationDays").value(5.0));
        assertEquals(java.time.LocalDateTime.of(2026, 3, 12, 9, 0), db.queryForObject(
                "SELECT finish_date FROM project WHERE id = ?", java.time.LocalDateTime.class, project));
    }

    @Test
    void indentAndOutdentChangeTheParent() throws Exception {
        signInWithNewProject();
        create("{\"name\":\"One\"}");
        long two = create("{\"name\":\"Two\"}");
        long three = create("{\"name\":\"Three\"}");

        send(post(url("/" + two + "/indent")), null).andExpect(status().isOk());
        assertEquals(List.of("1 One", "1.1 Two", "2 Three"), outline());
        send(post(url("/" + three + "/indent")), null).andExpect(status().isOk());
        assertEquals(List.of("1 One", "1.1 Two", "1.2 Three"), outline());
        send(post(url("/" + two + "/outdent")), null).andExpect(status().isOk());
        assertEquals(List.of("1 One", "1.1 Three", "2 Two"), outline());

        long first = db.queryForObject("SELECT id FROM task WHERE project_id = ? AND name = 'One'", Long.class, project);
        send(post(url("/" + first + "/indent")), null).andExpect(status().isConflict()); // nothing above it
        send(post(url("/" + first + "/outdent")), null).andExpect(status().isConflict()); // already top level
    }

    @Test
    void moveReordersAndReparentsButNeverUnderItself() throws Exception {
        signInWithNewProject();
        long a = create("{\"name\":\"A\"}");
        long b = create("{\"name\":\"B\"}");
        long c = create("{\"name\":\"C\"}");
        long child = create("{\"name\":\"Child\",\"parentId\":%d}".formatted(a));

        send(post(url("/" + a + "/move")), "{\"position\":2}").andExpect(status().isOk());
        assertEquals(List.of("1 B", "2 C", "3 A", "3.1 Child"), outline());
        send(post(url("/" + c + "/move")), "{\"parentId\":%d,\"position\":0}".formatted(b)).andExpect(status().isOk());
        assertEquals(List.of("1 B", "1.1 C", "2 A", "2.1 Child"), outline());

        send(post(url("/" + a + "/move")), "{\"parentId\":%d,\"position\":0}".formatted(child))
                .andExpect(status().isConflict());
        send(post(url("/" + a + "/move")), "{\"parentId\":%d,\"position\":0}".formatted(a))
                .andExpect(status().isConflict());
    }

    @Test
    void milestonesHaveNoDurationAndNoChildren() throws Exception {
        signInWithNewProject();
        long phase = create("{\"name\":\"Phase\"}");
        long gate = create(("{\"name\":\"Gate\",\"parentId\":%d,\"milestone\":true,"
                + "\"start\":\"2026-04-01T09:00:00\",\"finish\":\"2026-05-01T09:00:00\"}").formatted(phase));

        send(get(url("")), null).andExpect(jsonPath("$[1].isMilestone").value(true))
                .andExpect(jsonPath("$[1].finish").value("2026-04-01T09:00:00"))
                .andExpect(jsonPath("$[1].durationDays").value(0.0));
        send(post(url("")), "{\"name\":\"Under milestone\",\"parentId\":%d}".formatted(gate))
                .andExpect(status().isConflict());
    }

    @Test
    void aTaskWithReportedProgressCannotTakeAMovedTask() throws Exception {
        signInWithNewProject();
        long leaf = create("{\"name\":\"Leaf\",\"qty\":10,\"unit\":\"Cum\"}");
        long other = create("{\"name\":\"Other\"}");
        long vendor = db.queryForObject("INSERT INTO app_user (name, email, password_hash, role) VALUES "
                + "('v', ?, 'x', 'VENDOR') RETURNING id", Long.class, UUID.randomUUID() + "@example.com");
        db.update("INSERT INTO progress_update (user_id, task_id, done_qty, percent_complete, recorded_at) "
                + "VALUES (?, ?, 1, 10, now())", vendor, leaf);

        // A moved task would not take over the reports, so they would be stranded on what becomes a summary.
        send(post(url("/" + other + "/move")), "{\"parentId\":%d,\"position\":0}".formatted(leaf))
                .andExpect(status().isConflict());
    }

    @Test
    void deleteRemovesTheWholeSubtreeAndNeedsForceWhenProgressWasReported() throws Exception {
        signInWithNewProject();
        long phase = create("{\"name\":\"Phase\"}");
        long leaf = create("{\"name\":\"Leaf\",\"parentId\":%d,\"qty\":10,\"unit\":\"Cum\"}".formatted(phase));
        create("{\"name\":\"Other\"}");
        long vendor = db.queryForObject("INSERT INTO app_user (name, email, password_hash, role) VALUES "
                + "('v', ?, 'x', 'VENDOR') RETURNING id", Long.class, UUID.randomUUID() + "@example.com");
        db.update("INSERT INTO progress_update (user_id, task_id, done_qty, percent_complete, recorded_at) "
                + "VALUES (?, ?, 1, 10, now())", vendor, leaf);

        send(delete(url("/" + phase)), null).andExpect(status().isConflict());
        send(delete(url("/" + phase + "?force=true")), null).andExpect(status().isNoContent());

        assertEquals(List.of("1 Other"), outline());
        assertEquals(0, db.queryForObject("SELECT count(*) FROM progress_update WHERE task_id = ?", Integer.class, leaf));
    }

    private long teamMember(String name, String role) {
        long id = db.queryForObject("INSERT INTO app_user (name, email, password_hash, role) VALUES (?, ?, 'x', ?) "
                + "RETURNING id", Long.class, name, UUID.randomUUID() + "@example.com", role);
        db.update("INSERT INTO user_project (user_id, project_id) VALUES (?, ?)", id, project);
        return id;
    }

    @Test
    void aNewTaskStartsWithTheTeamsFirstVendorAndEngineer() throws Exception {
        signInWithNewProject();
        create("{\"name\":\"Before the team\"}"); // no team yet: stays unassigned
        teamMember("Zeta Works", "VENDOR");
        teamMember("Alpha Builders", "VENDOR");
        teamMember("Er. Bose", "ENGINEER");

        send(post(url("")), "{\"name\":\"T\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.assigneeName").value("Alpha Builders"))
                .andExpect(jsonPath("$.engineerName").value("Er. Bose"));
        send(post(url("")), "{\"name\":\"M\",\"milestone\":true}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.assigneeId").doesNotExist());
        assertEquals(0, db.queryForObject("SELECT count(*) FROM task WHERE project_id = ? AND name = 'Before the team' "
                + "AND assignee_id IS NOT NULL", Integer.class, project));
    }

    @Test
    void theFirstSubtaskTakesOverItsParentsDatesQuantityAndPeople() throws Exception {
        signInWithNewProject();
        long vendor = teamMember("Acme Ltd", "VENDOR");
        long engineer = teamMember("Er. Test", "ENGINEER");
        long parent = create("""
                {"name":"Clear","start":"2026-12-22T08:00:00","finish":"2026-12-31T17:00:00","qty":500,"unit":"m2"}""");

        long child = create("{\"name\":\"Topsoil\",\"parentId\":%d}".formatted(parent));

        Map<String, Object> row = db.queryForMap("SELECT start, finish, qty, unit, assignee_id, engineer_id FROM task "
                + "WHERE id = ?", child);
        assertEquals("2026-12-22T08:00", row.get("start").toString().replace(" ", "T").substring(0, 16));
        assertEquals("2026-12-31T17:00", row.get("finish").toString().replace(" ", "T").substring(0, 16));
        assertEquals(0, new java.math.BigDecimal("500").compareTo((java.math.BigDecimal) row.get("qty")));
        assertEquals("m2", row.get("unit"));
        assertEquals(vendor, ((Number) row.get("assignee_id")).longValue());
        assertEquals(engineer, ((Number) row.get("engineer_id")).longValue());

        Map<String, Object> top = db.queryForMap("SELECT start, finish, qty, assignee_id, engineer_id FROM task "
                + "WHERE id = ?", parent);
        assertEquals(row.get("start"), top.get("start")); // the schedule is kept
        assertEquals(row.get("finish"), top.get("finish"));
        assertEquals(0, ((java.math.BigDecimal) top.get("qty")).signum());
        assertEquals(null, top.get("assignee_id"));
        send(put(url("/" + parent + "/assignment")), "{\"vendorId\":%d}".formatted(vendor))
                .andExpect(status().isConflict());
    }

    @Test
    void theFirstSubtaskTakesOverItsParentsProgressAndReports() throws Exception {
        signInWithNewProject();
        long vendor = teamMember("Acme Ltd", "VENDOR");
        long parent = create("""
                {"name":"Excavate","start":"2026-12-22T08:00:00","finish":"2026-12-31T17:00:00","qty":1000,"unit":"m3"}""");
        db.update("UPDATE task SET done_qty = 400, actual_start = '2026-12-22 09:00', status = 'IN_PROGRESS' "
                + "WHERE id = ?", parent);
        db.update("INSERT INTO progress_update (user_id, task_id, percent_complete, done_qty, recorded_at) "
                + "VALUES (?, ?, 10, 100, now())", vendor, parent); // still waiting for approval

        // The subtask cannot take its own quantity or be a milestone: the progress would be lost.
        send(post(url("")), "{\"name\":\"Pit\",\"parentId\":%d,\"qty\":5}".formatted(parent))
                .andExpect(status().isConflict());
        send(post(url("")), "{\"name\":\"Dug\",\"parentId\":%d,\"milestone\":true}".formatted(parent))
                .andExpect(status().isConflict());
        long child = create("{\"name\":\"Pit\",\"parentId\":%d}".formatted(parent));

        Map<String, Object> row = db.queryForMap(
                "SELECT done_qty, percent_complete, status, actual_start FROM task WHERE id = ?", child);
        assertEquals(0, new java.math.BigDecimal("400").compareTo((java.math.BigDecimal) row.get("done_qty")));
        assertEquals(0, new java.math.BigDecimal("40").compareTo((java.math.BigDecimal) row.get("percent_complete")));
        assertEquals("IN_PROGRESS", row.get("status"));
        assertNotNull(row.get("actual_start"));
        assertEquals(1, db.queryForObject("SELECT count(*) FROM progress_update WHERE task_id = ?", Integer.class, child));
        assertEquals(0, new java.math.BigDecimal("40").compareTo(db.queryForObject(
                "SELECT percent_complete FROM task WHERE id = ?", java.math.BigDecimal.class, parent)));
    }

    @Test
    void aMilestoneKeepsNoQuantityOrPeopleAndRecordsWhenItIsReached() throws Exception {
        signInWithNewProject();
        teamMember("Acme Ltd", "VENDOR");
        long task = create("""
                {"name":"Pour","start":"2027-01-01T08:00:00","finish":"2027-01-05T17:00:00","qty":40,"unit":"m3"}""");
        String toMilestone = """
                {"name":"Poured","milestone":true,"start":"2027-01-05T17:00:00","qty":40,"unit":"m3","status":"%s"}""";

        send(put(url("/" + task)), toMilestone.formatted("COMPLETED")).andExpect(status().isOk());
        Map<String, Object> row = db.queryForMap(
                "SELECT qty, assignee_id, finish = start AS one_day, actual_finish FROM task WHERE id = ?", task);
        assertEquals(0, ((java.math.BigDecimal) row.get("qty")).signum());
        assertEquals(null, row.get("assignee_id"));
        assertEquals(true, row.get("one_day"));
        Object reached = row.get("actual_finish");
        assertNotNull(reached);

        send(put(url("/" + task)), toMilestone.formatted("COMPLETED")).andExpect(status().isOk());
        assertEquals(reached, db.queryForObject("SELECT actual_finish FROM task WHERE id = ?", Object.class, task));

        send(put(url("/" + task)), toMilestone.formatted("NOT_STARTED")).andExpect(status().isOk());
        assertEquals(null, db.queryForObject("SELECT actual_finish FROM task WHERE id = ?", Object.class, task));
    }

    @Test
    void aTaskWithReportsCannotBecomeAMilestone() throws Exception {
        signInWithNewProject();
        long vendor = teamMember("Acme Ltd", "VENDOR");
        long task = create("{\"name\":\"Pour\",\"start\":\"2027-01-01T08:00:00\",\"qty\":40,\"unit\":\"m3\"}");
        db.update("INSERT INTO progress_update (user_id, task_id, percent_complete, done_qty, recorded_at) "
                + "VALUES (?, ?, 10, 4, now())", vendor, task);

        send(put(url("/" + task)), """
                {"name":"Pour","milestone":true,"start":"2027-01-01T08:00:00","qty":0,"unit":""}""")
                .andExpect(status().isConflict());
    }

    @Test
    void aCompletedMilestoneDoesNotCountAsWorkDone() throws Exception {
        signInWithNewProject();
        long parent = create("{\"name\":\"Phase\"}");
        create("""
                {"name":"Work","parentId":%d,"start":"2027-01-01T08:00:00","finish":"2027-01-10T17:00:00"}"""
                .formatted(parent));
        create("""
                {"name":"Handover","parentId":%d,"milestone":true,"start":"2027-01-10T17:00:00","status":"COMPLETED"}"""
                .formatted(parent));

        assertEquals(0, db.queryForObject("SELECT percent_complete FROM task WHERE id = ?", Integer.class, parent));
    }

    @Test
    void assignsOneVendorAndOneEngineerFromTheTeam() throws Exception {
        signInWithNewProject();
        long task = create("{\"name\":\"T\"}");
        long vendor = teamMember("Acme Ltd", "VENDOR");
        long engineer = teamMember("Er. Test", "ENGINEER");
        String assign = url("/" + task + "/assignment");

        send(put(assign), "{\"vendorId\":%d,\"engineerId\":%d}".formatted(vendor, engineer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeName").value("Acme Ltd"))
                .andExpect(jsonPath("$.engineerName").value("Er. Test"));
        // Roles must match, and both must be on this project's team.
        send(put(assign), "{\"vendorId\":%d}".formatted(engineer)).andExpect(status().isBadRequest());
        send(put(assign), "{\"engineerId\":%d}".formatted(vendor)).andExpect(status().isBadRequest());
        long outsider = db.queryForObject("INSERT INTO app_user (name, email, password_hash, role) VALUES "
                + "('Other', ?, 'x', 'VENDOR') RETURNING id", Long.class, UUID.randomUUID() + "@example.com");
        send(put(assign), "{\"vendorId\":%d}".formatted(outsider)).andExpect(status().isBadRequest());
        // Editing the task keeps who is assigned.
        send(put(url("/" + task)), "{\"name\":\"T2\",\"qty\":0,\"unit\":\"\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.engineerName").value("Er. Test"));
        send(put(assign), "{}").andExpect(status().isOk()).andExpect(jsonPath("$.assigneeId").doesNotExist());
    }

    @Test
    void invalidTasksAreRefused() throws Exception {
        signInWithNewProject();
        send(post(url("")), "{\"name\":\" \"}").andExpect(status().isBadRequest());
        send(post(url("")), "{\"name\":\"T\",\"status\":\"DONE\"}").andExpect(status().isBadRequest());
        send(post(url("")), "{\"name\":\"T\",\"durationDays\":0,\"start\":\"2026-01-01T09:00:00\"}")
                .andExpect(status().isBadRequest());
        send(post(url("")), "{\"name\":\"T\",\"parentId\":999999}").andExpect(status().isBadRequest());
        mvc.perform(post(url("")).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"T\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/admin/projects/999999/tasks").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"T\"}")).andExpect(status().isNotFound());
    }
}
