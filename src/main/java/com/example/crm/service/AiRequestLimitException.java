package com.example.crm.service;

/**
 * Indicates that a user or the application has reached an AI request limit.
 */
public class AiRequestLimitException extends RuntimeException {

    /**
     * Creates a rate-limit or concurrency-limit exception.
     *
     * @param message safe message suitable for an application response
     */
    public AiRequestLimitException(String message) {
        super(message);
    }
}
