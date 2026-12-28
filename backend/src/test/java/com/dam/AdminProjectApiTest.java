package com.dam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** Runs against the configured database; every change is rolled back. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminProjectApiTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired PasswordEncoder passwords;
    @Value("${app.admin.email}") String adminEmail;
    @Value("${app.admin.password}") String adminPassword;

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private long user(String role) {
        return db.queryForObject("""
                INSERT INTO app_user (name, email, password_hash, role) VALUES (?, ?, ?, ?) RETURNING id""",
                Long.class, role.toLowerCase(), UUID.randomUUID() + "@example.com", passwords.encode("x"), role);
    }

    private ResultActions as(String admin, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", admin));
    }

    @Test
    void adminManagesProjectAndAssignsPeopleInOneCall() throws Exception {
        String login = mvc.perform(json(post("/api/auth/login"),
                        "{\"username\":\"%s\",\"password\":\"%s\"}".formatted(adminEmail, adminPassword)))
                .andReturn().getResponse().getContentAsString();
        String admin = "Bearer " + JsonPath.read(login, "$.token");

        int project = JsonPath.read(as(admin, json(post("/api/admin/projects"), "{\"title\":\"Dam\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        as(admin, json(put("/api/admin/projects/" + project),
                "{\"title\":\" Dam 2 \",\"startDate\":\"2026-01-01T08:00:00\"}"))
                .andExpect(jsonPath("$.title").value("Dam 2")).andExpect(jsonPath("$.startDate").exists());
        as(admin, json(put("/api/admin/projects/999999"), "{\"title\":\"x\"}")).andExpect(status().isNotFound());
        as(admin, json(put("/api/admin/projects/" + project), "{\"title\":\" \"}")).andExpect(status().isBadRequest());

        // The export downloads as an Excel workbook.
        var export = as(admin, get("/api/admin/projects/" + project + "/export")).andExpect(status().isOk())
                .andReturn().getResponse();
        assertEquals('P', export.getContentAsByteArray()[0]); // an .xlsx is a zip: "PK"
        // The file is named after the project and the day it was exported, as dd-mm-yyyy.
        String exportedOn = com.dam.common.IndiaTime.today()
                .format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy"));
        assertTrue(export.getHeader("Content-Disposition").contains(exportedOn + ".xlsx"));

        long vendor = user("VENDOR");
        long vendor2 = user("VENDOR");
        long engineer = user("ENGINEER");
        String url = "/api/admin/projects/" + project + "/assignments";
        as(admin, json(put(url), "{\"vendorIds\":[%d,%d,%d],\"engineerIds\":[%d]}"
                .formatted(vendor, vendor2, vendor, engineer)))
                .andExpect(jsonPath("$.vendors.length()").value(2))
                .andExpect(jsonPath("$.engineers.length()").value(1));
        // The lists are the full set: leaving a vendor out removes them.
        as(admin, json(put(url), "{\"vendorIds\":[%d],\"engineerIds\":[%d]}".formatted(vendor, engineer)))
                .andExpect(jsonPath("$.vendors.length()").value(1));
        // An engineer id in the vendor list, or an unknown id, is refused and changes nothing.
        as(admin, json(put(url), "{\"vendorIds\":[%d]}".formatted(engineer))).andExpect(status().isBadRequest());
        as(admin, json(put(url), "{\"engineerIds\":[999999]}")).andExpect(status().isBadRequest());
        as(admin, get(url)).andExpect(jsonPath("$.vendors.length()").value(1))
                .andExpect(jsonPath("$.engineers.length()").value(1));

        // Deleting a project that has progress history needs force=true.
        long task = db.queryForObject("""
                INSERT INTO task (project_id, wbs, outline_level, name)
                VALUES (?, '1', 1, 't') RETURNING id""", Long.class, project);
        long update = db.queryForObject("""
                INSERT INTO progress_update (user_id, task_id, percent_complete, recorded_at)
                VALUES (?, ?, 10, now()) RETURNING id""", Long.class, vendor, task);
        db.update("""
                INSERT INTO progress_attachment (progress_update_id, file_name, size, file_bytes)
                VALUES (?, 'a.jpg', 1, ?)""", update, new byte[] {1});
        as(admin, delete("/api/admin/projects/" + project)).andExpect(status().isConflict());
        as(admin, delete("/api/admin/projects/" + project).param("force", "true"))
                .andExpect(status().isNoContent());
        as(admin, get("/api/admin/projects/" + project)).andExpect(status().isNotFound());
        assertEquals(0, db.queryForObject("SELECT count(*) FROM user_project WHERE project_id = ?",
                Integer.class, project));
        assertEquals(0, db.queryForObject(
                "SELECT count(*) FROM progress_attachment WHERE progress_update_id = ?", Integer.class, update));
        as(admin, delete("/api/admin/projects/" + project)).andExpect(status().isNotFound());
    }
}
