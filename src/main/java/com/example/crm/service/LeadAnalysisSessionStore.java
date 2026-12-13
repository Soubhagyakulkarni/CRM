package com.example.crm.service;

import com.example.crm.dto.LeadAnalysisOutcome;
import com.example.crm.dto.LeadAnalysisSession;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Keeps a small, expiring set of analyses per browser session for multi-tab use.
 */
@Component
public class LeadAnalysisSessionStore {

    private static final String SESSION_ATTRIBUTE = "leadCopilotAnalyses";
    private static final int MAX_ANALYSES_PER_SESSION = 10;
    private static final Duration ANALYSIS_TTL = Duration.ofMinutes(15);

    /**
     * Stores an analysis snapshot and returns its opaque form token.
     *
     * @param session browser session
     * @param rawNotes exact analyzed source notes
     * @param outcome validated result and its source
     * @return session-bound analysis snapshot
     */
    public LeadAnalysisSession store(
            HttpSession session,
            String rawNotes,
            LeadAnalysisOutcome outcome) {
        Instant now = Instant.now();
        synchronized (session) {
            Map<String, LeadAnalysisSession> analyses = activeAnalyses(session, now);
            evictOldestIfAtCapacity(analyses);
            LeadAnalysisSession analysis = new LeadAnalysisSession(
                    UUID.randomUUID().toString(),
                    rawNotes,
                    outcome,
                    now.plus(ANALYSIS_TTL));
            analyses.put(analysis.id(), analysis);
            session.setAttribute(SESSION_ATTRIBUTE, analyses);
            return analysis;
        }
    }

    /**
     * Finds an unexpired analysis for this browser session.
     *
     * @param session browser session
     * @param analysisId opaque analysis token
     * @return matching analysis or {@code null} when absent or expired
     */
    public LeadAnalysisSession find(HttpSession session, String analysisId) {
        if (analysisId == null) {
            return null;
        }
        Instant now = Instant.now();
        synchronized (session) {
            Map<String, LeadAnalysisSession> analyses = activeAnalyses(session, now);
            LeadAnalysisSession analysis = analyses.get(analysisId);
            if (analysis == null) {
                session.setAttribute(SESSION_ATTRIBUTE, analyses);
                return null;
            }
            return analysis;
        }
    }

    /**
     * Removes a completed analysis from the browser session.
     *
     * @param session browser session
     * @param analysisId opaque analysis token
     */
    public void remove(HttpSession session, String analysisId) {
        if (analysisId == null) {
            return;
        }
        Instant now = Instant.now();
        synchronized (session) {
            Map<String, LeadAnalysisSession> analyses = activeAnalyses(session, now);
            analyses.remove(analysisId);
            session.setAttribute(SESSION_ATTRIBUTE, analyses);
        }
    }

    private void evictOldestIfAtCapacity(Map<String, LeadAnalysisSession> analyses) {
        while (analyses.size() >= MAX_ANALYSES_PER_SESSION) {
            analyses.remove(analyses.keySet().iterator().next());
        }
    }

    private Map<String, LeadAnalysisSession> activeAnalyses(HttpSession session, Instant now) {
        Object value = session.getAttribute(SESSION_ATTRIBUTE);
        Map<String, LeadAnalysisSession> active = new LinkedHashMap<>();
        if (value instanceof Map<?, ?> stored) {
            stored.forEach((key, entry) -> {
                if (key instanceof String id
                        && entry instanceof LeadAnalysisSession analysis
                        && analysis.isActiveAt(now)) {
                    active.put(id, analysis);
                }
            });
        }
        return active;
    }
}
