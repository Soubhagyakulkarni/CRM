package com.example.crm.controller;

import com.example.crm.dto.LeadAnalysisOutcome;
import com.example.crm.dto.LeadAnalysisResult;
import com.example.crm.dto.LeadAnalysisSession;
import com.example.crm.dto.LeadCopilotForm;
import com.example.crm.dto.UrgencyLevel;
import com.example.crm.entity.InsightSource;
import com.example.crm.entity.Lead;
import com.example.crm.entity.LeadTier;
import com.example.crm.service.AiLeadService;
import com.example.crm.service.LeadAnalysisSessionStore;
import com.example.crm.service.LeadCopilotWorkflowService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.function.Consumer;

/**
 * Presents the Lead Copilot workflow to authenticated Sales and Admin users.
 */
@Controller
@RequestMapping("/lead-copilot")
@PreAuthorize("hasAnyRole('SALES', 'ADMIN')")
public class LeadCopilotController {

    private static final String VIEW_NAME = "lead-copilot/index";

    private final AiLeadService aiLeadService;
    private final LeadCopilotWorkflowService workflowService;
    private final LeadAnalysisSessionStore analysisSessionStore;

    /**
     * Creates the controller.
     *
     * @param aiLeadService AI analysis with rule-based fallback
     * @param workflowService persistence and record-access operations
     * @param analysisSessionStore temporary multi-tab analysis storage
     */
    public LeadCopilotController(
            AiLeadService aiLeadService,
            LeadCopilotWorkflowService workflowService,
            LeadAnalysisSessionStore analysisSessionStore) {
        this.aiLeadService = aiLeadService;
        this.workflowService = workflowService;
        this.analysisSessionStore = analysisSessionStore;
    }

    /**
     * Opens a blank Copilot form or preloads an existing lead for editing.
     *
     * @param leadId optional lead to edit
     * @param principal authenticated user
     * @param model page model
     * @return Thymeleaf page
     */
    @GetMapping
    public String showPage(
            @RequestParam(required = false) Long leadId,
            Principal principal,
            Model model) {
        LeadCopilotForm form = leadId == null
                ? new LeadCopilotForm()
                : formFromLead(workflowService.loadLeadForEdit(leadId, principal.getName()));
        addPageAttributes(model, form, null);
        return VIEW_NAME;
    }

    /**
     * Analyzes notes and returns editable suggestions without saving them.
     *
     * @param form submitted form data
     * @param bindingResult note validation errors
     * @param principal authenticated user
     * @param session current server-side session
     * @param model page model
     * @return same page with analysis or validation errors
     */
    @PostMapping("/analyze")
    public String analyze(
            @ModelAttribute("form") LeadCopilotForm form,
            BindingResult bindingResult,
            Principal principal,
            HttpSession session,
            Model model) {
        validateRawNotes(form.getRawNotes(), bindingResult);
        if (bindingResult.hasErrors()) {
            LeadAnalysisSession existingSession = analysisSessionStore.find(session, form.getAnalysisId());
            addPageAttributes(model, form, matchingSessionForForm(existingSession, form));
            return VIEW_NAME;
        }
        if (form.getLeadId() != null) {
            workflowService.loadLeadForEdit(form.getLeadId(), principal.getName());
        }

        LeadAnalysisOutcome outcome = aiLeadService.analyzeNotesWithSource(
                form.getRawNotes(),
                form.isExternalAiConsent(),
                principal.getName());
        LeadAnalysisSession analysisSession = analysisSessionStore.store(session, form.getRawNotes(), outcome);
        form.setAnalysisId(analysisSession.id());
        applySuggestions(form, outcome.analysis());
        addPageAttributes(model, form, analysisSession);
        return VIEW_NAME;
    }

    /**
     * Saves the reviewed lead and insight, with an optional future reminder.
     *
     * @param form edited fields
     * @param bindingResult field validation errors
     * @param principal authenticated user
     * @param session current server-side session
     * @param model page model
     * @param redirectAttributes success flash messages
     * @return same page with errors or a redirect after saving
     */
    @PostMapping("/save")
    public String save(
            @Valid @ModelAttribute("form") LeadCopilotForm form,
            BindingResult bindingResult,
            Principal principal,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes) {
        LeadAnalysisSession analysisSession = analysisSessionStore.find(session, form.getAnalysisId());
        validateAnalysisSnapshot(form, analysisSession, bindingResult);
        validateReminderDueDate(form, bindingResult);

        if (bindingResult.hasErrors()) {
            addPageAttributes(model, form, matchingSessionForForm(analysisSession, form));
            return VIEW_NAME;
        }

        Long savedLeadId = workflowService.saveReviewedLead(form, analysisSession, principal.getName());
        analysisSessionStore.remove(session, analysisSession.id());
        redirectAttributes.addFlashAttribute("successMessage",
                form.isCreateReminder()
                        ? "Lead, insight, and reminder saved."
                        : "Lead and insight saved.");
        return "redirect:/lead-copilot?leadId=" + savedLeadId;
    }

    private void validateRawNotes(String rawNotes, BindingResult bindingResult) {
        if (!StringUtils.hasText(rawNotes)) {
            bindingResult.rejectValue("rawNotes", "notes.required", "Paste notes before analyzing.");
        } else if (rawNotes.length() > LeadCopilotForm.MAX_RAW_NOTES_LENGTH) {
            bindingResult.rejectValue("rawNotes", "notes.tooLong", "Notes must be 12,000 characters or fewer.");
        }
    }

    private void validateAnalysisSnapshot(
            LeadCopilotForm form,
            LeadAnalysisSession analysisSession,
            BindingResult bindingResult) {
        if (analysisSession == null || !analysisSession.matchesId(form.getAnalysisId())) {
            bindingResult.reject("analysis.expired", "Analysis expired. Analyze the notes again before saving.");
        } else if (!analysisSession.matchesRawNotes(form.getRawNotes())) {
            bindingResult.reject("analysis.notesChanged",
                    "Notes changed after analysis. Analyze the updated notes before saving.");
        }
    }

    private void validateReminderDueDate(LeadCopilotForm form, BindingResult bindingResult) {
        if (!form.isCreateReminder()) {
            return;
        }
        if (form.getReminderDueDate() == null) {
            bindingResult.rejectValue("reminderDueDate", "reminder.date.required",
                    "Choose a reminder date and time.");
        } else if (!form.getReminderDueDate().isAfter(LocalDateTime.now())) {
            bindingResult.rejectValue("reminderDueDate", "reminder.date.past",
                    "Reminder date and time must be in the future.");
        }
    }

    private LeadAnalysisSession matchingSessionForForm(LeadAnalysisSession analysisSession, LeadCopilotForm form) {
        if (analysisSession == null
                || !analysisSession.matchesId(form.getAnalysisId())
                || !analysisSession.matchesRawNotes(form.getRawNotes())) {
            return null;
        }
        return analysisSession;
    }

    private void applySuggestions(LeadCopilotForm form, LeadAnalysisResult result) {
        applyIfHasText(result.name(), form::setName);
        applyIfHasText(result.company(), form::setCompany);
        applyIfHasText(result.need(), form::setNeed);
        if (result.budget() != null) {
            form.setBudget(result.budget());
        }
        if (result.urgency() != UrgencyLevel.UNKNOWN || form.getUrgency() == null) {
            form.setUrgency(result.urgency());
        }
        form.setNextAction(result.nextAction());
        form.setDraftEmail(result.draftEmail());
    }

    private void applyIfHasText(String value, Consumer<String> setter) {
        if (StringUtils.hasText(value)) {
            setter.accept(value);
        }
    }

    private LeadCopilotForm formFromLead(Lead lead) {
        LeadCopilotForm form = new LeadCopilotForm();
        form.setLeadId(lead.getId());
        form.setName(lead.getName());
        form.setCompany(lead.getCompany());
        form.setEmail(lead.getEmail());
        form.setPhone(lead.getPhone());
        form.setNeed(lead.getNeed());
        form.setBudget(lead.getBudget());
        form.setUrgency(UrgencyLevel.fromLeadUrgency(lead.getUrgency()));
        return form;
    }

    private void addPageAttributes(Model model, LeadCopilotForm form, LeadAnalysisSession analysisSession) {
        model.addAttribute("form", form);
        model.addAttribute("urgencyLevels", UrgencyLevel.values());
        if (analysisSession == null) {
            model.addAttribute("analysis", null);
            return;
        }

        LeadAnalysisResult analysis = analysisSession.outcome().analysis();
        LeadTier tier = analysis.tier();
        model.addAttribute("analysis", analysis);
        model.addAttribute("analysisSource",
                analysisSession.outcome().source() == InsightSource.AI ? "AI" : "Rule-based");
        model.addAttribute("tierLabel", tier.displayLabel());
        model.addAttribute("tierBadgeClass", badgeClassForTier(tier));
    }

    private String badgeClassForTier(LeadTier tier) {
        return switch (tier) {
            case HOT -> "text-bg-danger";
            case WARM -> "text-bg-warning";
            case COLD -> "text-bg-secondary";
        };
    }
}
