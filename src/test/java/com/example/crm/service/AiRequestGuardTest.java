package com.example.crm.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AiRequestGuardTest {

    @Test
    void limitsEachUserIndependentlyToTwelveRequestsPerMinute() {
        AiRequestGuard guard = new AiRequestGuard();

        for (int request = 0; request < 12; request++) {
            assertEquals("ok", guard.execute("seller", () -> "ok"));
        }

        assertThrows(AiRequestLimitException.class, () -> guard.execute("seller", () -> "blocked"));
        assertEquals("ok", guard.execute("another-seller", () -> "ok"));
    }
}
