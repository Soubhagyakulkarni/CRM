package com.example.crm.controller;

import com.example.crm.dto.ManagerDashboardData;
import com.example.crm.entity.LeadTier;
import com.example.crm.service.ManagerDashboardService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.nio.charset.StandardCharsets;

/**
 * Displays CRM-wide reports to manager and admin users.
 */
@Controller
@RequestMapping("/manager/dashboard")
@PreAuthorize("hasAnyRole('MANAGER', 'ADMIN')")
public class ManagerDashboardController {

    private static final String DASHBOARD_VIEW = "manager/dashboard";
    private static final String REPORT_FILENAME = "monthly-leads-report.csv";
    private static final MediaType TEXT_CSV_UTF8 = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final ManagerDashboardService dashboardService;

    /**
     * Creates the dashboard controller.
     *
     * @param dashboardService dashboard metrics and report service
     */
    public ManagerDashboardController(ManagerDashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    /**
     * Renders current lead metrics and the trailing twelve-month report.
     *
     * @param model page model
     * @return dashboard Thymeleaf view
     */
    @GetMapping
    public String dashboard(Model model) {
        ManagerDashboardData data = dashboardService.getDashboardData();
        model.addAttribute("dashboard", data);
        model.addAttribute("tierLabels", LeadTier.displayLabels());
        model.addAttribute("tierCounts", data.tierCounts());
        return DASHBOARD_VIEW;
    }

    /**
     * Downloads the monthly report as a CSV attachment.
     *
     * @return CSV response
     */
    @GetMapping(value = "/report.csv", produces = "text/csv")
    public ResponseEntity<byte[]> exportMonthlyReport() {
        byte[] report = dashboardService.exportMonthlyLeadReportCsv()
                .getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .contentType(TEXT_CSV_UTF8)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(REPORT_FILENAME).build().toString())
                .body(report);
    }
}
