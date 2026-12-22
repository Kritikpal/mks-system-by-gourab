package com.dam;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dam.common.IndiaTime;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** The calculated figures on the Projects and project details screens. Every change is rolled back. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProjectFiguresApiTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Value("${app.admin.email}") String adminEmail;
    @Value("${app.admin.password}") String adminPassword;

    private ResultActions read(String url) throws Exception {
        return send(get(url), "").andExpect(status().isOk());
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
        String login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(adminEmail, adminPassword)))
                .andReturn().getResponse().getContentAsString();
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + JsonPath.read(login, "$.token")));
    }

    private long project(String status) {
        return db.queryForObject("INSERT INTO project (title, status) VALUES ('Figures', ?) RETURNING id", Long.class,
                status);
    }

    /** A leaf from one day to another, counted from today. */
    private long task(long project, int from, int to, int qty, int percent, String status, boolean milestone) {
        var today = IndiaTime.today();
        return db.queryForObject("""
                INSERT INTO task (project_id, name, start, finish, duration_days, qty, done_qty, percent_complete,
                                  status, is_milestone)
                VALUES (?, 't', ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class, project,
                today.plusDays(from).atStartOfDay(), today.plusDays(to).atStartOfDay(), to - from + 1, qty,
                qty * percent / 100, percent, status, milestone);
    }

    private long member(long project, String role, String name, boolean lead) {
        long user = db.queryForObject("""
                INSERT INTO app_user (name, email, password_hash, role) VALUES (?, ?, 'x', ?) RETURNING id""",
                Long.class, name, UUID.randomUUID() + "@example.com", role);
        db.update("INSERT INTO user_project (user_id, project_id, is_lead) VALUES (?, ?, ?)", user, project, lead);
        return user;
    }

    @Test
    void comparesTheWorkDoneWithTheWorkPlannedToDate() throws Exception {
        long project = project("ACTIVE");
        long late = task(project, -30, -21, 100, 50, "IN_PROGRESS", false); // 10 days, planned 100, done 50
        task(project, -15, 14, 200, 20, "IN_PROGRESS", false);              // 30 days, planned 50, done 20
        task(project, -5, -5, 0, 0, "NOT_STARTED", true);                   // milestone: late, but not work
        db.update("INSERT INTO task (project_id, name, is_summary, percent_complete) VALUES (?, 's', true, 99)", project);
        long vendor = member(project, "VENDOR", "Vendor", false);
        member(project, "ENGINEER", "Asha", false);
        member(project, "ENGINEER", "Lead", true);
        db.update("INSERT INTO progress_update (user_id, task_id, percent_complete, recorded_at) VALUES (?, ?, 60, now())",
                vendor, late);
        db.update("INSERT INTO task_notification (task_id, kind, sent_by, recipient_count) VALUES (?, 'DELAY', 'a', 0)",
                late);

        read("/api/admin/projects/" + project)
                .andExpect(jsonPath("$.percent").value(28))          // (10 * 50 + 30 * 20) / 40 = 27.5
                .andExpect(jsonPath("$.plannedPercent").value(63))   // (10 * 100 + 30 * 50) / 40 = 62.5
                .andExpect(jsonPath("$.quantityPercent").value(35))
                .andExpect(jsonPath("$.health").value("DELAYED"))
                .andExpect(jsonPath("$.taskCount").value(4))
                .andExpect(jsonPath("$.delayedCount").value(2))
                .andExpect(jsonPath("$.pendingCount").value(1))
                .andExpect(jsonPath("$.memberCount").value(3))
                .andExpect(jsonPath("$.engineerName").value("Lead"));
        // An alert that reached nobody is not a notice.
        read("/api/admin/projects/" + project + "/delayed-tasks")
                .andExpect(jsonPath("$[0].lastReportAt").exists())
                .andExpect(jsonPath("$[0].lastNoticeAt").isEmpty())
                .andExpect(jsonPath("$[1].lastReportAt").isEmpty());
        db.update("UPDATE task_notification SET recipient_count = 1 WHERE task_id = ?", late);
        read("/api/admin/projects/" + project + "/delayed-tasks").andExpect(jsonPath("$[0].lastNoticeAt").exists());
    }

    @Test
    void teamShowsHowEachPersonIsDoing() throws Exception {
        long project = project("ACTIVE");
        long vendor = member(project, "VENDOR", "Vendor", false);
        long quiet = member(project, "VENDOR", "Zed", false);
        long other = member(project, "ENGINEER", "Asha", false);
        long lead = member(project, "ENGINEER", "Lead", true);
        long task = task(project, -30, -5, 100, 50, "IN_PROGRESS", false);
        db.update("UPDATE task SET assignee_id = ? WHERE id = ?", vendor, task);
        String report = """
                INSERT INTO progress_update (user_id, task_id, percent_complete, recorded_at, received_at, due_date,
                                             status, reviewed_by, reviewed_at)
                VALUES (?, ?, 50, now(), now() - ?::interval, now() + ?::interval, ?, ?, now() - ?::interval)""";
        db.update(report, vendor, task, "4 days", "9 days", "PENDING", null, null);
        db.update(report, vendor, task, "6 days", "-9 days", "APPROVED", lead, "4 days");
        db.update(report, vendor, task, "60 days", "-99 days", "REJECTED", lead, "50 days"); // too old to count

        String url = "/api/admin/projects/" + project;
        read(url + "/team")
                .andExpect(jsonPath("$.engineers[0].name").value("Lead"))
                .andExpect(jsonPath("$.engineers[0].pending").value(1))
                .andExpect(jsonPath("$.engineers[0].oldestPendingAt").exists())
                .andExpect(jsonPath("$.engineers[0].decided").value(1))
                .andExpect(jsonPath("$.engineers[0].medianDaysToDecide").value(2.0))
                .andExpect(jsonPath("$.engineers[1].pending").value(0))
                .andExpect(jsonPath("$.engineers[1].oldestPendingAt").isEmpty())
                .andExpect(jsonPath("$.engineers[1].medianDaysToDecide").isEmpty())
                .andExpect(jsonPath("$.vendors[0].tasks").value(1))
                .andExpect(jsonPath("$.vendors[0].delayed").value(1))
                .andExpect(jsonPath("$.vendors[0].pending").value(1))
                .andExpect(jsonPath("$.vendors[0].onTimePercent").value(50))
                .andExpect(jsonPath("$.vendors[0].lastReportAt").exists())
                .andExpect(jsonPath("$.vendors[1].tasks").value(0))
                .andExpect(jsonPath("$.vendors[1].onTimePercent").isEmpty());

        // Saving the team again keeps the lead; someone left out is removed.
        send(put(url + "/assignments"), "{\"vendorIds\":[%d],\"engineerIds\":[%d,%d]}".formatted(vendor, other, lead))
                .andExpect(status().isOk());
        read(url + "/team").andExpect(jsonPath("$.engineers[0].name").value("Lead"))
                .andExpect(jsonPath("$.vendors.length()").value(1));
        send(put(url + "/assignments"), "{}").andExpect(status().isOk());
        read(url).andExpect(jsonPath("$.memberCount").value(0));
    }

    @Test
    void completingATaskWithoutAQuantityCountsInItsSummary() throws Exception {
        long project = project("ACTIVE");
        long summary = db.queryForObject(
                "INSERT INTO task (project_id, name) VALUES (?, 's') RETURNING id", Long.class, project);
        send(post("/api/admin/projects/" + project + "/tasks"),
                "{\"name\":\"t\",\"parentId\":%d,\"status\":\"COMPLETED\"}".formatted(summary))
                .andExpect(status().is2xxSuccessful());
        read("/api/admin/projects/" + project + "/tasks").andExpect(jsonPath("$[0].percentComplete").value(100.0));
        read("/api/admin/projects/" + project).andExpect(jsonPath("$.percent").value(100));
    }

    @Test
    void healthFollowsTheGapToThePlan() throws Exception {
        long empty = project("PLANNING");
        read("/api/admin/projects/" + empty).andExpect(jsonPath("$.health").value("NOT_STARTED"))
                .andExpect(jsonPath("$.quantityPercent").isEmpty());

        long project = project("ACTIVE");
        long task = task(project, -50, 49, 100, 48, "IN_PROGRESS", false); // planned 50
        String url = "/api/admin/projects/" + project;
        read(url).andExpect(jsonPath("$.health").value("ON_TRACK"));
        db.update("UPDATE task SET percent_complete = 47 WHERE id = ?", task);
        read(url).andExpect(jsonPath("$.health").value("AT_RISK"));
        db.update("UPDATE task SET percent_complete = 42 WHERE id = ?", task);
        read(url).andExpect(jsonPath("$.health").value("DELAYED"));
        // Without a finish nothing is planned to date, so it cannot be behind.
        db.update("UPDATE task SET finish = NULL WHERE id = ?", task);
        read(url).andExpect(jsonPath("$.plannedPercent").value(0)).andExpect(jsonPath("$.health").value("ON_TRACK"));
        db.update("UPDATE project SET status = 'COMPLETED' WHERE id = ?", project);
        read(url).andExpect(jsonPath("$.health").value("COMPLETED"));
    }
}
