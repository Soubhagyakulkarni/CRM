package com.example.crm.integration;

import com.example.crm.dto.LeadCopilotForm;
import com.example.crm.entity.InsightSource;
import com.example.crm.entity.Lead;
import com.example.crm.entity.LeadInsight;
import com.example.crm.entity.LeadTier;
import com.example.crm.entity.Reminder;
import com.example.crm.entity.ReminderStatus;
import com.example.crm.entity.Role;
import com.example.crm.entity.User;
import com.example.crm.repository.LeadInsightRepository;
import com.example.crm.repository.LeadRepository;
import com.example.crm.repository.ReminderRepository;
import com.example.crm.repository.UserRepository;
import com.example.crm.scheduler.ReminderEmailScheduler;
import com.example.crm.service.llm.LlmClient;
import com.example.crm.service.llm.LlmClientException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full-stack integration tests wired against an in-memory H2 database with mocked external I/O.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:crm-integration;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.task.scheduling.enabled=false",
        "crm.ai.openai.external-processing-enabled=true",
        "crm.ai.openai.api-key=",
        "crm.reminders.mode=SMTP",
        "spring.mail.host=localhost",
        "crm.reminders.from=crm@example.com"
})
@AutoConfigureMockMvc
class LeadCopilotAndReminderIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private LeadRepository leadRepository;

    @Autowired
    private LeadInsightRepository leadInsightRepository;

    @Autowired
    private ReminderRepository reminderRepository;

    @Autowired
    private ReminderEmailScheduler reminderEmailScheduler;

    @MockitoBean
    private LlmClient llmClient;

    @MockitoBean
    private JavaMailSender javaMailSender;

    private User salesUser;

    @BeforeEach
    void setUp() {
        reminderRepository.deleteAll();
        leadInsightRepository.deleteAll();
        leadRepository.deleteAll();
        userRepository.deleteAll();

        salesUser = userRepository.saveAndFlush(new User(
                "seller", "encoded-password", "seller@example.com", Role.SALES));
    }

    @Test
    void analyzesWithMockedAiRecalculatesEditedScoreAndSavesLeadInsightAndReminder() throws Exception {
        String rawNotes = "Spoke with Ava Stone at Northwind about CRM seats.";
        when(llmClient.complete(anyString())).thenReturn("""
                {
                  "name": "Ava Stone",
                  "company": "Northwind",
                  "need": "CRM seats",
                  "budget": 10000,
                  "urgency": "LOW",
                  "score": 25,
                  "tier": "COLD",
                  "scoreReasons": ["Initial low urgency estimate"],
                  "nextAction": "Send product overview.",
                  "draftEmail": "Hi Ava, here is the CRM overview."
                }
                """);

        MockHttpSession session = new MockHttpSession();
        MvcResult analyzeResult = mockMvc.perform(post("/lead-copilot/analyze")
                        .session(session)
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("rawNotes", rawNotes)
                        .param("externalAiConsent", "true"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("analysisSource", "AI"))
                .andExpect(model().attribute("tierLabel", "Cold"))
                .andReturn();

        LeadCopilotForm analyzedForm = (LeadCopilotForm) analyzeResult.getModelAndView()
                .getModel().get("form");
        assertNotNull(analyzedForm.getAnalysisId());

        String futureDueDate = LocalDateTime.now().plusDays(1).withSecond(0).withNano(0).toString();
        mockMvc.perform(post("/lead-copilot/save")
                        .session(session)
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("analysisId", analyzedForm.getAnalysisId())
                        .param("rawNotes", rawNotes)
                        .param("name", "Ava Stone")
                        .param("company", "Northwind")
                        .param("email", "ava@northwind.example")
                        .param("need", "CRM seats")
                        .param("budget", "100000")
                        .param("urgency", "HIGH")
                        .param("nextAction", "Schedule executive demo.")
                        .param("draftEmail", "Hi Ava, let's schedule a demo.")
                        .param("createReminder", "true")
                        .param("reminderDueDate", futureDueDate))
                .andExpect(status().is3xxRedirection());

        List<Lead> leads = leadRepository.findAll();
        assertEquals(1, leads.size());
        Lead savedLead = leads.get(0);
        assertEquals("Ava Stone", savedLead.getName());
        assertEquals(salesUser.getId(), savedLead.getAssignedUser().getId());

        List<LeadInsight> insights = leadInsightRepository.findByLead_IdOrderByCreatedAtDesc(savedLead.getId());
        assertEquals(1, insights.size());
        LeadInsight insight = insights.get(0);
        assertEquals(InsightSource.AI, insight.getSource());
        assertEquals(InsightSource.RULE_BASED, insight.getScoreSource());
        assertEquals(55, insight.getScore());
        assertEquals(LeadTier.WARM, insight.getTier());

        List<Reminder> reminders = reminderRepository.findAll();
        assertEquals(1, reminders.size());
        assertEquals(ReminderStatus.PENDING, reminders.get(0).getStatus());
        assertEquals("Schedule executive demo.", reminders.get(0).getMessage());
    }

    @Test
    void fallsBackToRuleBasedScoringOnAiTimeoutAndInvalidJsonThenPersistsSafely() throws Exception {
        String rawNotes = "Urgent this week; budget $50,000 for CRM seats.";
        when(llmClient.complete(anyString()))
                .thenThrow(new LlmClientException("Timeout", new SocketTimeoutException("Read timed out")))
                .thenReturn("Not valid JSON at all");

        MockHttpSession timeoutSession = new MockHttpSession();
        mockMvc.perform(post("/lead-copilot/analyze")
                        .session(timeoutSession)
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("rawNotes", rawNotes)
                        .param("externalAiConsent", "true"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("analysisSource", "Rule-based"))
                .andExpect(model().attribute("tierLabel", "Warm"));

        MockHttpSession invalidJsonSession = new MockHttpSession();
        MvcResult invalidJsonAnalyze = mockMvc.perform(post("/lead-copilot/analyze")
                        .session(invalidJsonSession)
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("rawNotes", rawNotes)
                        .param("externalAiConsent", "true"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("analysisSource", "Rule-based"))
                .andReturn();

        LeadCopilotForm form = (LeadCopilotForm) invalidJsonAnalyze.getModelAndView()
                .getModel().get("form");

        mockMvc.perform(post("/lead-copilot/save")
                        .session(invalidJsonSession)
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("analysisId", form.getAnalysisId())
                        .param("rawNotes", rawNotes)
                        .param("name", "Sam Rivera")
                        .param("budget", "50000")
                        .param("urgency", "HIGH")
                        .param("nextAction", "Call Sam today.")
                        .param("draftEmail", ""))
                .andExpect(status().is3xxRedirection());

        List<LeadInsight> insights = leadInsightRepository.findAll();
        assertEquals(1, insights.size());
        assertEquals(InsightSource.RULE_BASED, insights.get(0).getSource());
        assertEquals(InsightSource.RULE_BASED, insights.get(0).getScoreSource());
    }

    @Test
    void rejectsInvalidNotesAndModifiedNotesWithoutPersistingData() throws Exception {
        mockMvc.perform(post("/lead-copilot/analyze")
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("rawNotes", ""))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("form", "rawNotes"));

        MockHttpSession session = new MockHttpSession();
        MvcResult analyzeResult = mockMvc.perform(post("/lead-copilot/analyze")
                        .session(session)
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("rawNotes", "Budget $10,000."))
                .andExpect(status().isOk())
                .andReturn();

        LeadCopilotForm form = (LeadCopilotForm) analyzeResult.getModelAndView().getModel().get("form");

        mockMvc.perform(post("/lead-copilot/save")
                        .session(session)
                        .with(user("seller").roles("SALES"))
                        .with(csrf())
                        .param("analysisId", form.getAnalysisId())
                        .param("rawNotes", "Tampered notes after analysis.")
                        .param("name", "Sam Rivera")
                        .param("urgency", "UNKNOWN")
                        .param("nextAction", "Follow up.")
                        .param("draftEmail", ""))
                .andExpect(status().isOk())
                .andExpect(model().hasErrors())
                .andExpect(content().string(containsString("Notes changed after analysis")));

        assertEquals(0, leadRepository.count());
        assertEquals(0, leadInsightRepository.count());
    }

    @Test
    void schedulerRecoversExpiredClaimsSendsDueRemindersAndSkipsFutureOnes() {
        Lead lead = createLead("Ava Stone");

        Reminder duePending = new Reminder();
        duePending.setLead(lead);
        duePending.setAssignedUser(salesUser);
        duePending.setDueDate(LocalDateTime.now().minusMinutes(5));
        duePending.setMessage("Call Ava.");
        duePending.setStatus(ReminderStatus.PENDING);
        duePending = reminderRepository.saveAndFlush(duePending);

        Reminder expiredProcessing = new Reminder();
        expiredProcessing.setLead(lead);
        expiredProcessing.setAssignedUser(salesUser);
        expiredProcessing.setDueDate(LocalDateTime.now().minusMinutes(30));
        expiredProcessing.setMessage("Send deck.");
        expiredProcessing.setStatus(ReminderStatus.PROCESSING);
        expiredProcessing.setProcessingStartedAt(LocalDateTime.now().minusMinutes(20));
        expiredProcessing.setProcessingToken("crashed-worker");
        expiredProcessing = reminderRepository.saveAndFlush(expiredProcessing);

        Reminder futurePending = new Reminder();
        futurePending.setLead(lead);
        futurePending.setAssignedUser(salesUser);
        futurePending.setDueDate(LocalDateTime.now().plusHours(2));
        futurePending.setMessage("Future follow-up.");
        futurePending.setStatus(ReminderStatus.PENDING);
        futurePending = reminderRepository.saveAndFlush(futurePending);

        reminderEmailScheduler.processDueReminders();

        verify(javaMailSender, times(2)).send(any(SimpleMailMessage.class));

        Reminder reloadedDue = reminderRepository.findById(duePending.getId()).orElseThrow();
        assertEquals(ReminderStatus.SENT, reloadedDue.getStatus());
        assertNull(reloadedDue.getProcessingToken());

        Reminder reloadedExpired = reminderRepository.findById(expiredProcessing.getId()).orElseThrow();
        assertEquals(ReminderStatus.SENT, reloadedExpired.getStatus());
        assertNull(reloadedExpired.getProcessingToken());

        Reminder reloadedFuture = reminderRepository.findById(futurePending.getId()).orElseThrow();
        assertEquals(ReminderStatus.PENDING, reloadedFuture.getStatus());
    }

    @Test
    void schedulerMarksDueReminderFailedWhenMailSenderThrows() {
        Lead lead = createLead("Jordan Lee");
        Reminder duePending = new Reminder();
        duePending.setLead(lead);
        duePending.setAssignedUser(salesUser);
        duePending.setDueDate(LocalDateTime.now().minusMinutes(1));
        duePending.setMessage("Send contract.");
        duePending.setStatus(ReminderStatus.PENDING);
        duePending = reminderRepository.saveAndFlush(duePending);

        doThrow(new MailSendException("SMTP unavailable"))
                .when(javaMailSender).send(any(SimpleMailMessage.class));

        reminderEmailScheduler.processDueReminders();

        Reminder failed = reminderRepository.findById(duePending.getId()).orElseThrow();
        assertEquals(ReminderStatus.FAILED, failed.getStatus());
        assertNull(failed.getProcessingToken());
    }

    private Lead createLead(String name) {
        Lead lead = new Lead();
        lead.setName(name);
        lead.setCompany("Northwind");
        lead.setBudget(new BigDecimal("50000"));
        lead.setAssignedUser(salesUser);
        return leadRepository.saveAndFlush(lead);
    }
}
