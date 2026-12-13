package com.example.crm.scheduler;

/**
 * Selects actual SMTP delivery or explicit local log-only processing.
 */
public enum ReminderDeliveryMode {
    SMTP,
    LOG_ONLY
}
