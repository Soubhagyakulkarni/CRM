package com.example.crm.dto;

/**
 * Read-only projection for one month of lead creation and current outcomes.
 */
public interface MonthlyLeadAggregate {

    /**
     * Returns the calendar year of the aggregated cohort.
     *
     * @return four-digit report year
     */
    Integer getReportYear();

    /**
     * Returns the calendar month of the aggregated cohort (1–12).
     *
     * @return month number
     */
    Integer getReportMonth();

    /**
     * Returns the total number of leads created during the month.
     *
     * @return new lead count
     */
    Long getNewLeads();

    /**
     * Returns how many leads from the month are currently marked {@code WON}.
     *
     * @return won lead count
     */
    Long getWonLeads();

    /**
     * Returns how many leads from the month are currently marked {@code LOST}.
     *
     * @return lost lead count
     */
    Long getLostLeads();
}
