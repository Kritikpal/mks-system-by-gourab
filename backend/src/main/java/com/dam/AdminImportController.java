package com.dam;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import com.dam.Responses.ScheduleImport;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SimplePropertyRowMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Schedule (.mpp) uploads and their history. ADMIN only, enforced by SecurityConfig. */
@RestController
@RequestMapping("/api/admin")
public class AdminImportController {

    private static final String IMPORT_FIELDS = """
            SELECT i.id, i.project_id AS "projectId", p.title AS "projectTitle", i.file_name AS "fileName",
                   i.file_sha256 AS "fileSha256", i.uploaded_at AS "uploadedAt", i.tasks_added AS "tasksAdded",
                   i.tasks_updated AS "tasksUpdated", i.tasks_removed AS "tasksRemoved",
                   i.progress_overwritten AS "progressOverwritten"
            FROM schedule_import i JOIN project p ON p.id = i.project_id
            """;

    private final JdbcTemplate db;
    private final ImportService imports;

    AdminImportController(JdbcTemplate db, ImportService imports) {
        this.db = db;
        this.imports = imports;
    }

    @PostMapping(path = "/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ScheduleImport upload(@RequestParam("file") MultipartFile file) throws IOException {
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        if (file.isEmpty() || !name.toLowerCase().endsWith(".mpp")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Upload a non-empty .mpp file");
        }
        return get(imports.importFile(name, file.getBytes()));
    }

    @GetMapping("/imports")
    List<ScheduleImport> list(@RequestParam(required = false) Long projectId) {
        return query(ScheduleImport.class, IMPORT_FIELDS
                + " WHERE (?::bigint IS NULL OR i.project_id = ?) ORDER BY i.id DESC", projectId, projectId);
    }

    @GetMapping("/imports/{id}")
    ScheduleImport get(@PathVariable long id) {
        return query(ScheduleImport.class, IMPORT_FIELDS + " WHERE i.id = ?", id).stream()
                .findFirst().orElseThrow(AdminImportController::notFound);
    }

    @GetMapping("/imports/{id}/file")
    ResponseEntity<byte[]> download(@PathVariable long id) {
        return db.query("SELECT file_name, file_bytes FROM schedule_import WHERE id = ? AND file_bytes IS NOT NULL",
                        (row, i) -> ResponseEntity.ok()
                                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                                        .filename(row.getString("file_name"), StandardCharsets.UTF_8)
                                        .build().toString())
                                .body(row.getBytes("file_bytes")), id)
                .stream().findFirst().orElseThrow(AdminImportController::notFound);
    }

    private <T> List<T> query(Class<T> type, String sql, Object... args) {
        return db.query(sql, new SimplePropertyRowMapper<>(type), args);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
