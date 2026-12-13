package com.example.crm.dto;

import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * One month of lead counts and cohort conversion performance.
 *
 * @param month report month
 * @param monthLabel display-ready month name
 * @param newLeads number of leads created in the month
 * @param wonLeads number of those leads currently marked WON
 * @param lostLeads number of those leads currently marked LOST
 * @param conversionPercentage won leads divided by new leads
 */
public record MonthlyLeadReportRow(
        YearMonth month,
        String monthLabel,
        long newLeads,
        long wonLeads,
        long lostLeads,
        BigDecimal conversionPercentage) {
}
