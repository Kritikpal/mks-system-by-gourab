package com.dam.report;

import com.dam.common.ApiException;
import com.dam.common.IndiaTime;
import com.dam.settings.SettingsRepository;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Cross-project reports. ADMIN only, enforced by SecurityConfig. Dates are ISO (yyyy-MM-dd), both ends included. */
@RestController
@RequestMapping("/api/admin/reports")
public class ReportController {

    private final ReportRepository reports;
    private final SettingsRepository settings;

    ReportController(ReportRepository reports, SettingsRepository settings) {
        this.reports = reports;
        this.settings = settings;
    }

    /** Tasks late today that had started by the end of the period, however long ago they were due. */
    @GetMapping("/delayed")
    List<ReportRepository.DelayedRow> delayed(@RequestParam(required = false) Long projectId,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        checkPeriod(from, to);
        return reports.delayed(projectId, from, to, IndiaTime.today(), settings.get().delayAfterDays());
    }

    /** Vendors with at least one task in the period; lowest on-time rate first. */
    @GetMapping("/vendors")
    List<ReportRepository.VendorRow> vendors(@RequestParam(required = false) Long projectId,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        checkPeriod(from, to);
        return reports.vendors(projectId, from, to, IndiaTime.today(), settings.get().delayAfterDays());
    }

    private static void checkPeriod(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw ApiException.badRequest("The period starts after it ends.");
        }
    }
}
