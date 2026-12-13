package com.example.crm.controller;

import com.example.crm.config.SecurityConfig;
import com.example.crm.dto.LeadAnalysisOutcome;
import com.example.crm.dto.LeadAnalysisResult;
import com.example.crm.dto.LeadAnalysisSession;
import com.example.crm.dto.LeadCopilotForm;
import com.example.crm.dto.ManagerDashboardData;
import com.example.crm.dto.UrgencyLevel;
import com.example.crm.entity.InsightSource;
import com.example.crm.entity.Lead;
import com.example.crm.entity.LeadTier;
import com.example.crm.entity.LeadUrgency;
import com.example.crm.repository.UserRepository;
import com.example.crm.service.AiLeadService;
import com.example.crm.service.AiRequestLimitException;
import com.example.crm.service.LeadAnalysisSessionStore;
import com.example.crm.service.LeadCopilotWorkflowService;
import com.example.crm.service.ManagerDashboardService;
import jakarta.persistence.EntityNotFoundException;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasProperty;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * MockMvc tests for {@link LeadCopilotController}, dashboard access, validation, and error handling.
 */
@WebMvcTest(controllers = {
        LeadCopilotController.class,
        ManagerDashboardController.class,
        CrmHomeController.class
})
@Import(SecurityConfig.class)
class LeadCopilotMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AiLeadService aiLeadService;

    @MockitoBean
    private LeadCopilotWorkflowService workflowService;

    @MockitoBean
    private LeadAnalysisSessionStore analysisSessionStore;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private ManagerDashboardService managerDashboardService;

    @Test
    void redirectsUnauthenticatedUsersToLogin() throws Exception {
        mockMvc.perform(get("/lead-copilot"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void rendersCopilotForSalesUsers() throws Exception {
        mockMvc.perform(get("/lead-copilot").with(user("seller").roles("SALES")))
                .andExpect(status().isOk())
                .andExpect(view().name("lead-copilot/index"))
                .andExpect(content().string(containsString("AI Lead Copilot")));
    }

    @Test
    void preloadsExistingLeadForEditWhenLeadIdIsProvided() throws Exception {
        Lead lead = new Lead();
        lead.setId(42L);
        lead.setName("Jordan Lee");
        lead.setCompany("Acme");
        lead.setUrgency(LeadUrgency.HIGH);
        when(workflowService.loadLeadForEdit(42L, "seller")).thenReturn(lead);

        mockMvc.perform(get("/lead-copilot").param("leadId", "42").with(user("seller").roles("SALES")))
                .andExpect(status().isOk())
                .andExpect(view().name("lead-copilot/index"))
                .andExpect(model().attribute("form", hasProperty("leadId", is(42L))))
                .andExpect(model().attribute("form", hasProperty("name", is("Jordan Lee"))))
                .andExpect(model().attribute("form", hasProperty("company", is("Acme"))))
                .andExpect(model().attribute("form", hasProperty("urgency", is(UrgencyLevel.HIGH))))
                .andExpect(content().string(containsString("value=\"42\"")));
    }

    @Test
    void deniesOtherAuthenticatedRoles() throws Exception {
        mockMvc.perform(get("/lead-copilot").with(user("manager").roles("MANAGER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsAnalyzePostWithoutCsrfToken() throws Exception {
        mockMvc.perform(post("/lead-copilot/analyze")
                        .with(user("seller").roles("SALES"))
                        .param("rawNotes", "Urgent CRM deal"))
                .andExpect(status().isForbidden());
    }

    @Test
    void analyzesNotesAndRendersSuggestionsAndScoreBadge() throws Exception {
        LeadAnalysisResult result = new LeadAnalysisResult(
                "Ava Stone", "Northwind", "CRM seats", new BigDecimal("75000"),
                UrgencyLevel.HIGH, 82, LeadTier.HOT, List.of("Budget and urgency present"),
                "Schedule a demo call.", "Hi Ava, thanks for reaching out.");
        LeadAnalysisOutcome outcome = new LeadAnalysisOutcome(result, InsightSource.AI);
        LeadAnalysisSession snapshot = new LeadAnalysisSession(
                "analysis-1", "Call notes", outcome, Instant.now().plusSeconds(900));
        when(aiLeadService.analyzeNotesWithSource("Call notes", true, "seller")).thenReturn(outcome);
        when(analysisSessionStore.store(any(HttpSession.class), eq("Call notes"), eq(outcome)))
                .thenReturn(snapshot);

        mockMvc.perform(post("/lead-copilot/analyze")
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("rawNotes", "Call notes")
                        .param("externalAiConsent", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name("lead-copilot/index"))
                .andExpect(model().attribute("analysisSource", "AI"))
                .andExpect(model().attribute("tierLabel", "Hot"))
                .andExpect(model().attribute("tierBadgeClass", "text-bg-danger"))
                .andExpect(content().string(containsString("Ava Stone")))
                .andExpect(content().string(containsString("82 / 100")));
    }

    @Test
    void rejectsBlankAndOversizedNotesOnAnalyzeWithoutCallingAiService() throws Exception {
        mockMvc.perform(post("/lead-copilot/analyze")
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("rawNotes", "   "))
                .andExpect(status().isOk())
                .andExpect(view().name("lead-copilot/index"))
                .andExpect(model().attributeHasFieldErrors("form", "rawNotes"));

        mockMvc.perform(post("/lead-copilot/analyze")
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("rawNotes", "x".repeat(LeadCopilotForm.MAX_RAW_NOTES_LENGTH + 1)))
                .andExpect(status().isOk())
                .andExpect(view().name("lead-copilot/index"))
                .andExpect(model().attributeHasFieldErrors("form", "rawNotes"));

        verify(aiLeadService, never()).analyzeNotesWithSource(anyString(), anyBoolean(), anyString());
    }

    @Test
    void savesReviewedLeadAndRedirectsWithFlashMessage() throws Exception {
        MockHttpSession session = new MockHttpSession();
        LeadAnalysisResult result = new LeadAnalysisResult(
                "Ava Stone", "Northwind", "CRM seats", new BigDecimal("25000"),
                UrgencyLevel.HIGH, 75, LeadTier.HOT, List.of("Urgent"),
                "Send proposal.", "Hi Ava");
        LeadAnalysisSession snapshot = new LeadAnalysisSession(
                "analysis-9", "Call notes", new LeadAnalysisOutcome(result, InsightSource.RULE_BASED),
                Instant.now().plusSeconds(900));
        when(analysisSessionStore.find(any(HttpSession.class), eq("analysis-9"))).thenReturn(snapshot);
        when(workflowService.saveReviewedLead(any(LeadCopilotForm.class), eq(snapshot), eq("seller")))
                .thenReturn(55L);
        String futureDueDate = LocalDateTime.now().plusDays(2).withSecond(0).withNano(0).toString();

        mockMvc.perform(post("/lead-copilot/save")
                        .session(session)
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("analysisId", "analysis-9")
                        .param("rawNotes", "Call notes")
                        .param("name", "Ava Stone")
                        .param("email", "ava@northwind.example")
                        .param("budget", "25000")
                        .param("urgency", "HIGH")
                        .param("nextAction", "Send proposal.")
                        .param("draftEmail", "Hi Ava")
                        .param("createReminder", "true")
                        .param("reminderDueDate", futureDueDate))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/lead-copilot?leadId=55"))
                .andExpect(flash().attribute("successMessage", "Lead, insight, and reminder saved."));

        verify(analysisSessionStore).remove(any(HttpSession.class), eq("analysis-9"));
    }

    @Test
    void rejectsSaveWhenAnalysisExpiredOrNotesChanged() throws Exception {
        LeadAnalysisResult result = new LeadAnalysisResult(
                "Ava Stone", null, null, null, UrgencyLevel.UNKNOWN, 10, LeadTier.COLD,
                List.of("No budget"), "Follow up.", "");
        LeadAnalysisSession snapshot = new LeadAnalysisSession(
                "analysis-9", "Original notes", new LeadAnalysisOutcome(result, InsightSource.RULE_BASED),
                Instant.now().plusSeconds(900));
        when(analysisSessionStore.find(any(HttpSession.class), eq("missing"))).thenReturn(null);
        when(analysisSessionStore.find(any(HttpSession.class), eq("analysis-9"))).thenReturn(snapshot);

        mockMvc.perform(post("/lead-copilot/save")
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("analysisId", "missing")
                        .param("rawNotes", "Original notes")
                        .param("name", "Ava Stone")
                        .param("urgency", "UNKNOWN")
                        .param("nextAction", "Follow up.")
                        .param("draftEmail", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("lead-copilot/index"))
                .andExpect(model().hasErrors())
                .andExpect(content().string(containsString("Analysis expired")));

        mockMvc.perform(post("/lead-copilot/save")
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("analysisId", "analysis-9")
                        .param("rawNotes", "Edited notes")
                        .param("name", "Ava Stone")
                        .param("urgency", "UNKNOWN")
                        .param("nextAction", "Follow up.")
                        .param("draftEmail", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("lead-copilot/index"))
                .andExpect(model().hasErrors())
                .andExpect(content().string(containsString("Notes changed after analysis")));

        verify(workflowService, never()).saveReviewedLead(any(), any(), anyString());
    }

    @Test
    void rejectsInvalidSaveFieldsAndPastReminderDueDate() throws Exception {
        LeadAnalysisResult result = new LeadAnalysisResult(
                "Ava Stone", null, null, null, UrgencyLevel.UNKNOWN, 10, LeadTier.COLD,
                List.of("No budget"), "Follow up.", "");
        LeadAnalysisSession snapshot = new LeadAnalysisSession(
                "analysis-9", "Call notes", new LeadAnalysisOutcome(result, InsightSource.RULE_BASED),
                Instant.now().plusSeconds(900));
        when(analysisSessionStore.find(any(HttpSession.class), eq("analysis-9"))).thenReturn(snapshot);
        String pastDueDate = LocalDateTime.now().minusHours(1).withSecond(0).withNano(0).toString();

        mockMvc.perform(post("/lead-copilot/save")
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("analysisId", "analysis-9")
                        .param("rawNotes", "Call notes")
                        .param("name", "")
                        .param("email", "not-an-email")
                        .param("budget", "-10")
                        .param("urgency", "UNKNOWN")
                        .param("nextAction", "")
                        .param("draftEmail", "")
                        .param("createReminder", "true")
                        .param("reminderDueDate", pastDueDate))
                .andExpect(status().isOk())
                .andExpect(view().name("lead-copilot/index"))
                .andExpect(model().attributeHasFieldErrors(
                        "form", "name", "email", "budget", "nextAction", "reminderDueDate"));

        verify(workflowService, never()).saveReviewedLead(any(), any(), anyString());
    }

    @Test
    void rendersFriendlyErrorPagesForRateLimitsMissingLeadsAndAccessDenied() throws Exception {
        when(aiLeadService.analyzeNotesWithSource(anyString(), anyBoolean(), anyString()))
                .thenThrow(new AiRequestLimitException("AI request limit reached."));
        when(workflowService.loadLeadForEdit(999L, "seller"))
                .thenThrow(new EntityNotFoundException("Lead was not found."));
        when(workflowService.loadLeadForEdit(888L, "seller"))
                .thenThrow(new AccessDeniedException("Denied"));

        mockMvc.perform(post("/lead-copilot/analyze")
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("rawNotes", "Call notes"))
                .andExpect(status().isTooManyRequests())
                .andExpect(view().name("error/general"))
                .andExpect(model().attribute("errorCode", 429));

        mockMvc.perform(get("/lead-copilot").param("leadId", "999").with(user("seller").roles("SALES")))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/general"))
                .andExpect(model().attribute("errorCode", 404));

        mockMvc.perform(get("/lead-copilot").param("leadId", "888").with(user("seller").roles("SALES")))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/general"))
                .andExpect(model().attribute("errorCode", 403));
    }

    @Test
    void rendersManagerDashboardForManagerRole() throws Exception {
        when(managerDashboardService.getDashboardData())
                .thenReturn(new ManagerDashboardData(20, 4, 8, 3, 5, List.of()));

        mockMvc.perform(get("/manager/dashboard").with(user("manager").roles("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(view().name("manager/dashboard"))
                .andExpect(content().string(containsString("Pending reminders")));
    }

    @Test
    void exportsCsvForAdminAndDeniesSalesUsers() throws Exception {
        when(managerDashboardService.exportMonthlyLeadReportCsv())
                .thenReturn("Month,New Leads,Won,Lost,Conversion Percentage\r\n");

        mockMvc.perform(get("/manager/dashboard/report.csv").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(content().string(containsString("New Leads")));

        mockMvc.perform(get("/manager/dashboard").with(user("seller").roles("SALES")))
                .andExpect(status().isForbidden());
    }

    @Test
    void routesManagerHomeToTheDashboard() throws Exception {
        mockMvc.perform(get("/").with(user("manager").roles("MANAGER")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/manager/dashboard"));
    }
}
