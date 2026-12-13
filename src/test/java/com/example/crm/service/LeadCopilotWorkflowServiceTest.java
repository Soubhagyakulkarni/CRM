package com.example.crm.service;

import com.example.crm.dto.LeadAnalysisOutcome;
import com.example.crm.dto.LeadAnalysisResult;
import com.example.crm.dto.LeadAnalysisSession;
import com.example.crm.dto.LeadCopilotForm;
import com.example.crm.dto.UrgencyLevel;
import com.example.crm.entity.InsightSource;
import com.example.crm.entity.Lead;
import com.example.crm.entity.LeadInsight;
import com.example.crm.entity.Role;
import com.example.crm.entity.LeadTier;
import com.example.crm.entity.User;
import com.example.crm.config.RuleBasedScoringProperties;
import com.example.crm.repository.LeadInsightRepository;
import com.example.crm.repository.LeadRepository;
import com.example.crm.repository.ReminderRepository;
import com.example.crm.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Optional;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests that sales users cannot edit leads without an assigned owner.
 */
class LeadCopilotWorkflowServiceTest {

    @Test
    void assignsNewLeadToRoundRobinSalesUser() {
        LeadRepository leadRepository = mock(LeadRepository.class);
        LeadInsightRepository insightRepository = mock(LeadInsightRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        RoundRobinLeadAssignmentService assignmentService = mock(RoundRobinLeadAssignmentService.class);
        User admin = new User("admin", "encoded", "admin@example.com", Role.ADMIN);
        User sales = new User("seller", "encoded", "seller@example.com", Role.SALES);
        sales.setId(9L);
        when(userRepository.findByUsername("admin")).thenReturn(Optional.of(admin));
        when(assignmentService.nextSalesUser()).thenReturn(sales);
        when(leadRepository.save(any(Lead.class))).thenAnswer(invocation -> {
            Lead lead = invocation.getArgument(0);
            lead.setId(25L);
            return lead;
        });

        LeadCopilotWorkflowService service = new LeadCopilotWorkflowService(
                leadRepository,
                insightRepository,
                mock(ReminderRepository.class),
                userRepository,
                assignmentService,
                mock(RuleBasedScoringService.class));
        LeadCopilotForm form = new LeadCopilotForm();
        form.setAnalysisId("snapshot-1");
        form.setRawNotes("New lead notes");
        form.setName("Avery Smith");
        form.setUrgency(UrgencyLevel.UNKNOWN);
        form.setNextAction("Schedule a discovery call.");
        LeadAnalysisResult result = new LeadAnalysisResult(
                "Avery Smith", null, null, null, UrgencyLevel.UNKNOWN, 20, LeadTier.COLD,
                List.of("No urgency or budget provided"), "Schedule a discovery call.", "");
        LeadAnalysisSession analysisSession = new LeadAnalysisSession(
                "snapshot-1",
                "New lead notes",
                new LeadAnalysisOutcome(result, InsightSource.RULE_BASED),
                Instant.now().plusSeconds(900));

        Long savedLeadId = service.saveReviewedLead(form, analysisSession, "admin");

        assertEquals(25L, savedLeadId);
        var leadCaptor = org.mockito.ArgumentCaptor.forClass(Lead.class);
        verify(leadRepository).save(leadCaptor.capture());
        assertSame(sales, leadCaptor.getValue().getAssignedUser());
        verify(insightRepository).save(any(LeadInsight.class));
    }

    @Test
    void deniesSalesUserWhenLeadHasNoAssignedOwner() {
        LeadRepository leadRepository = mock(LeadRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        LeadCopilotWorkflowService service = new LeadCopilotWorkflowService(
                leadRepository,
                mock(LeadInsightRepository.class),
                mock(ReminderRepository.class),
                userRepository,
                mock(RoundRobinLeadAssignmentService.class),
                mock(RuleBasedScoringService.class));
        User user = new User("seller", "encoded", "seller@example.com", Role.SALES);
        user.setId(5L);
        Lead lead = new Lead();
        when(userRepository.findByUsername("seller")).thenReturn(Optional.of(user));
        when(leadRepository.findById(10L)).thenReturn(Optional.of(lead));

        assertThrows(AccessDeniedException.class, () -> service.loadLeadForEdit(10L, "seller"));
    }

    @Test
    void recalculatesScoreAfterReviewedScoringFieldsChange() {
        LeadRepository leadRepository = mock(LeadRepository.class);
        LeadInsightRepository insightRepository = mock(LeadInsightRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        User seller = new User("seller", "encoded", "seller@example.com", Role.SALES);
        seller.setId(5L);
        Lead lead = new Lead();
        lead.setId(10L);
        lead.setAssignedUser(seller);
        when(userRepository.findByUsername("seller")).thenReturn(Optional.of(seller));
        when(leadRepository.findById(10L)).thenReturn(Optional.of(lead));
        when(leadRepository.save(any(Lead.class))).thenAnswer(invocation -> invocation.getArgument(0));
        RuleBasedScoringService scorer = new RuleBasedScoringService(new RuleBasedScoringProperties());
        LeadCopilotWorkflowService service = new LeadCopilotWorkflowService(
                leadRepository,
                insightRepository,
                mock(ReminderRepository.class),
                userRepository,
                mock(RoundRobinLeadAssignmentService.class),
                scorer);

        LeadCopilotForm form = new LeadCopilotForm();
        form.setLeadId(10L);
        form.setAnalysisId("snapshot-2");
        form.setRawNotes("Budget owner needs CRM; urgent this week.");
        form.setName("Avery Smith");
        form.setBudget(new java.math.BigDecimal("10000"));
        form.setUrgency(UrgencyLevel.HIGH);
        form.setNeed("CRM");
        form.setNextAction("Call the budget owner.");
        form.setDraftEmail("Hello Avery");
        LeadAnalysisResult original = new LeadAnalysisResult(
                "Avery Smith", null, "CRM", new java.math.BigDecimal("1000"),
                UrgencyLevel.LOW, 20, LeadTier.COLD, List.of("Original AI score"),
                "Follow up.", "");
        LeadAnalysisSession analysisSession = new LeadAnalysisSession(
                "snapshot-2",
                form.getRawNotes(),
                new LeadAnalysisOutcome(original, InsightSource.AI),
                Instant.now().plusSeconds(900));

        service.saveReviewedLead(form, analysisSession, "seller");

        var insightCaptor = org.mockito.ArgumentCaptor.forClass(LeadInsight.class);
        verify(insightRepository).save(insightCaptor.capture());
        assertEquals(55, insightCaptor.getValue().getScore());
        assertEquals(LeadTier.WARM, insightCaptor.getValue().getTier());
        assertEquals(InsightSource.AI, insightCaptor.getValue().getSource());
        assertEquals(InsightSource.RULE_BASED, insightCaptor.getValue().getScoreSource());
    }
}
