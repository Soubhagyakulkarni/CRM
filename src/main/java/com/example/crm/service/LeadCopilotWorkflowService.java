package com.example.crm.service;

import com.example.crm.dto.LeadAnalysisResult;
import com.example.crm.dto.LeadAnalysisSession;
import com.example.crm.dto.LeadCopilotForm;
import com.example.crm.entity.InsightSource;
import com.example.crm.entity.Lead;
import com.example.crm.entity.LeadInsight;
import com.example.crm.entity.LeadStatus;
import com.example.crm.entity.Reminder;
import com.example.crm.entity.Role;
import com.example.crm.entity.User;
import com.example.crm.repository.LeadInsightRepository;
import com.example.crm.repository.LeadRepository;
import com.example.crm.repository.ReminderRepository;
import com.example.crm.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Loads and saves reviewed Copilot data within CRM transactions.
 */
@Service
public class LeadCopilotWorkflowService {

    private final LeadRepository leadRepository;
    private final LeadInsightRepository leadInsightRepository;
    private final ReminderRepository reminderRepository;
    private final UserRepository userRepository;
    private final RoundRobinLeadAssignmentService leadAssignmentService;
    private final RuleBasedScoringService ruleBasedScoringService;

    /**
     * Creates the workflow service with the repositories it coordinates.
     *
     * @param leadRepository lead persistence
     * @param leadInsightRepository insight history persistence
     * @param reminderRepository reminder persistence
     * @param userRepository user lookup
     * @param leadAssignmentService round-robin assignment of new leads
     * @param ruleBasedScoringService scoring for manually edited analysis fields
     */
    public LeadCopilotWorkflowService(
            LeadRepository leadRepository,
            LeadInsightRepository leadInsightRepository,
            ReminderRepository reminderRepository,
            UserRepository userRepository,
            RoundRobinLeadAssignmentService leadAssignmentService,
            RuleBasedScoringService ruleBasedScoringService) {
        this.leadRepository = leadRepository;
        this.leadInsightRepository = leadInsightRepository;
        this.reminderRepository = reminderRepository;
        this.userRepository = userRepository;
        this.leadAssignmentService = leadAssignmentService;
        this.ruleBasedScoringService = ruleBasedScoringService;
    }

    /**
     * Loads a lead only if the current user is allowed to edit it.
     *
     * @param leadId lead identifier
     * @param username authenticated login name
     * @return lead to edit
     * @throws EntityNotFoundException when the user or lead does not exist
     * @throws AccessDeniedException when the user is not permitted to edit the lead
     */
    @Transactional(readOnly = true)
    public Lead loadLeadForEdit(Long leadId, String username) {
        User currentUser = findUser(username);
        return findEditableLead(leadId, currentUser);
    }

    /**
     * Saves the edited lead, a new insight-history row, and an optional reminder atomically.
     *
     * @param form reviewed editable fields
     * @param analysisSession trusted server-side analysis snapshot
     * @param username authenticated login name
     * @return saved lead identifier
     * @throws IllegalStateException when the analysis snapshot is missing, expired, or stale
     * @throws IllegalArgumentException when a requested reminder due date is missing or not in the future
     * @throws EntityNotFoundException when the user or target lead does not exist
     * @throws AccessDeniedException when the user is not permitted to edit the target lead
     */
    @Transactional
    public Long saveReviewedLead(LeadCopilotForm form, LeadAnalysisSession analysisSession, String username) {
        validateAnalysisSnapshot(form, analysisSession);
        User currentUser = findUser(username);

        Lead lead = resolveOrCreateLead(form, currentUser);
        applyReviewedFields(lead, form);

        Lead savedLead = leadRepository.save(lead);
        saveInsight(savedLead, form, analysisSession);
        if (form.isCreateReminder()) {
            saveReminder(savedLead, form, currentUser);
        }
        return savedLead.getId();
    }

    private Lead resolveOrCreateLead(LeadCopilotForm form, User currentUser) {
        if (form.getLeadId() != null) {
            return findEditableLead(form.getLeadId(), currentUser);
        }
        Lead newLead = new Lead();
        newLead.setAssignedUser(leadAssignmentService.nextSalesUser());
        newLead.setStatus(LeadStatus.NEW);
        return newLead;
    }

    private void applyReviewedFields(Lead lead, LeadCopilotForm form) {
        lead.setName(form.getName().trim());
        lead.setCompany(trimToNull(form.getCompany()));
        lead.setEmail(trimToNull(form.getEmail()));
        lead.setPhone(trimToNull(form.getPhone()));
        lead.setNeed(trimToNull(form.getNeed()));
        lead.setBudget(form.getBudget());
        lead.setUrgency(form.getUrgency().toLeadUrgency());
    }

    private void saveInsight(Lead lead, LeadCopilotForm form, LeadAnalysisSession analysisSession) {
        LeadAnalysisResult result = analysisSession.outcome().analysis();
        InsightSource scoreSource = analysisSession.outcome().source();
        if (hasScoringFieldChanges(form, result)) {
            result = ruleBasedScoringService.scoreReviewedLead(
                    form.getBudget(), analysisSession.rawNotes(), form.getUrgency());
            scoreSource = InsightSource.RULE_BASED;
        }

        LeadInsight insight = new LeadInsight();
        insight.setLead(lead);
        insight.setScore(result.score());
        insight.setTier(result.tier());
        insight.setScoreReasons(String.join(System.lineSeparator(), result.scoreReasons()));
        insight.setNextAction(form.getNextAction().trim());
        insight.setDraftEmail(form.getDraftEmail());
        insight.setRawNotes(analysisSession.rawNotes());
        insight.setSource(analysisSession.outcome().source());
        insight.setScoreSource(scoreSource);
        leadInsightRepository.save(insight);
    }

    private boolean hasScoringFieldChanges(LeadCopilotForm form, LeadAnalysisResult result) {
        return !sameAmount(form.getBudget(), result.budget())
                || !Objects.equals(form.getUrgency(), result.urgency())
                || !Objects.equals(trimToNull(form.getNeed()), trimToNull(result.need()));
    }

    private boolean sameAmount(BigDecimal left, BigDecimal right) {
        return left == null ? right == null : right != null && left.compareTo(right) == 0;
    }

    private void saveReminder(Lead lead, LeadCopilotForm form, User currentUser) {
        LocalDateTime dueDate = form.getReminderDueDate();
        if (dueDate == null || !dueDate.isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException("Reminder date and time must be in the future.");
        }
        Reminder reminder = new Reminder();
        reminder.setLead(lead);
        reminder.setAssignedUser(lead.getAssignedUser() == null ? currentUser : lead.getAssignedUser());
        reminder.setDueDate(dueDate);
        reminder.setMessage(form.getNextAction().trim());
        reminderRepository.save(reminder);
    }

    private void validateAnalysisSnapshot(LeadCopilotForm form, LeadAnalysisSession analysisSession) {
        if (analysisSession == null || !analysisSession.matchesId(form.getAnalysisId())) {
            throw new IllegalStateException("Analysis expired. Analyze the notes again before saving.");
        }
        if (!analysisSession.matchesRawNotes(form.getRawNotes())) {
            throw new IllegalStateException("Notes changed after analysis. Analyze the updated notes before saving.");
        }
    }

    private User findUser(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new EntityNotFoundException("Signed-in CRM user was not found."));
    }

    private Lead findEditableLead(Long leadId, User currentUser) {
        Lead lead = leadRepository.findById(leadId)
                .orElseThrow(() -> new EntityNotFoundException("Lead was not found."));
        ensureCanEdit(lead, currentUser);
        return lead;
    }

    private void ensureCanEdit(Lead lead, User currentUser) {
        if (currentUser.getRole() != Role.ADMIN
                && (lead.getAssignedUser() == null
                || !lead.getAssignedUser().getId().equals(currentUser.getId()))) {
            throw new AccessDeniedException("You do not have permission to edit this lead.");
        }
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
