package com.dam;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dam.common.IndiaTime;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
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

/** The cross-project Reports endpoints. Every change is rolled back. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ReportApiTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Value("${app.admin.email}") String adminEmail;
    @Value("${app.admin.password}") String adminPassword;

    private String token() throws Exception {
        String login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(adminEmail, adminPassword)))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(login, "$.token");
    }

    private ResultActions read(String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", "Bearer " + token())).andExpect(status().isOk());
    }

    private long task(long project, long vendor, LocalDate start, LocalDate finish) {
        return db.queryForObject("""
                INSERT INTO task (project_id, wbs, name, assignee_id, start, finish) VALUES (?, '1', 'late', ?, ?, ?)
                RETURNING id""", Long.class, project, vendor, start.atStartOfDay(), finish.atStartOfDay());
    }

    @Test
    void delayedTasksAndVendorFiguresAcrossProjects() throws Exception {
        LocalDate today = IndiaTime.today();
        long project = db.queryForObject("INSERT INTO project (title) VALUES ('Reports') RETURNING id", Long.class);
        long vendor = db.queryForObject("""
                INSERT INTO app_user (name, email, password_hash, role) VALUES ('Report vendor', ?, 'x', 'VENDOR')
                RETURNING id""", Long.class, UUID.randomUUID() + "@example.com");
        long late = task(project, vendor, today.minusDays(40), today.minusDays(10));
        task(project, vendor, today.plusDays(5), today.plusDays(30));
        String report = """
                INSERT INTO progress_update (user_id, task_id, percent_complete, recorded_at, received_at, due_date, status)
                VALUES (?, ?, 10, now(), now() - ?::interval, now() + ?::interval, ?)""";
        db.update(report, vendor, late, "3 days", "1 day", "APPROVED");
        db.update(report, vendor, late, "2 days", "-3 days", "REJECTED");
        db.update(report, vendor, late, "60 days", "1 day", "APPROVED");

        String mine = "$[?(@.taskId == %d)]".formatted(late);
        read("/api/admin/reports/delayed?projectId=" + project)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath(mine + ".delayDays").value(10))
                .andExpect(jsonPath(mine + ".projectTitle").value("Reports"))
                .andExpect(jsonPath(mine + ".vendor").value("Report vendor"));
        // A period that ends before the task starts leaves it out.
        read("/api/admin/reports/delayed?projectId=%d&to=%s".formatted(project, today.minusDays(50)))
                .andExpect(jsonPath("$.length()").value(0));
        // A period starting after the task was due still lists it: it is late now.
        read("/api/admin/reports/delayed?projectId=%d&from=%s".formatted(project, today.minusDays(2)))
                .andExpect(jsonPath("$.length()").value(1));

        // The last 30 days: both tasks run in it, one is late; two reports, one rejected, one of the two on time.
        String row = "$[?(@.id == %d)]".formatted(vendor);
        read("/api/admin/reports/vendors?projectId=%d&from=%s".formatted(project, today.minusDays(30)))
                .andExpect(jsonPath(row + ".tasks").value(2))
                .andExpect(jsonPath(row + ".delayed").value(1))
                .andExpect(jsonPath(row + ".sent").value(2))
                .andExpect(jsonPath(row + ".rejected").value(1))
                .andExpect(jsonPath(row + ".onTimePercent").value(50));
        // A period that starts after it ends is refused.
        mvc.perform(get("/api/admin/reports/vendors?from=%s&to=%s".formatted(today, today.minusDays(1)))
                        .header("Authorization", "Bearer " + token()))
                .andExpect(status().isBadRequest());
        // A vendor with no task in the period is left out.
        read("/api/admin/reports/vendors?projectId=%d&from=%s".formatted(project, today.plusDays(60)))
                .andExpect(jsonPath("$.length()").value(0));
    }
}
