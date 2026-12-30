package com.dam.export;

import java.io.IOException;
import java.time.LocalDate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Downloads a filtered list as an Excel table; the admin chat links here. ADMIN only (SecurityConfig). */
@RestController
@RequestMapping("/api/admin/export")
class DataExportController {

    private final DataExport exports;

    DataExportController(DataExport exports) {
        this.exports = exports;
    }

    /** dataset is one of {@link DataExport#DATASETS}; every filter is optional except a project for delayedTasks. */
    @GetMapping
    ResponseEntity<byte[]> export(@RequestParam String dataset, @RequestParam(required = false) String q,
            @RequestParam(required = false) String vendor, @RequestParam(required = false) String engineer,
            @RequestParam(required = false) Long projectId, @RequestParam(required = false) String status,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to)
            throws IOException {
        DataExport.Filters filters = new DataExport.Filters(q, vendor, engineer, projectId, status, from, to);
        DataExport.Table table = exports.table(dataset, filters);
        return ExportController.download(table.title(), exports.workbook(table, filters));
    }
}
