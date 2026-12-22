package com.dam.chat;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dam.progress.ProgressRepository;
import com.dam.project.ProjectService;
import com.dam.task.TaskService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** The admin chat endpoint and the data its tools expose. Runs against the configured database; rolled back. */
@SpringBootTest(properties = "app.chat.api-key=")
@AutoConfigureMockMvc
@Transactional
class ChatApiTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ProjectService projects;
    @Autowired TaskService tasks;
    @Autowired ProgressRepository progress;
    @Autowired ObjectMapper json;
    @Value("${app.admin.email}") String adminEmail;
    @Value("${app.admin.password}") String adminPassword;

    private String login(String user, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(user, password)))
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.token");
    }

    private org.springframework.test.web.servlet.ResultActions ask(String token, String body) throws Exception {
        var request = post("/api/admin/chat").contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(token == null ? request : request.header("Authorization", token));
    }

    @Test
    void needsAnAdminAndAnApiKey() throws Exception {
        ask(null, "{\"message\":\"hi\"}").andExpect(status().isUnauthorized());
        // Signed in but no key configured: a clear 503, not a crash.
        ask(login(adminEmail, adminPassword), "{\"message\":\"hi\"}").andExpect(status().isServiceUnavailable());
        ask(login(adminEmail, adminPassword), "{\"message\":\"\"}").andExpect(status().isBadRequest());
    }

    @Test
    void toolsReturnTheSameDataTheScreensShow() {
        long project = db.queryForObject("INSERT INTO project (title) VALUES ('Chat probe') RETURNING id", Long.class);
        db.update("""
                INSERT INTO task (project_id, position, seq, wbs, outline_level, name, start, finish, duration_days)
                VALUES (?, 0, 1, '1', 1, 'Late pour', now() - interval '20 days', now() - interval '5 days', 16)""", project);
        ChatTools tools = new ChatTools(projects, tasks, progress, json);

        assertTrue(tools.listProjects().contains("Chat probe"));
        assertTrue(tools.listTasks(project).contains("Late pour"));
        assertTrue(tools.listDelayedTasks(project).contains("Late pour"));
        assertTrue(tools.listPendingProgress(project).equals("[]"));
    }
}
