package com.dam;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** Runs against the configured database; every change is rolled back. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class VendorApiTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Value("${app.admin.email}") String adminEmail;
    @Value("${app.admin.password}") String adminPassword;

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private String logIn(String username, String password) throws Exception {
        String body = mvc.perform(json(post("/api/auth/login"),
                        "{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.token");
    }

    @Test
    void adminManagesVendorsAndTheirProjects() throws Exception {
        String admin = logIn(adminEmail, adminPassword);
        String email = UUID.randomUUID() + "@example.com";
        String password = UUID.randomUUID().toString();
        String create = "{\"name\":\"Vendor\",\"email\":\"%s\",\"password\":\"%s\"}"
                .formatted(email.toUpperCase(), password);

        String body = mvc.perform(json(post("/api/admin/vendors"), create).header("Authorization", admin))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(body, "$.id");
        mvc.perform(json(post("/api/admin/vendors"), "{\"name\":\"V\",\"password\":\"%s\"}".formatted(password))
                .header("Authorization", admin)).andExpect(status().isBadRequest());

        Long project = db.queryForObject(
                "INSERT INTO project (title) VALUES ('test project') RETURNING id", Long.class);
        String assign = "/api/admin/projects/" + project + "/assignments";
        mvc.perform(json(put(assign), "{\"vendorIds\":[%d]}".formatted(id)).header("Authorization", admin))
                .andExpect(status().isOk());
        mvc.perform(json(put(assign), "{\"vendorIds\":[%d]}".formatted(id)).header("Authorization", admin))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin/vendors/" + id).header("Authorization", admin))
                .andExpect(jsonPath("$.projects.length()").value(1));

        // The list counts projects, waiting reports and the share sent by their due date.
        Long task = db.queryForObject("INSERT INTO task (project_id, wbs, name, assignee_id) VALUES (?, '1', 't', ?) RETURNING id",
                Long.class, project, id);
        String report = """
                INSERT INTO progress_update (user_id, task_id, percent_complete, recorded_at, received_at, due_date, status)
                VALUES (?, ?, 10, now(), now() - ?::interval, now() + ?::interval, ?)""";
        db.update(report, id, task, "1 day", "1 day", "PENDING");
        db.update(report, id, task, "2 days", "-5 days", "APPROVED");
        String row = "$[?(@.id == %d)]".formatted(id);
        mvc.perform(get("/api/admin/vendors").header("Authorization", admin))
                .andExpect(jsonPath(row + ".projects").value(1))
                .andExpect(jsonPath(row + ".pending").value(1))
                .andExpect(jsonPath(row + ".onTimePercent").value(50));
        db.update("DELETE FROM progress_update WHERE task_id = ?", task);
        db.update("DELETE FROM task WHERE id = ?", task);
        mvc.perform(json(put("/api/admin/projects/999999/assignments"), "{}").header("Authorization", admin))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/admin/vendors/" + id + "/projects/" + project).header("Authorization", admin))
                .andExpect(status().isNotFound());
        mvc.perform(json(put(assign), "{}").header("Authorization", admin)).andExpect(status().isOk());
        mvc.perform(get("/api/admin/vendors/" + id).header("Authorization", admin))
                .andExpect(jsonPath("$.projects.length()").value(0));

        String vendor = logIn(email, password);
        mvc.perform(get("/api/admin/vendors").header("Authorization", vendor)).andExpect(status().isForbidden());

        // Deactivating blocks the token the vendor already holds.
        mvc.perform(json(put("/api/admin/vendors/" + id),
                        "{\"name\":\"Vendor\",\"email\":\"%s\",\"active\":false}".formatted(email))
                .header("Authorization", admin)).andExpect(jsonPath("$.active").value(false));
        mvc.perform(get("/api/auth/me").header("Authorization", vendor)).andExpect(status().isUnauthorized());

        // These APIs never touch admin accounts.
        Long adminId = db.queryForObject("SELECT id FROM app_user WHERE email = ?", Long.class, adminEmail);
        mvc.perform(get("/api/admin/vendors/" + adminId).header("Authorization", admin))
                .andExpect(status().isNotFound());

        // Last: a duplicate key aborts the PostgreSQL transaction this test shares across requests.
        mvc.perform(json(post("/api/admin/vendors"), create).header("Authorization", admin))
                .andExpect(status().isConflict());
    }
}
