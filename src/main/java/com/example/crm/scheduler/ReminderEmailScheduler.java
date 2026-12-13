package com.example.crm.scheduler;

import com.example.crm.entity.Lead;
import com.example.crm.entity.Reminder;
import com.example.crm.entity.ReminderStatus;
import com.example.crm.repository.ReminderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/**
 * Delivers due reminders by email, or logs them when SMTP is not configured.
 */
@Component
public class ReminderEmailScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReminderEmailScheduler.class);
    private static final DateTimeFormatter DUE_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final long CLAIM_LEASE_MINUTES = 15;
    private static final String NOT_PROVIDED = "Not provided";

    private final ReminderRepository reminderRepository;
    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final String smtpUsername;
    private final ReminderDeliveryMode deliveryMode;
    private final boolean logMessageBody;

    /**
     * Creates the reminder processor.
     *
     * @param reminderRepository reminder persistence
     * @param mailSender JavaMail sender configured by Spring Boot
     * @param smtpHost SMTP host; required when {@code deliveryMode} is {@link ReminderDeliveryMode#SMTP}
     * @param fromAddress optional reminder sender address
     * @param smtpUsername SMTP username, used as the default sender address
     * @param deliveryMode configured delivery mode
     * @param logMessageBody whether local demo logs may include lead details
     * @throws IllegalStateException when {@link ReminderDeliveryMode#SMTP} is active without {@code smtpHost}
     */
    public ReminderEmailScheduler(
            ReminderRepository reminderRepository,
            JavaMailSender mailSender,
            @Value("${spring.mail.host:}") String smtpHost,
            @Value("${crm.reminders.from:}") String fromAddress,
            @Value("${spring.mail.username:}") String smtpUsername,
            @Value("${crm.reminders.mode:LOG_ONLY}") ReminderDeliveryMode deliveryMode,
            @Value("${crm.reminders.log-body:false}") boolean logMessageBody) {
        this.reminderRepository = reminderRepository;
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
        this.smtpUsername = smtpUsername;
        this.deliveryMode = deliveryMode;
        this.logMessageBody = logMessageBody;
        if (deliveryMode == ReminderDeliveryMode.SMTP && !StringUtils.hasText(smtpHost)) {
            throw new IllegalStateException("SMTP delivery mode requires SMTP_HOST.");
        }
    }

    /**
     * Releases stale claims and sends or logs all reminders whose due date has passed.
     */
    @Scheduled(fixedDelayString = "${crm.reminders.poll-interval-ms:3600000}")
    public void processDueReminders() {
        LocalDateTime now = LocalDateTime.now();
        int recovered = reminderRepository.releaseExpiredClaims(
                now.minusMinutes(CLAIM_LEASE_MINUTES),
                ReminderStatus.PENDING,
                ReminderStatus.PROCESSING);
        if (recovered > 0) {
            log.warn("Released {} reminders with expired delivery claims.", recovered);
        }
        List<Reminder> dueReminders = reminderRepository
                .findByStatusAndDueDateLessThanEqual(ReminderStatus.PENDING, now);
        for (Reminder reminder : dueReminders) {
            processOne(reminder);
        }
    }

    private void processOne(Reminder reminder) {
        String processingToken = UUID.randomUUID().toString();
        int claimed = reminderRepository.claimPendingReminder(
                reminder.getId(),
                LocalDateTime.now(),
                ReminderStatus.PENDING,
                ReminderStatus.PROCESSING,
                processingToken);
        if (claimed == 0) {
            return;
        }

        ReminderStatus finalStatus = attemptDelivery(reminder);
        int completed = reminderRepository.completeClaimedReminder(
                reminder.getId(), finalStatus, ReminderStatus.PROCESSING, processingToken);
        if (completed == 0) {
            log.error("Could not save final delivery status for reminderId={}.", reminder.getId());
        }
    }

    private ReminderStatus attemptDelivery(Reminder reminder) {
        try {
            SimpleMailMessage message = createMessage(reminder);
            if (deliveryMode == ReminderDeliveryMode.SMTP) {
                mailSender.send(message);
                return ReminderStatus.SENT;
            }
            logOnlyDelivery(reminder, message);
            return ReminderStatus.LOGGED;
        } catch (MailException | IllegalArgumentException exception) {
            log.error("Failed to deliver reminder email for reminderId={}.",
                    reminder.getId(), exception);
            return ReminderStatus.FAILED;
        }
    }

    private void logOnlyDelivery(Reminder reminder, SimpleMailMessage message) {
        if (logMessageBody) {
            log.info("Log-only reminder email: reminderId={}, subject={}, body={}",
                    reminder.getId(), message.getSubject(), message.getText());
        } else {
            log.info("Log-only reminder processed: reminderId={}", reminder.getId());
        }
    }

    private SimpleMailMessage createMessage(Reminder reminder) {
        if (reminder.getAssignedUser() == null
                || !StringUtils.hasText(reminder.getAssignedUser().getEmail())) {
            throw new IllegalArgumentException("Reminder recipient has no email address.");
        }

        Lead lead = reminder.getLead();
        if (lead == null) {
            throw new IllegalArgumentException("Reminder has no linked lead.");
        }
        String leadName = textOrDefault(lead.getName(), "Unnamed lead");

        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(reminder.getAssignedUser().getEmail());
        String sender = resolveSenderAddress();
        if (StringUtils.hasText(sender)) {
            message.setFrom(sender);
        }
        message.setSubject("CRM follow-up reminder: " + sanitizeSubjectText(leadName));
        message.setText(formatMessageBody(reminder, lead, leadName));
        return message;
    }

    private String resolveSenderAddress() {
        return StringUtils.hasText(fromAddress) ? fromAddress : smtpUsername;
    }

    private String sanitizeSubjectText(String value) {
        return value.replace('\r', ' ').replace('\n', ' ').trim();
    }

    private String formatMessageBody(Reminder reminder, Lead lead, String leadName) {
        String company = textOrDefault(lead.getCompany(), NOT_PROVIDED);
        String need = textOrDefault(lead.getNeed(), NOT_PROVIDED);
        String budget = lead.getBudget() == null ? NOT_PROVIDED : lead.getBudget().toPlainString();
        String due = reminder.getDueDate() == null
                ? NOT_PROVIDED
                : reminder.getDueDate().format(DUE_DATE_FORMAT);
        String action = textOrDefault(reminder.getMessage(), "Follow up with this lead.");

        return """
                A follow-up reminder is due.

                Lead: %s
                Company: %s
                Need: %s
                Budget: %s
                Due: %s
                Suggested action: %s
                """.formatted(leadName, company, need, budget, due, action);
    }

    private String textOrDefault(String value, String defaultValue) {
        return StringUtils.hasText(value) ? value.trim() : defaultValue;
    }
}
