package com.example.crm.dto;

import java.math.BigDecimal;

/**
 * Facts used by the offline scoring rules.
 *
 * @param budget known lead budget, or null when unknown
 * @param notes notes searched for urgency keywords
 * @param decisionMakerMentioned whether a decision-maker is known to be involved
 * @param daysSinceLastContact age of the last contact, or null when unknown
 * @param previousInteractions number of earlier interactions
 */
public record LeadScoringInput(
        BigDecimal budget,
        String notes,
        boolean decisionMakerMentioned,
        Integer daysSinceLastContact,
        int previousInteractions) {
}
