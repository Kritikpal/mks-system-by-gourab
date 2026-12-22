package com.dam;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import com.dam.notification.EmailNotifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** Runs against the configured database; every change is rolled back. The mailer is mocked: no email is sent. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminProgressApiTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @MockitoBean EmailNotifier notifier;
    @Value("${app.admin.email}") String adminEmail;
    @Value("${app.admin.password}") String adminPassword;

    private long insert(String sql, Object... args) {
        return db.queryForObject(sql + " RETURNING id", Long.class, args);
    }

    private String token(String username, String password) throws Exception {
        String login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password)))
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(login, "$.token");
    }

    private long progress(String status) {
        long project = insert("INSERT INTO project (title) VALUES ('p')");
        long vendor = insert("INSERT INTO app_user (name, email, password_hash, role) VALUES ('v', ?, 'x', 'VENDOR')",
                UUID.randomUUID() + "@example.com");
        long task = insert("""
                INSERT INTO task (project_id, wbs, outline_level, name, qty, unit)
                VALUES (?, '1', 1, 't', 100, 'Cum')""", project);
        return insert("""
                INSERT INTO progress_update (user_id, task_id, done_qty, percent_complete, status, recorded_at)
                VALUES (?, ?, 10, 10, ?, now())""", vendor, task, status);
    }

    @Test
    void adminRemindsEngineersAboutAPendingRequestAndItIsRecorded() throws Exception {
        String admin = token(adminEmail, adminPassword);
        long pending = progress("PENDING");
        when(notifier.remind(eq(pending), org.mockito.ArgumentMatchers.anyString(), eq("Please check")))
                .thenReturn(2);

        mvc.perform(get("/api/admin/progress/" + pending).header("Authorization", admin))
                .andExpect(jsonPath("$.lastRemindedAt").doesNotExist());
        mvc.perform(post("/api/admin/progress/" + pending + "/notify").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Please check\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sent").value(2))
                .andExpect(jsonPath("$.remindedAt").exists());
        assertNotNull(db.queryForObject("SELECT last_reminded_at FROM progress_update WHERE id = ?",
                OffsetDateTime.class, pending));
        mvc.perform(get("/api/admin/progress/" + pending).header("Authorization", admin))
                .andExpect(jsonPath("$.lastRemindedAt").exists());
        // The note is optional.
        mvc.perform(post("/api/admin/progress/" + pending + "/notify").header("Authorization", admin))
                .andExpect(status().isOk());
        verify(notifier).remind(eq(pending), org.mockito.ArgumentMatchers.anyString(), isNull());
    }

    @Test
    void taskListCarriesTheTasksPendingRequestOnly() throws Exception {
        String admin = token(adminEmail, adminPassword);
        long pending = progress("PENDING");
        long project = db.queryForObject("SELECT t.project_id FROM progress_update p JOIN task t ON t.id = p.task_id WHERE p.id = ?",
                Long.class, pending);
        mvc.perform(get("/api/admin/projects/" + project + "/tasks").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].name").value("t"))
                .andExpect(jsonPath("$[0].pendingRequest.id").value(pending));
        db.update("UPDATE progress_update SET status = 'APPROVED' WHERE id = ?", pending);
        mvc.perform(get("/api/admin/projects/" + project + "/tasks").header("Authorization", admin))
                .andExpect(jsonPath("$[0].pendingRequest").doesNotExist());
    }

    @Test
    void onlyPendingRequestsCanBeRemindedAndOnlyByAnAdmin() throws Exception {
        String admin = token(adminEmail, adminPassword);
        long approved = progress("APPROVED");
        mvc.perform(post("/api/admin/progress/" + approved + "/notify").header("Authorization", admin))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/admin/progress/999999/notify").header("Authorization", admin))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/admin/progress/" + progress("PENDING") + "/notify"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/admin/progress/" + approved + "/notify").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"" + "x".repeat(501) + "\"}"))
                .andExpect(status().isBadRequest());
        verify(notifier, never()).remind(anyLong(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any());
        assertNull(db.queryForObject("SELECT last_reminded_at FROM progress_update WHERE id = ?",
                OffsetDateTime.class, approved));
    }
}
