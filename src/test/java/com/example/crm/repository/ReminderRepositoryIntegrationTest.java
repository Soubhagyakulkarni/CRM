package com.example.crm.repository;

import com.example.crm.dto.MonthlyLeadAggregate;
import com.example.crm.entity.InsightSource;
import com.example.crm.entity.Lead;
import com.example.crm.entity.LeadInsight;
import com.example.crm.entity.LeadStatus;
import com.example.crm.entity.LeadTier;
import com.example.crm.entity.Reminder;
import com.example.crm.entity.ReminderStatus;
import com.example.crm.entity.Role;
import com.example.crm.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies reminder claim updates and CRM aggregate queries against a real JPA database.
 */
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:crm-repositories;MODE=MySQL;DB_CLOSE_DELAY=-1"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ReminderRepositoryIntegrationTest {

    @Autowired
    private ReminderRepository reminderRepository;

    @Autowired
    private LeadRepository leadRepository;

    @Autowired
    private LeadInsightRepository leadInsightRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager entityManager;

    @Test
    void onlyTheCurrentReminderClaimOwnerCanCompleteTheDelivery() {
        User user = userRepository.saveAndFlush(new User(
                "seller", "encoded", "seller@example.com", Role.SALES));
        Lead lead = leadRepository.saveAndFlush(lead(user, "Avery Smith", LeadStatus.NEW));
        Reminder reminder = new Reminder();
        reminder.setLead(lead);
        reminder.setAssignedUser(user);
        reminder.setDueDate(LocalDateTime.now().minusMinutes(1));
        reminder.setMessage("Call the lead.");
        reminder = reminderRepository.saveAndFlush(reminder);

        assertEquals(1, reminderRepository.claimPendingReminder(
                reminder.getId(),
                LocalDateTime.now(),
                ReminderStatus.PENDING,
                ReminderStatus.PROCESSING,
                "first-worker"));

        assertEquals(0, reminderRepository.completeClaimedReminder(
                reminder.getId(),
                ReminderStatus.SENT,
                ReminderStatus.PROCESSING,
                "stale-worker"));
        assertEquals(1, reminderRepository.completeClaimedReminder(
                reminder.getId(),
                ReminderStatus.SENT,
                ReminderStatus.PROCESSING,
                "first-worker"));

        entityManager.clear();
        Reminder completed = reminderRepository.findById(reminder.getId()).orElseThrow();
        assertEquals(ReminderStatus.SENT, completed.getStatus());
        org.junit.jupiter.api.Assertions.assertNull(completed.getProcessingToken());
    }

    @Test
    void releasesExpiredReminderClaimsAndClearsTheirOwnershipToken() {
        User user = userRepository.saveAndFlush(new User(
                "seller2", "encoded", "seller2@example.com", Role.SALES));
        Lead lead = leadRepository.saveAndFlush(lead(user, "Jordan Lee", LeadStatus.NEW));
        Reminder reminder = new Reminder();
        reminder.setLead(lead);
        reminder.setAssignedUser(user);
        reminder.setDueDate(LocalDateTime.now().minusHours(1));
        reminder.setMessage("Send the proposal.");
        reminder.setStatus(ReminderStatus.PROCESSING);
        reminder.setProcessingStartedAt(LocalDateTime.now().minusMinutes(20));
        reminder.setProcessingToken("abandoned-worker");
        reminder = reminderRepository.saveAndFlush(reminder);

        assertEquals(1, reminderRepository.releaseExpiredClaims(
                LocalDateTime.now().minusMinutes(15),
                ReminderStatus.PENDING,
                ReminderStatus.PROCESSING));

        entityManager.clear();
        Reminder released = reminderRepository.findById(reminder.getId()).orElseThrow();
        assertEquals(ReminderStatus.PENDING, released.getStatus());
        org.junit.jupiter.api.Assertions.assertNull(released.getProcessingToken());
    }

    @Test
    void executesMonthlyLeadAndLatestInsightQueries() {
        User user = userRepository.saveAndFlush(new User(
                "seller3", "encoded", "seller3@example.com", Role.SALES));
        Lead won = lead(user, "Won lead", LeadStatus.WON);
        won.setCreatedAt(LocalDateTime.of(2026, 1, 10, 12, 0));
        leadRepository.saveAndFlush(won);
        Lead lost = lead(user, "Lost lead", LeadStatus.LOST);
        lost.setCreatedAt(LocalDateTime.of(2026, 1, 11, 12, 0));
        leadRepository.saveAndFlush(lost);
        addInsight(won, LeadTier.WARM);
        addInsight(won, LeadTier.HOT);
        addInsight(lost, LeadTier.COLD);

        List<MonthlyLeadAggregate> report = leadRepository.findMonthlyLeadAggregates(
                LocalDateTime.of(2026, 1, 1, 0, 0),
                LocalDateTime.of(2026, 2, 1, 0, 0),
                LeadStatus.WON,
                LeadStatus.LOST);

        assertEquals(1, report.size());
        assertEquals(2L, report.get(0).getNewLeads());
        assertEquals(1L, report.get(0).getWonLeads());
        assertEquals(1L, report.get(0).getLostLeads());
        assertEquals(1, leadInsightRepository.countLeadsWithLatestTier(LeadTier.HOT));
        assertEquals(1, leadInsightRepository.countLeadsWithLatestTier(LeadTier.COLD));
    }

    private Lead lead(User user, String name, LeadStatus status) {
        Lead lead = new Lead();
        lead.setName(name);
        lead.setCompany("Example Co");
        lead.setBudget(new BigDecimal("10000"));
        lead.setStatus(status);
        lead.setAssignedUser(user);
        return lead;
    }

    private void addInsight(Lead lead, LeadTier tier) {
        LeadInsight insight = new LeadInsight();
        insight.setLead(lead);
        insight.setScore(tier == LeadTier.HOT ? 75 : tier == LeadTier.WARM ? 50 : 20);
        insight.setTier(tier);
        insight.setScoreReasons("Test reason");
        insight.setSource(InsightSource.RULE_BASED);
        insight.setScoreSource(InsightSource.RULE_BASED);
        leadInsightRepository.saveAndFlush(insight);
    }
}
