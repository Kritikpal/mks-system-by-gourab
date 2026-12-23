package com.dam.task;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** The predecessor rules on create and edit: same-day or later starts, no loops, dependents still fit. Rolled back. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TaskPredecessorApiTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Value("${app.admin.email}") String adminEmail;
    @Value("${app.admin.password}") String adminPassword;

    @Test
    void startCannotBeBeforeThePredecessorFinishes() throws Exception {
        long project = project();
        long first = task(project, "First", "2026-01-01T00:00:00", "2026-01-05T00:00:00", null);

        send(post("/api/admin/projects/{p}/tasks", project), task("Second", "2026-01-03T00:00:00",
                "2026-01-08T00:00:00", first)).andExpect(status().isBadRequest());
    }

    @Test
    void startOnThePredecessorFinishDayIsAllowed() throws Exception {
        long project = project();
        long first = task(project, "First", "2026-01-01T00:00:00", "2026-01-05T00:00:00", null);

        task(project, "Second", "2026-01-05T00:00:00", "2026-01-08T00:00:00", first);
    }

    @Test
    void aLoopOfPredecessorsIsRefused() throws Exception {
        long project = project();
        long first = task(project, "First", "2026-01-01T00:00:00", "2026-01-02T00:00:00", null);
        long second = task(project, "Second", "2026-01-03T00:00:00", "2026-01-04T00:00:00", first);

        send(put("/api/admin/projects/{p}/tasks/{t}", project, first), update("First", "2026-01-01T00:00:00",
                "2026-01-02T00:00:00", second)).andExpect(status().isConflict());
    }

    @Test
    void movingAPredecessorFinishPastADependentIsRefused() throws Exception {
        long project = project();
        long first = task(project, "First", "2026-01-01T00:00:00", "2026-01-02T00:00:00", null);
        task(project, "Second", "2026-01-03T00:00:00", "2026-01-04T00:00:00", first);

        send(put("/api/admin/projects/{p}/tasks/{t}", project, first), update("First", "2026-01-01T00:00:00",
                "2026-01-06T00:00:00", null)).andExpect(status().isConflict());
    }

    @Test
    void taskSearchReturnsAtMostFiveTasksOfTheProject() throws Exception {
        long project = project();
        for (int i = 1; i <= 7; i++) {
            task(project, "Item " + i, "2026-01-01T00:00:00", "2026-01-02T00:00:00", null);
        }

        String json = mvc.perform(get("/api/admin/tasks/search").param("q", "Item").param("projectId",
                        String.valueOf(project)).header("Authorization", "Bearer " + token()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(((java.util.List<?>) JsonPath.read(json, "$")).size()).isEqualTo(5);
    }

    private String token() throws Exception {
        String login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(adminEmail, adminPassword)))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(login, "$.token");
    }

    private long project() {
        return db.queryForObject("INSERT INTO project (title, status) VALUES ('Predecessors', 'ACTIVE') RETURNING id",
                Long.class);
    }

    private long task(long project, String name, String start, String finish, Long predecessor) throws Exception {
        String json = send(post("/api/admin/projects/{p}/tasks", project), task(name, start, finish, predecessor))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private static String task(String name, String start, String finish, Long predecessor) {
        return "{\"name\":\"%s\",\"qty\":0,\"unit\":\"\",\"start\":\"%s\",\"finish\":\"%s\",\"predecessorId\":%s}"
                .formatted(name, start, finish, predecessor == null ? "null" : predecessor);
    }

    private static String update(String name, String start, String finish, Long predecessor) {
        return "{\"name\":\"%s\",\"qty\":0,\"unit\":\"\",\"start\":\"%s\",\"finish\":\"%s\",\"predecessorId\":%s}"
                .formatted(name, start, finish, predecessor == null ? "null" : predecessor);
    }

    private org.springframework.test.web.servlet.ResultActions send(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request, String body)
            throws Exception {
        String login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(adminEmail, adminPassword)))
                .andReturn().getResponse().getContentAsString();
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + JsonPath.read(login, "$.token")));
    }
}
