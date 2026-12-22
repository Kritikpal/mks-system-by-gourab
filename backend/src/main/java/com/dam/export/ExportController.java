package com.dam.export;

import com.dam.common.ApiException;
import com.dam.project.ProjectService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Downloads a project's tasks and progress. ADMIN only (SecurityConfig). */
@RestController
@RequestMapping("/api/admin/projects/{id}/export")
public class ExportController {

    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ProjectService projects;
    private final ProjectExporter exporter;

    ExportController(ProjectService projects, ProjectExporter exporter) {
        this.projects = projects;
        this.exporter = exporter;
    }

    /** MS Project XML (.xml), because the binary .mpp format cannot be written; or an Excel workbook (xlsx). */
    @GetMapping
    ResponseEntity<byte[]> export(@PathVariable long id, @RequestParam(defaultValue = "xml") String format)
            throws IOException {
        boolean excel = format.equals("xlsx");
        if (!excel && !format.equals("xml")) {
            throw ApiException.badRequest("format must be xml or xlsx");
        }
        String title = projects.get(id).title();
        byte[] bytes = excel ? exporter.exportExcel(id) : exporter.export(id);
        return ResponseEntity.ok()
                .contentType(excel ? XLSX : MediaType.APPLICATION_XML)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(title.replaceAll("[\\\\/:*?\"<>|]", "_") + (excel ? ".xlsx" : ".xml"),
                                StandardCharsets.UTF_8)
                        .build().toString())
                .body(bytes);
    }
}
