package com.example.crm.dto;

import com.example.crm.entity.LeadTier;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.io.Serializable;
import java.util.List;

/**
 * Validated result returned by AI or rule-based lead analysis.
 *
 * @param name extracted lead name, or null when absent in the notes
 * @param company extracted company, or null when absent in the notes
 * @param need extracted lead need, or null when absent in the notes
 * @param budget extracted budget, or null when absent in the notes
 * @param urgency normalized urgency
 * @param score score from 0 to 100
 * @param tier Hot, Warm, or Cold tier
 * @param scoreReasons concise reasons for the score
 * @param nextAction suggested next action
 * @param draftEmail editable email draft, possibly empty
 */
public record LeadAnalysisResult(
        @Size(max = 120) String name,
        @Size(max = 150) String company,
        @Size(max = 2000) String need,
        @DecimalMin("0.0") @Digits(integer = 12, fraction = 2) BigDecimal budget,
        @NotNull UrgencyLevel urgency,
        @Min(0) @Max(100) int score,
        @NotNull LeadTier tier,
        @NotEmpty @Size(max = 8) List<@NotBlank @Size(max = 400) String> scoreReasons,
        @NotBlank @Size(max = 2000) String nextAction,
        @NotNull @Size(max = 8000) String draftEmail) implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * Copies the score reasons so callers cannot mutate a completed result.
     */
    public LeadAnalysisResult {
        if (scoreReasons != null) {
            scoreReasons = List.copyOf(scoreReasons);
        }
    }
}
