package com.example.crm.dto;

import com.example.crm.entity.InsightSource;

import java.io.Serializable;

/**
 * Analysis result plus its trusted origin for persistence.
 *
 * @param analysis validated analysis data
 * @param source whether the result came from AI or rules
 */
public record LeadAnalysisOutcome(LeadAnalysisResult analysis, InsightSource source) implements Serializable {
    private static final long serialVersionUID = 1L;
}
