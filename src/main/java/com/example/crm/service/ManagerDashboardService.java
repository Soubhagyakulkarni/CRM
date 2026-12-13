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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.LongStream;

/**
 * Collects CRM totals and monthly lead cohort reporting data for managers.
 */
@Service
public class ManagerDashboardService {

    private static final int REPORT_MONTH_COUNT = 12;
    private static final BigDecimal PERCENTAGE_MULTIPLIER = BigDecimal.valueOf(100);
    private static final String CSV_HEADER = "Month,New Leads,Won,Lost,Conversion Percentage\r\n";
    private static final DateTimeFormatter MONTH_LABEL_FORMAT =
            DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);

    private final LeadRepository leadRepository;
    private final LeadInsightRepository leadInsightRepository;
    private final ReminderRepository reminderRepository;

    /**
     * Creates the dashboard service.
     *
     * @param leadRepository lead counts and monthly aggregates
     * @param leadInsightRepository latest lead-tier counts
     * @param reminderRepository reminder counts
     */
    public ManagerDashboardService(
            LeadRepository leadRepository,
            LeadInsightRepository leadInsightRepository,
            ReminderRepository reminderRepository) {
        this.leadRepository = leadRepository;
        this.leadInsightRepository = leadInsightRepository;
        this.reminderRepository = reminderRepository;
    }

    /**
     * Builds all metrics for the manager dashboard.
     *
     * @return current counts and the trailing twelve-month report
     */
    @Transactional(readOnly = true)
    public ManagerDashboardData getDashboardData() {
        return new ManagerDashboardData(
                leadRepository.count(),
                leadInsightRepository.countLeadsWithLatestTier(LeadTier.HOT),
                leadInsightRepository.countLeadsWithLatestTier(LeadTier.WARM),
                leadInsightRepository.countLeadsWithLatestTier(LeadTier.COLD),
                reminderRepository.countByStatus(ReminderStatus.PENDING),
                buildTrailingMonthlyReport());
    }

    /**
     * Builds a report for the current month and the previous eleven months.
     *
     * <p>Won and lost values reflect each lead's current status, grouped by the
     * month the lead was created. Historical status changes are not tracked.</p>
     *
     * @return twelve ordered monthly report rows
     */
    @Transactional(readOnly = true)
    public List<MonthlyLeadReportRow> getMonthlyLeadReport() {
        return buildTrailingMonthlyReport();
    }

    /**
     * Exports the current trailing twelve-month report as UTF-8 CSV.
     *
     * @return CSV text with a header row
     */
    @Transactional(readOnly = true)
    public String exportMonthlyLeadReportCsv() {
        StringBuilder csv = new StringBuilder(CSV_HEADER);
        for (MonthlyLeadReportRow row : buildTrailingMonthlyReport()) {
            appendCsvRow(csv, row);
        }
        return csv.toString();
    }

    private List<MonthlyLeadReportRow> buildTrailingMonthlyReport() {
        YearMonth lastMonth = YearMonth.now();
        YearMonth firstMonth = lastMonth.minusMonths(REPORT_MONTH_COUNT - 1L);
        LocalDateTime start = firstMonth.atDay(1).atStartOfDay();
        LocalDateTime end = lastMonth.plusMonths(1).atDay(1).atStartOfDay();

        List<MonthlyLeadAggregate> aggregates = leadRepository.findMonthlyLeadAggregates(
                start, end, LeadStatus.WON, LeadStatus.LOST);
        Map<YearMonth, MonthlyLeadAggregate> aggregatesByMonth = new HashMap<>();
        for (MonthlyLeadAggregate aggregate : aggregates) {
            YearMonth month = YearMonth.of(aggregate.getReportYear(), aggregate.getReportMonth());
            aggregatesByMonth.put(month, aggregate);
        }

        return LongStream.range(0, REPORT_MONTH_COUNT)
                .mapToObj(monthOffset -> {
                    YearMonth month = firstMonth.plusMonths(monthOffset);
                    return toReportRow(month, aggregatesByMonth.get(month));
                })
                .toList();
    }

    private void appendCsvRow(StringBuilder csv, MonthlyLeadReportRow row) {
        csv.append(csvValue(row.monthLabel())).append(',')
                .append(row.newLeads()).append(',')
                .append(row.wonLeads()).append(',')
                .append(row.lostLeads()).append(',')
                .append(row.conversionPercentage().setScale(1, RoundingMode.HALF_UP).toPlainString())
                .append("%\r\n");
    }

    private MonthlyLeadReportRow toReportRow(YearMonth month, MonthlyLeadAggregate aggregate) {
        long newLeads = aggregate == null ? 0 : valueOrZero(aggregate.getNewLeads());
        long wonLeads = aggregate == null ? 0 : valueOrZero(aggregate.getWonLeads());
        long lostLeads = aggregate == null ? 0 : valueOrZero(aggregate.getLostLeads());
        BigDecimal conversionPercentage = calculateConversionPercentage(wonLeads, newLeads);

        return new MonthlyLeadReportRow(
                month,
                month.format(MONTH_LABEL_FORMAT),
                newLeads,
                wonLeads,
                lostLeads,
                conversionPercentage);
    }

    private BigDecimal calculateConversionPercentage(long wonLeads, long newLeads) {
        if (newLeads == 0) {
            return BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(wonLeads)
                .multiply(PERCENTAGE_MULTIPLIER)
                .divide(BigDecimal.valueOf(newLeads), 1, RoundingMode.HALF_UP);
    }

    private long valueOrZero(Long value) {
        return value == null ? 0 : value;
    }

    private String csvValue(String value) {
        String safeValue = value == null ? "" : value;
        return "\"" + safeValue.replace("\"", "\"\"") + "\"";
    }
}
