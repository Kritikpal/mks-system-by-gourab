package com.dam.export;

import com.dam.common.IndiaTime;
import com.dam.project.ProjectService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Downloads a project's tasks and progress. ADMIN only (SecurityConfig). */
@RestController
@RequestMapping("/api/admin/projects/{id}/export")
public class ExportController {

    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private final ProjectService projects;
    private final ProjectExporter exporter;

    ExportController(ProjectService projects, ProjectExporter exporter) {
        this.projects = projects;
        this.exporter = exporter;
    }

    /** An Excel workbook (.xlsx) named after the project and the day it was exported. */
    @GetMapping
    ResponseEntity<byte[]> export(@PathVariable long id) throws IOException {
        return download(projects.get(id).title(), exporter.export(id));
    }

    /** A workbook as a download named "<title> dd-mm-yyyy.xlsx", the day being today in India. */
    static ResponseEntity<byte[]> download(String title, byte[] workbook) {
        String name = title.replaceAll("[\\\\/:*?\"<>|]", "_") + " " + IndiaTime.today().format(FILE_DATE) + ".xlsx";
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(name, StandardCharsets.UTF_8)
                        .build().toString())
                .body(workbook);
    }
}
