package com.example.crm.dto;

import com.example.crm.entity.LeadUrgency;

/**
 * Normalized urgency values returned by lead analysis.
 */
public enum UrgencyLevel {
    LOW,
    MEDIUM,
    HIGH,
    UNKNOWN;

    /**
     * Converts a persisted {@link LeadUrgency} value to its form/DTO equivalent.
     *
     * @param urgency persisted urgency, possibly {@code null}
     * @return matching {@link UrgencyLevel}, or {@link #UNKNOWN} when {@code null}
     */
    public static UrgencyLevel fromLeadUrgency(LeadUrgency urgency) {
        return urgency == null ? UNKNOWN : valueOf(urgency.name());
    }

    /**
     * Converts this form/DTO urgency to its persisted {@link LeadUrgency} equivalent.
     *
     * @return matching {@link LeadUrgency}
     */
    public LeadUrgency toLeadUrgency() {
        return LeadUrgency.valueOf(name());
    }
}
