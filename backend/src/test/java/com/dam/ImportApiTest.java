package com.dam;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs against the configured database; every change is rolled back.
 * The full import test needs a sample file: mvn verify -Dmpp.file=path/to/schedule.mpp
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ImportApiTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Value("${app.admin.email}") String email;
    @Value("${app.admin.password}") String password;
    private String token;

    @BeforeEach
    void logIn() throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
                .andReturn().getResponse().getContentAsString();
        token = "Bearer " + JsonPath.read(body, "$.token");
    }

    private static MockMultipartFile file(String name, byte[] bytes) {
        return new MockMultipartFile("file", name, "application/octet-stream", bytes);
    }

    @Test
    void rejectsBadFilesAndNonAdmins() throws Exception {
        mvc.perform(multipart("/api/admin/imports").file(file("a.txt", new byte[] {1})).header("Authorization", token))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/admin/imports").file(file("a.mpp", new byte[] {1, 2})).header("Authorization", token))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/imports")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/imports/999999").header("Authorization", token)).andExpect(status().isNotFound());

        db.update("UPDATE app_user SET role = 'VENDOR' WHERE email = ?", email);
        mvc.perform(get("/api/admin/imports").header("Authorization", token)).andExpect(status().isForbidden());
    }

    @Test
    void importsThenReimportsAFile() throws Exception {
        String path = System.getProperty("mpp.file");
        assumeTrue(path != null, "no -Dmpp.file given");
        byte[] bytes = Files.readAllBytes(Path.of(path));
        // Start from "never imported" inside this rolled-back transaction.
        db.execute("TRUNCATE project, task, schedule_import, user_project, progress_update, progress_attachment");

        String first = upload(bytes);
        int projectId = JsonPath.read(first, "$.projectId");
        int added = JsonPath.read(first, "$.tasksAdded");
        // Progress inside the file is ignored: every task starts with nothing done.
        org.junit.jupiter.api.Assertions.assertEquals(0, db.queryForObject(
                "SELECT count(*) FROM task WHERE project_id = ? AND (percent_complete <> 0 OR done_qty <> 0)",
                Integer.class, projectId));
        db.update("UPDATE task SET progress_source = 'MOBILE', done_qty = 1, percent_complete = 33.33 WHERE mpp_unique_id = 2");
        db.update("""
                INSERT INTO task (project_id, mpp_unique_id, mpp_id, wbs, outline_level, name)
                VALUES (?, 999999, 999, 'x', 1, 'gone')""", projectId);

        String second = upload(bytes);
        org.junit.jupiter.api.Assertions.assertEquals(projectId, (int) JsonPath.read(second, "$.projectId"));
        org.junit.jupiter.api.Assertions.assertEquals(0, (int) JsonPath.read(second, "$.tasksAdded"));
        org.junit.jupiter.api.Assertions.assertEquals(added, (int) JsonPath.read(second, "$.tasksUpdated"));
        org.junit.jupiter.api.Assertions.assertEquals(1, (int) JsonPath.read(second, "$.tasksRemoved"));
        // Done quantity entered in the app survives a re-import.
        org.junit.jupiter.api.Assertions.assertEquals(1, db.queryForObject(
                "SELECT done_qty FROM task WHERE project_id = ? AND mpp_unique_id = 2", Integer.class, projectId));

        mvc.perform(get("/api/admin/projects/" + projectId + "/tasks").header("Authorization", token))
                .andExpect(jsonPath("$.length()").value(added));
        int importId = JsonPath.read(second, "$.id");
        assertArrayEquals(bytes, mvc.perform(get("/api/admin/imports/" + importId + "/file")
                .header("Authorization", token)).andReturn().getResponse().getContentAsByteArray());
    }

    private String upload(byte[] bytes) throws Exception {
        return mvc.perform(multipart("/api/admin/imports").file(file("schedule.mpp", bytes))
                        .header("Authorization", token))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
    }
}
