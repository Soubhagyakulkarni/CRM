package com.example.crm.service.llm;

/**
 * Signals a safe-to-handle failure while calling an LLM provider.
 */
public class LlmClientException extends RuntimeException {

    /**
     * Creates an exception with a sanitized description.
     *
     * @param message safe error description
     */
    public LlmClientException(String message) {
        super(message);
    }

    /**
     * Creates an exception with a sanitized description and internal cause.
     *
     * @param message safe error description
     * @param cause underlying provider or transport exception
     */
    public LlmClientException(String message, Throwable cause) {
        super(message, cause);
    }
}
