package com.dam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** Runs against the configured database; every change is rolled back. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminTaskApiTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Value("${app.admin.email}") String adminEmail;
    @Value("${app.admin.password}") String adminPassword;

    private String admin() throws Exception {
        String login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(adminEmail, adminPassword)))
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(login, "$.token");
    }

    private ResultActions edit(String admin, String url, String body) throws Exception {
        MockHttpServletRequestBuilder request = put(url).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", admin);
        return mvc.perform(request);
    }

    private long insert(String sql, Object... args) {
        return db.queryForObject(sql + " RETURNING id", Long.class, args);
    }

    private long task(long project, int uniqueId, Long parent, boolean summary, int qty, int done) {
        return insert("""
                INSERT INTO task (project_id, parent_id, wbs, outline_level, name,
                                  is_summary, qty, unit, done_qty, start, finish)
                VALUES (?, ?, '1', 1, 'old', ?, ?, 'Cum', ?, '2026-01-01', '2026-01-10')""",
                project, parent, summary, qty, done);
    }

    @Test
    void searchFindsTasksOfEveryProjectByPartOfTheName() throws Exception {
        long project = insert("INSERT INTO project (title) VALUES ('Search project')");
        long found = insert("INSERT INTO task (project_id, wbs, name) VALUES (?, '9.9', 'Zyx% heading')", project);
        insert("INSERT INTO task (project_id, wbs, name) VALUES (?, '9.8', 'Zyxw other')", project);

        mvc.perform(get("/api/admin/tasks/search").param("q", " zyx% ").header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(found))
                .andExpect(jsonPath("$[0].projectTitle").value("Search project"));
        mvc.perform(get("/api/admin/tasks/search").param("q", " ").header("Authorization", admin()))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/admin/tasks/search").param("q", "zyx")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminEditsTaskAndProgressIsRecalculated() throws Exception {
        String admin = admin();
        long project = insert("INSERT INTO project (title) VALUES ('p')");
        long summary = task(project, 1, null, true, 0, 0);
        long leaf = task(project, 2, summary, false, 100, 50);
        String url = "/api/admin/projects/" + project + "/tasks/" + leaf;

        // Raising the quantity changes the percent; the done quantity is kept.
        edit(admin, url, """
                {"name":" New name ","start":"2026-02-01T08:00:00","finish":"2026-02-05T17:00:00","qty":200,"unit":"Cum"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("New name"))
                .andExpect(jsonPath("$.qty").value(200))
                .andExpect(jsonPath("$.doneQty").value(50))
                .andExpect(jsonPath("$.percentComplete").value(25.0));
        assertEquals(0, new BigDecimal("25").compareTo(db.queryForObject(
                "SELECT percent_complete FROM task WHERE id = ?", BigDecimal.class, summary)), "summary rolls up");

        // Lowering the quantity below what is done caps the done quantity (so 100%).
        edit(admin, url, "{\"name\":\"x\",\"qty\":40,\"unit\":\"Cum\"}")
                .andExpect(jsonPath("$.doneQty").value(40)).andExpect(jsonPath("$.percentComplete").value(100.0));
    }

    @Test
    void invalidOrUnknownTaskEditsAreRefused() throws Exception {
        String admin = admin();
        long project = insert("INSERT INTO project (title) VALUES ('p')");
        long other = insert("INSERT INTO project (title) VALUES ('other')");
        long summary = task(project, 1, null, true, 0, 0);
        long leaf = task(project, 2, summary, false, 100, 0);
        String url = "/api/admin/projects/" + project + "/tasks/" + leaf;

        edit(admin, url, "{\"name\":\" \",\"qty\":1,\"unit\":\"\"}").andExpect(status().isBadRequest());
        edit(admin, url, "{\"name\":\"x\",\"qty\":-1,\"unit\":\"\"}").andExpect(status().isBadRequest());
        edit(admin, url, "{\"name\":\"x\",\"qty\":1,\"unit\":\"\",\"start\":\"2026-03-01T08:00:00\","
                + "\"finish\":\"2026-02-01T08:00:00\"}").andExpect(status().isBadRequest());
        // Wrong project or unknown task: 404.
        edit(admin, "/api/admin/projects/" + other + "/tasks/" + leaf, "{\"name\":\"x\",\"qty\":1,\"unit\":\"\"}")
                .andExpect(status().isNotFound());
        edit(admin, "/api/admin/projects/" + project + "/tasks/999999", "{\"name\":\"x\",\"qty\":1,\"unit\":\"\"}")
                .andExpect(status().isNotFound());
        // A summary task can be renamed, but its dates and quantity come from its subtasks.
        edit(admin, "/api/admin/projects/" + project + "/tasks/" + summary,
                "{\"name\":\"Phase\",\"qty\":5,\"unit\":\"Cum\",\"start\":\"2027-01-01T08:00:00\"}")
                .andExpect(jsonPath("$.name").value("Phase")).andExpect(jsonPath("$.qty").value(0));
        // Not an admin: refused.
        mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\",\"qty\":1,\"unit\":\"\"}"))
                .andExpect(status().isUnauthorized());
    }
}
