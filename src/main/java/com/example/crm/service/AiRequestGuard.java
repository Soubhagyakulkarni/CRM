package com.example.crm.service;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;

/**
 * Limits external AI traffic per user and bounds concurrent provider requests.
 */
@Component
public class AiRequestGuard {

    private static final int REQUESTS_PER_WINDOW = 12;
    private static final long WINDOW_MILLIS = 60_000L;
    private static final int MAX_CONCURRENT_REQUESTS = 4;
    private static final long RATE_WINDOW_RETENTION_MILLIS = 10 * WINDOW_MILLIS;

    private final Map<String, RateWindow> userWindows = new HashMap<>();
    private final Semaphore concurrentRequests = new Semaphore(MAX_CONCURRENT_REQUESTS);
    private long lastCleanupAt;

    /**
     * Runs an external provider request within configured in-process limits.
     *
     * @param username authenticated username
     * @param request provider call to execute
     * @param <T> provider result type
     * @return request result
     * @throws AiRequestLimitException when concurrency or per-user rate limits are exceeded
     * @throws IllegalArgumentException when {@code username} is blank
     */
    public <T> T execute(String username, Supplier<T> request) {
        if (!concurrentRequests.tryAcquire()) {
            throw new AiRequestLimitException("AI service is busy. Please try again shortly.");
        }
        try {
            recordRequest(username, System.currentTimeMillis());
            return request.get();
        } finally {
            concurrentRequests.release();
        }
    }

    private synchronized void recordRequest(String username, long now) {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("An authenticated user is required for AI analysis.");
        }
        removeExpiredWindows(now);

        long windowStart = currentWindowStart(now);
        RateWindow window = userWindows.get(username);
        if (window == null || !window.isSameWindow(windowStart)) {
            userWindows.put(username, new RateWindow(windowStart, 1));
            return;
        }
        if (window.requestCount() >= REQUESTS_PER_WINDOW) {
            throw new AiRequestLimitException("AI request limit reached. Please try again in a minute.");
        }
        userWindows.put(username, window.incremented());
    }

    private long currentWindowStart(long now) {
        return now - now % WINDOW_MILLIS;
    }

    private void removeExpiredWindows(long now) {
        if (now - lastCleanupAt < WINDOW_MILLIS) {
            return;
        }
        userWindows.entrySet().removeIf(entry -> entry.getValue().isExpired(now));
        lastCleanupAt = now;
    }

    private record RateWindow(long windowStart, int requestCount) {

        private boolean isSameWindow(long targetWindowStart) {
            return windowStart == targetWindowStart;
        }

        private boolean isExpired(long now) {
            return now - windowStart > RATE_WINDOW_RETENTION_MILLIS;
        }

        private RateWindow incremented() {
            return new RateWindow(windowStart, requestCount + 1);
        }
    }
}
