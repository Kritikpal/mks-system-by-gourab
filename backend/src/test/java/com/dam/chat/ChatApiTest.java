package com.dam.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dam.export.DataExport;
import com.dam.progress.ProgressRepository;
import com.dam.project.ProjectService;
import com.dam.report.ReportRepository;
import com.dam.settings.SettingsRepository;
import com.dam.task.TaskService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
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
    @Autowired ReportRepository reports;
    @Autowired SettingsRepository settings;
    @Autowired ObjectMapper json;
    @Autowired DataExport exports;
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

    private ChatTools tools() {
        return new ChatTools(projects, tasks, progress, reports, settings, exports, json);
    }

    @Test
    void exportToolsOfferADownloadCardAndNeverTheRows() {
        long project = db.queryForObject("INSERT INTO project (title) VALUES ('Chat export') RETURNING id", Long.class);
        db.update("""
                INSERT INTO task (project_id, position, seq, wbs, outline_level, name, start, finish, duration_days)
                VALUES (?, 0, 1, '1', 1, 'Late pour', now() - interval '20 days', now() - interval '5 days', 16)""", project);
        ChatTools tools = tools();

        String told = tools.exportData("delayedTasks", "", "", "", project, "", "", "");
        assertTrue(told.contains("1 row"), told);
        assertFalse(told.contains("Late pour"), "the rows go into the file, not through the model");
        tools.exportProject(project);
        List<ChatReply.Block> blocks = tools.blocks();
        assertEquals(List.of("download", "download"), blocks.stream().map(ChatReply.Block::type).toList());
        ChatTools.Download filtered = (ChatTools.Download) blocks.get(0).data();
        assertEquals("/api/admin/export?dataset=delayedTasks&projectId=" + project, filtered.url());
        assertEquals("Delayed tasks - Chat export", filtered.label());
        assertEquals("/api/admin/projects/" + project + "/export", ((ChatTools.Download) blocks.get(1).data()).url());

        // Nothing to export, an unknown list, or a missing project: a sentence for the model and no card.
        ChatTools none = tools();
        assertTrue(none.exportData("tasks", "no such task anywhere", "", "", project, "", "", "").contains("Nothing"));
        assertTrue(none.exportData("passwords", "", "", "", 0, "", "", "").contains("tasks"));
        assertTrue(none.exportProject(-1).contains("Project not found"));
        assertTrue(none.blocks().isEmpty());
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
        ChatTools tools = tools();

        assertTrue(tools.listProjects().contains("Chat probe"));
        assertTrue(tools.getProject(project).contains("health"));
        assertTrue(tools.getProject(-1).contains("Project not found"));
        String late = tools.listDelayedTasks(project);
        assertTrue(late.contains("Late pour") && late.contains("daysLate"), late);
        assertFalse(late.contains("notes") || late.contains("parentId"), late);
        assertTrue(tools.listPendingProgress(project).equals("[]"));
        assertEquals("[]", tools.listProgressReports(0, project));
        assertTrue(tools.vendorPerformance().startsWith("["));
    }

    @Test
    void lookupsBecomeBlocksTheScreenCanDrawAndLink() throws Exception {
        long project = db.queryForObject("INSERT INTO project (title) VALUES ('Block probe') RETURNING id", Long.class);
        long task = db.queryForObject("""
                INSERT INTO task (project_id, position, seq, wbs, outline_level, name, start, finish, duration_days)
                VALUES (?, 0, 1, '1', 1, 'Late pour', now() - interval '20 days', now() - interval '5 days', 16)
                RETURNING id""", Long.class, project);
        ChatTools tools = tools();

        // Looked up only to find the project's id: not shown once something else is.
        tools.listProjects();
        tools.getProject(-1);
        tools.listPendingProgress(project);
        assertEquals(List.of("projects"), tools.blocks().stream().map(ChatReply.Block::type).toList());
        tools.listDelayedTasks(project);
        tools.findTasks("late pour", "", "", project, "", 10, "2000-01-01", "2100-01-01");

        String blocks = json.writeValueAsString(tools.blocks());
        assertEquals(List.of("delayedTasks", "tasks"), JsonPath.read(blocks, "$[*].type"));
        assertEquals((int) task, (int) JsonPath.read(blocks, "$[0].data[0].id"));
        assertEquals((int) project, (int) JsonPath.read(blocks, "$[0].data[0].projectId"));
        assertEquals(false, JsonPath.read(blocks, "$[0].data[0].pendingRequest"));
        assertEquals((int) task, (int) JsonPath.read(blocks, "$[1].data[0].id"));
        assertEquals((int) project, (int) JsonPath.read(blocks, "$[1].data[0].projectId"));
    }

    @Test
    void findTasksFiltersByPersonProjectStatusAndDateRange() {
        String name = "Sagar Probe " + UUID.randomUUID();
        long engineer = db.queryForObject("""
                INSERT INTO app_user (name, email, password_hash, role) VALUES (?, ?, 'x', 'ENGINEER') RETURNING id""",
                Long.class, name, UUID.randomUUID() + "@example.com");
        long project = db.queryForObject("INSERT INTO project (title) VALUES ('Find probe') RETURNING id", Long.class);
        long other = db.queryForObject("INSERT INTO project (title) VALUES ('Other probe') RETURNING id", Long.class);
        db.update("""
                INSERT INTO task (project_id, position, seq, wbs, outline_level, name, start, finish, duration_days, engineer_id, status)
                VALUES (?, 0, 1, '1', 1, 'In range', '2026-12-22 08:00', '2026-12-28 17:00', 7, ?, 'IN_PROGRESS')""", project, engineer);
        db.update("""
                INSERT INTO task (project_id, position, seq, wbs, outline_level, name, start, finish, duration_days, engineer_id, status)
                VALUES (?, 1, 2, '2', 1, 'Out of range', '2026-11-01 08:00', '2026-11-05 17:00', 5, ?, 'IN_PROGRESS')""", project, engineer);
        db.update("""
                INSERT INTO task (project_id, position, seq, wbs, outline_level, name, start, finish, duration_days, engineer_id, status)
                VALUES (?, 2, 3, '3', 1, 'Other project task', '2026-12-22 08:00', '2026-12-28 17:00', 7, ?, 'COMPLETED')""", other, engineer);
        ChatTools tools = tools();

        String byEngineer = tools.findTasks("", "", "sagar probe", 0, "", 10, "2026-12-21", "2027-01-01");
        assertTrue(byEngineer.contains("In range") && byEngineer.contains("total_qty"), byEngineer);
        assertFalse(byEngineer.contains("Out of range"), byEngineer);
        String byName = tools.findTasks("in range", "", "", 0, "", 10, "2026-12-21", "2027-01-01");
        assertTrue(byName.contains("In range"), byName);
        String byProject = tools.findTasks("", "", "sagar probe", project, "", 10, "2026-12-21", "2027-01-01");
        assertFalse(byProject.contains("Other project task"), byProject);
        String byStatus = tools.findTasks("", "", "sagar probe", 0, "completed", 10, "2026-12-21", "2027-01-01");
        assertTrue(byStatus.contains("Other project task") && !byStatus.contains("In range"), byStatus);
        assertEquals("Give a task name or WBS, a vendor name, or an engineer name.",
                tools.findTasks(" ", null, "", 0, "", 10, "2026-12-21", "2027-01-01"));
        assertEquals("Dates must be yyyy-mm-dd.",
                tools.findTasks("", "", "sagar", 0, "", 10, "21/12/2026", "2027-01-01"));
        assertEquals("The last day is before the first day.",
                tools.findTasks("", "", "sagar", 0, "", 10, "2027-01-05", "2027-01-01"));
    }
}
