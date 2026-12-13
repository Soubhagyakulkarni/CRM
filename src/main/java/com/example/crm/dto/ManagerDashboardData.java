package com.example.crm.dto;

import java.util.List;

/**
 * The summary metrics and monthly report displayed on the manager dashboard.
 *
 * @param totalLeads all leads in the CRM
 * @param hotLeads leads whose latest insight is Hot
 * @param warmLeads leads whose latest insight is Warm
 * @param coldLeads leads whose latest insight is Cold
 * @param pendingReminders reminders awaiting delivery
 * @param monthlyReport monthly lead cohort report
 */
public record ManagerDashboardData(
        long totalLeads,
        long hotLeads,
        long warmLeads,
        long coldLeads,
        long pendingReminders,
        List<MonthlyLeadReportRow> monthlyReport) {

    /**
     * Returns chart values in the matching Hot, Warm, Cold label order.
     *
     * @return tier counts for Chart.js
     */
    public List<Long> tierCounts() {
        return List.of(hotLeads, warmLeads, coldLeads);
    }
}
