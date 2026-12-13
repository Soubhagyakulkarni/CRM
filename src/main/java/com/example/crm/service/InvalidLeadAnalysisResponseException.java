package com.example.crm.service;

/**
 * Signals that an LLM response does not match the lead-analysis schema.
 */
public class InvalidLeadAnalysisResponseException extends RuntimeException {

    /**
     * Creates an exception without including model output or lead data.
     *
     * @param message safe validation description
     */
    public InvalidLeadAnalysisResponseException(String message) {
        super(message);
    }
}
