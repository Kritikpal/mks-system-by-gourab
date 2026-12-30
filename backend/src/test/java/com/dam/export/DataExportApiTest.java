package com.dam.export;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** The filtered exports the chat links to: a list as an Excel table. Rolled back. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DataExportApiTest {

    /** The sheet opens with a title, the filters and a blank row; then the headings. */
    private static final int HEADER_ROW = 3;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Value("${app.admin.email}") String adminEmail;
    @Value("${app.admin.password}") String adminPassword;

    private String admin() throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(adminEmail, adminPassword)))
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.token");
    }

    private long project() {
        long project = db.queryForObject("INSERT INTO project (title) VALUES ('Export probe') RETURNING id", Long.class);
        long vendor = db.queryForObject("""
                INSERT INTO app_user (name, email, password_hash, role)
                VALUES ('Probe Builders', 'probe.builders@probe.test', 'x', 'VENDOR') RETURNING id""", Long.class);
        String insert = """
                INSERT INTO task (project_id, position, seq, wbs, outline_level, name, start, finish, duration_days,
                                  status, percent_complete, assignee_id)
                VALUES (?, ?, ?, ?, 1, ?, ?::timestamp, ?::timestamp, 10, ?, ?, ?)""";
        db.update(insert, project, 0, 1, "1", "Late pour", "2020-02-01 08:00", "2020-02-10 17:00", "IN_PROGRESS", 40, vendor);
        db.update(insert, project, 1, 2, "2", "Later pour", "2090-01-01 08:00", "2090-01-10 17:00", "NOT_STARTED", 0, vendor);
        db.update(insert, project, 2, 3, "3", "Unassigned", "2090-01-01 08:00", "2090-01-10 17:00", "NOT_STARTED", 0, null);
        return project;
    }

    private Sheet sheet(String token, String query) throws Exception {
        var response = mvc.perform(get(java.net.URI.create("/api/admin/export?" + query)).header("Authorization", token))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertTrue(response.getHeader("Content-Disposition").contains(".xlsx"));
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            return book.getSheetAt(0);
        }
    }

    @Test
    void tasksExportHoldsTheFilteredRowsUnderATitleAndTheFiltersUsed() throws Exception {
        long project = project();
        Sheet sheet = sheet(admin(), "dataset=tasks&projectId=" + project + "&vendor=probe%20build");

        assertEquals("Tasks - Export probe", sheet.getRow(0).getCell(0).getStringCellValue());
        assertTrue(sheet.getRow(1).getCell(0).getStringCellValue().contains("Vendor: probe build"));
        assertEquals("Project", sheet.getRow(HEADER_ROW).getCell(0).getStringCellValue());
        assertEquals("Task", sheet.getRow(HEADER_ROW).getCell(2).getStringCellValue());
        // The two tasks of the vendor, earliest first; the unassigned one is filtered out.
        assertEquals("Late pour", sheet.getRow(HEADER_ROW + 1).getCell(2).getStringCellValue());
        assertEquals("In progress", sheet.getRow(HEADER_ROW + 1).getCell(7).getStringCellValue());
        assertEquals("Later pour", sheet.getRow(HEADER_ROW + 2).getCell(2).getStringCellValue());
        assertEquals(HEADER_ROW + 2, sheet.getLastRowNum());
        assertEquals(BorderStyle.THIN, sheet.getRow(HEADER_ROW + 2).getCell(4).getCellStyle().getBorderBottom());
    }

    @Test
    void delayedTasksAndVendorPerformanceExport() throws Exception {
        long project = project();
        String token = admin();

        Sheet late = sheet(token, "dataset=delayedTasks&projectId=" + project);
        assertEquals("Late pour", late.getRow(HEADER_ROW + 1).getCell(1).getStringCellValue());
        assertEquals("Probe Builders", late.getRow(HEADER_ROW + 1).getCell(2).getStringCellValue());
        assertEquals(HEADER_ROW + 1, late.getLastRowNum());

        Sheet vendors = sheet(token, "dataset=vendorPerformance&projectId=" + project);
        assertEquals("Probe Builders", vendors.getRow(HEADER_ROW + 1).getCell(0).getStringCellValue());
        assertEquals(2, (int) vendors.getRow(HEADER_ROW + 1).getCell(1).getNumericCellValue());
        assertEquals(1, (int) vendors.getRow(HEADER_ROW + 1).getCell(2).getNumericCellValue());

        Sheet reports = sheet(token, "dataset=progressReports&projectId=" + project);
        assertEquals("Status", reports.getRow(HEADER_ROW).getCell(4).getStringCellValue());
    }

    @Test
    void refusesStrangersUnknownDatasetsAndADelayedListWithoutAProject() throws Exception {
        mvc.perform(get("/api/admin/export?dataset=tasks")).andExpect(status().isUnauthorized());
        String token = admin();
        mvc.perform(get("/api/admin/export?dataset=passwords").header("Authorization", token))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/export?dataset=delayedTasks").header("Authorization", token))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/export?dataset=tasks&projectId=-1").header("Authorization", token))
                .andExpect(status().isNotFound());
    }
}
