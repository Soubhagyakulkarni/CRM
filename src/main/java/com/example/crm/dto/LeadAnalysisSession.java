package com.example.crm.dto;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/**
 * Server-side snapshot that binds reviewed edits to the analysis that produced them.
 *
 * @param id random form token
 * @param rawNotes exact notes analyzed
 * @param outcome validated analysis and trusted source
 * @param expiresAt time after which this temporary analysis cannot be saved
 */
public record LeadAnalysisSession(
        String id,
        String rawNotes,
        LeadAnalysisOutcome outcome,
        Instant expiresAt) implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * Returns whether this snapshot has not expired at the supplied instant.
     *
     * @param now reference timestamp
     * @return {@code true} when an expiration time is present and strictly after {@code now}
     */
    public boolean isActiveAt(Instant now) {
        return expiresAt != null && expiresAt.isAfter(now);
    }

    /**
     * Checks whether this snapshot matches the supplied form analysis token.
     *
     * @param analysisId form token to compare
     * @return {@code true} when {@code analysisId} is non-null and equals {@link #id()}
     */
    public boolean matchesId(String analysisId) {
        return analysisId != null && Objects.equals(id, analysisId);
    }

    /**
     * Checks whether the submitted notes match the exact notes used to create this snapshot.
     *
     * @param submittedNotes raw notes from the form
     * @return {@code true} when the notes match exactly
     */
    public boolean matchesRawNotes(String submittedNotes) {
        return Objects.equals(rawNotes, submittedNotes);
    }
}
