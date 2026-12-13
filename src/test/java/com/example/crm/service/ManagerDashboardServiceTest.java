package com.example.crm.service;

import com.example.crm.dto.ManagerDashboardData;
import com.example.crm.dto.MonthlyLeadAggregate;
import com.example.crm.dto.MonthlyLeadReportRow;
import com.example.crm.entity.LeadStatus;
import com.example.crm.entity.LeadTier;
import com.example.crm.entity.ReminderStatus;
import com.example.crm.repository.LeadInsightRepository;
import com.example.crm.repository.LeadRepository;
import com.example.crm.repository.ReminderRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Verifies dashboard totals, trailing-month report completion, and CSV output.
 */
class ManagerDashboardServiceTest {

    @Test
    void buildsTwelveMonthReportAndExportsCurrentOutcomeConversion() {
        LeadRepository leadRepository = mock(LeadRepository.class);
        LeadInsightRepository insightRepository = mock(LeadInsightRepository.class);
        ReminderRepository reminderRepository = mock(ReminderRepository.class);
        YearMonth currentMonth = YearMonth.now();
        MonthlyLeadAggregate aggregate = new MonthlyLeadAggregate() {
            @Override
            public Integer getReportYear() {
                return currentMonth.getYear();
            }

            @Override
            public Integer getReportMonth() {
                return currentMonth.getMonthValue();
            }

            @Override
            public Long getNewLeads() {
                return 5L;
            }

            @Override
            public Long getWonLeads() {
                return 2L;
            }

            @Override
            public Long getLostLeads() {
                return 1L;
            }
        };
        when(leadRepository.count()).thenReturn(42L);
        when(insightRepository.countLeadsWithLatestTier(LeadTier.HOT)).thenReturn(3L);
        when(insightRepository.countLeadsWithLatestTier(LeadTier.WARM)).thenReturn(7L);
        when(insightRepository.countLeadsWithLatestTier(LeadTier.COLD)).thenReturn(4L);
        when(reminderRepository.countByStatus(ReminderStatus.PENDING)).thenReturn(6L);
        when(leadRepository.findMonthlyLeadAggregates(
                any(LocalDateTime.class),
                any(LocalDateTime.class),
                eq(LeadStatus.WON),
                eq(LeadStatus.LOST))).thenReturn(List.of(aggregate));
        ManagerDashboardService service = new ManagerDashboardService(
                leadRepository, insightRepository, reminderRepository);

        ManagerDashboardData data = service.getDashboardData();

        assertEquals(42L, data.totalLeads());
        assertEquals(List.of(3L, 7L, 4L), data.tierCounts());
        assertEquals(6L, data.pendingReminders());
        assertEquals(12, data.monthlyReport().size());
        MonthlyLeadReportRow latestRow = data.monthlyReport().get(11);
        assertEquals(currentMonth, latestRow.month());
        assertEquals(5L, latestRow.newLeads());
        assertEquals(2L, latestRow.wonLeads());
        assertEquals(1L, latestRow.lostLeads());
        assertEquals("40.0", latestRow.conversionPercentage().toPlainString());

        String csv = service.exportMonthlyLeadReportCsv();
        assertTrue(csv.startsWith("Month,New Leads,Won,Lost,Conversion Percentage\r\n"));
        assertTrue(csv.contains("\"" + latestRow.monthLabel() + "\",5,2,1,40.0%"));
    }
}
