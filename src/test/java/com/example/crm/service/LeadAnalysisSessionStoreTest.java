package com.example.crm.service;

import com.example.crm.dto.LeadAnalysisOutcome;
import com.example.crm.dto.LeadAnalysisResult;
import com.example.crm.dto.LeadAnalysisSession;
import com.example.crm.dto.UrgencyLevel;
import com.example.crm.entity.InsightSource;
import com.example.crm.entity.LeadTier;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LeadAnalysisSessionStoreTest {

    @Test
    void storesIndependentAnalysesAndEvictsOldestWhenSessionLimitIsReached() {
        LeadAnalysisSessionStore store = new LeadAnalysisSessionStore();
        HttpSession firstSession = sessionWithAttributes();
        HttpSession secondSession = sessionWithAttributes();

        LeadAnalysisSession first = store.store(firstSession, "notes 1", outcome());
        LeadAnalysisSession second = store.store(firstSession, "notes 2", outcome());

        assertNotNull(store.find(firstSession, first.id()));
        assertNull(store.find(secondSession, first.id()));

        LeadAnalysisSession oldest = first;
        for (int index = 0; index < 9; index++) {
            store.store(firstSession, "notes " + (index + 3), outcome());
        }

        assertNull(store.find(firstSession, oldest.id()));
        assertNotNull(store.find(firstSession, second.id()));
    }

    @Test
    void refusesAnExpiredAnalysisSnapshot() {
        LeadAnalysisSessionStore store = new LeadAnalysisSessionStore();
        HttpSession session = sessionWithAttributes();
        LeadAnalysisSession expired = new LeadAnalysisSession(
                "expired", "old notes", outcome(), Instant.now().minusSeconds(1));
        when(session.getAttribute("leadCopilotAnalyses"))
                .thenReturn(Map.of(expired.id(), expired));

        assertNull(store.find(session, expired.id()));
    }

    private HttpSession sessionWithAttributes() {
        HttpSession session = mock(HttpSession.class);
        Map<String, Object> attributes = new HashMap<>();
        when(session.getAttribute(anyString())).thenAnswer(invocation ->
                attributes.get(invocation.getArgument(0)));
        doAnswer(invocation -> {
            attributes.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(session).setAttribute(anyString(), org.mockito.ArgumentMatchers.any());
        return session;
    }

    private LeadAnalysisOutcome outcome() {
        LeadAnalysisResult result = new LeadAnalysisResult(
                null, null, null, null, UrgencyLevel.UNKNOWN, 0, LeadTier.COLD,
                List.of("No details"), "Follow up.", "");
        return new LeadAnalysisOutcome(result, InsightSource.RULE_BASED);
    }
}
