package com.example.crm.entity;

import java.util.Arrays;
import java.util.List;

/**
 * Priority tier assigned to a lead insight.
 */
public enum LeadTier {
    HOT("Hot"),
    WARM("Warm"),
    COLD("Cold");

    public static final int HOT_SCORE_THRESHOLD = 70;
    public static final int WARM_SCORE_THRESHOLD = 40;

    private final String displayLabel;

    LeadTier(String displayLabel) {
        this.displayLabel = displayLabel;
    }

    /**
     * Returns the human-readable label used in the UI and reports.
     *
     * @return display label for this tier
     */
    public String displayLabel() {
        return displayLabel;
    }

    /**
     * Returns all tier labels in enum order ({@code Hot}, {@code Warm}, {@code Cold}).
     *
     * @return immutable list of tier labels
     */
    public static List<String> displayLabels() {
        return Arrays.stream(values())
                .map(LeadTier::displayLabel)
                .toList();
    }

    /**
     * Converts a bounded score to the CRM's fixed temperature tier.
     *
     * @param score score from 0 through 100
     * @return corresponding tier
     * @throws IllegalArgumentException when {@code score} is outside {@code 0..100}
     */
    public static LeadTier fromScore(int score) {
        if (score < 0 || score > 100) {
            throw new IllegalArgumentException("Score must be between 0 and 100.");
        }
        if (score >= HOT_SCORE_THRESHOLD) {
            return HOT;
        }
        if (score >= WARM_SCORE_THRESHOLD) {
            return WARM;
        }
        return COLD;
    }
}
