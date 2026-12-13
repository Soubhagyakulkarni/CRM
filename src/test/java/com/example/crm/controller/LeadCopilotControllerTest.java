package com.example.crm.controller;

import com.example.crm.dto.LeadAnalysisOutcome;
import com.example.crm.dto.LeadAnalysisResult;
import com.example.crm.dto.LeadAnalysisSession;
import com.example.crm.dto.LeadCopilotForm;
import com.example.crm.dto.UrgencyLevel;
import com.example.crm.entity.InsightSource;
import com.example.crm.entity.LeadTier;
import com.example.crm.service.AiLeadService;
import com.example.crm.service.LeadAnalysisSessionStore;
import com.example.crm.service.LeadCopilotWorkflowService;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.math.BigDecimal;
import java.security.Principal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests note analysis and guards against saving an expired server-side analysis.
 */
class LeadCopilotControllerTest {

    @Test
    void analyzeStoresTrustedSnapshotAndAppliesSuggestions() {
        AiLeadService aiLeadService = mock(AiLeadService.class);
        LeadCopilotWorkflowService workflowService = mock(LeadCopilotWorkflowService.class);
        LeadAnalysisSessionStore analysisSessionStore = mock(LeadAnalysisSessionStore.class);
        HttpSession session = mock(HttpSession.class);
        LeadAnalysisResult result = new LeadAnalysisResult(
                "Ava Stone", "Northwind", "CRM seats", new BigDecimal("25000"),
                UrgencyLevel.HIGH, 82, LeadTier.HOT, List.of("Urgent purchase"),
                "Schedule a discovery call.", "Hello Ava, thanks for speaking with us.");
        LeadAnalysisOutcome outcome = new LeadAnalysisOutcome(result, InsightSource.AI);
        when(aiLeadService.analyzeNotesWithSource("Call notes", false, "seller")).thenReturn(outcome);
        LeadAnalysisSession snapshot = new LeadAnalysisSession(
                "analysis-1", "Call notes", outcome, Instant.now().plusSeconds(900));
        when(analysisSessionStore.store(session, "Call notes", outcome)).thenReturn(snapshot);
        LeadCopilotController controller = new LeadCopilotController(
                aiLeadService, workflowService, analysisSessionStore);
        LeadCopilotForm form = new LeadCopilotForm();
        form.setRawNotes("Call notes");
        BindingResult bindingResult = new BeanPropertyBindingResult(form, "form");
        ExtendedModelMap model = new ExtendedModelMap();

        String view = controller.analyze(
                form, bindingResult, (Principal) () -> "seller", session, model);

        assertEquals("lead-copilot/index", view);
        assertFalse(bindingResult.hasErrors());
        assertEquals("Ava Stone", form.getName());
        assertEquals("Northwind", form.getCompany());
        assertEquals(UrgencyLevel.HIGH, form.getUrgency());
        assertEquals("AI", model.get("analysisSource"));
        assertEquals("Hot", model.get("tierLabel"));
        assertTrue(form.getAnalysisId() != null && !form.getAnalysisId().isBlank());
        verify(analysisSessionStore).store(session, "Call notes", outcome);
    }

    @Test
    void saveRejectsMissingAnalysisAndDoesNotPersist() {
        AiLeadService aiLeadService = mock(AiLeadService.class);
        LeadCopilotWorkflowService workflowService = mock(LeadCopilotWorkflowService.class);
        LeadAnalysisSessionStore analysisSessionStore = mock(LeadAnalysisSessionStore.class);
        HttpSession session = mock(HttpSession.class);
        when(analysisSessionStore.find(session, null)).thenReturn(null);
        LeadCopilotController controller = new LeadCopilotController(
                aiLeadService, workflowService, analysisSessionStore);
        LeadCopilotForm form = new LeadCopilotForm();
        BindingResult bindingResult = new BeanPropertyBindingResult(form, "form");
        ExtendedModelMap model = new ExtendedModelMap();

        String view = controller.save(
                form,
                bindingResult,
                (Principal) () -> "seller",
                session,
                model,
                new RedirectAttributesModelMap());

        assertEquals("lead-copilot/index", view);
        assertTrue(bindingResult.hasGlobalErrors());
        verify(workflowService, never()).saveReviewedLead(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                anyString());
    }
}
