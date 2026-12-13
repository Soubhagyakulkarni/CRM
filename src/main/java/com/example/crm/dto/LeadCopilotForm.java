package com.example.crm.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Form backing object for analyzing notes and saving a reviewed lead.
 */
public class LeadCopilotForm {

    /**
     * Maximum number of characters accepted for call or email notes.
     */
    public static final int MAX_RAW_NOTES_LENGTH = 12_000;

    private Long leadId;

    private String analysisId;

    private boolean externalAiConsent;

    @NotBlank(message = "Paste the call or email notes before analyzing.")
    @Size(max = MAX_RAW_NOTES_LENGTH, message = "Notes must be 12,000 characters or fewer.")
    private String rawNotes;

    @NotBlank(message = "Lead name is required before saving.")
    @Size(max = 120, message = "Lead name must be 120 characters or fewer.")
    private String name;

    @Size(max = 150, message = "Company must be 150 characters or fewer.")
    private String company;

    @Email(message = "Enter a valid email address.")
    @Size(max = 254, message = "Email must be 254 characters or fewer.")
    private String email;

    @Size(max = 40, message = "Phone must be 40 characters or fewer.")
    private String phone;

    @Size(max = 2000, message = "Need must be 2,000 characters or fewer.")
    private String need;

    @DecimalMin(value = "0.0", message = "Budget cannot be negative.")
    @Digits(integer = 12, fraction = 2, message = "Budget must have at most 12 digits and 2 decimals.")
    private BigDecimal budget;

    @NotNull(message = "Choose an urgency level.")
    private UrgencyLevel urgency = UrgencyLevel.UNKNOWN;

    @NotBlank(message = "Next action is required.")
    @Size(max = 2000, message = "Next action must be 2,000 characters or fewer.")
    private String nextAction;

    @NotNull(message = "Email draft cannot be missing.")
    @Size(max = 8000, message = "Email draft must be 8,000 characters or fewer.")
    private String draftEmail = "";

    private boolean createReminder;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime reminderDueDate;

    public Long getLeadId() {
        return leadId;
    }

    public void setLeadId(Long leadId) {
        this.leadId = leadId;
    }

    public String getAnalysisId() {
        return analysisId;
    }

    public void setAnalysisId(String analysisId) {
        this.analysisId = analysisId;
    }

    public boolean isExternalAiConsent() {
        return externalAiConsent;
    }

    public void setExternalAiConsent(boolean externalAiConsent) {
        this.externalAiConsent = externalAiConsent;
    }

    public String getRawNotes() {
        return rawNotes;
    }

    public void setRawNotes(String rawNotes) {
        this.rawNotes = rawNotes;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCompany() {
        return company;
    }

    public void setCompany(String company) {
        this.company = company;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getNeed() {
        return need;
    }

    public void setNeed(String need) {
        this.need = need;
    }

    public BigDecimal getBudget() {
        return budget;
    }

    public void setBudget(BigDecimal budget) {
        this.budget = budget;
    }

    public UrgencyLevel getUrgency() {
        return urgency;
    }

    public void setUrgency(UrgencyLevel urgency) {
        this.urgency = urgency;
    }

    public String getNextAction() {
        return nextAction;
    }

    public void setNextAction(String nextAction) {
        this.nextAction = nextAction;
    }

    public String getDraftEmail() {
        return draftEmail;
    }

    public void setDraftEmail(String draftEmail) {
        this.draftEmail = draftEmail;
    }

    public boolean isCreateReminder() {
        return createReminder;
    }

    public void setCreateReminder(boolean createReminder) {
        this.createReminder = createReminder;
    }

    public LocalDateTime getReminderDueDate() {
        return reminderDueDate;
    }

    public void setReminderDueDate(LocalDateTime reminderDueDate) {
        this.reminderDueDate = reminderDueDate;
    }
}
