package com.example.crm.scheduler;

import com.example.crm.entity.Lead;
import com.example.crm.entity.Reminder;
import com.example.crm.entity.ReminderStatus;
import com.example.crm.entity.Role;
import com.example.crm.entity.User;
import com.example.crm.repository.ReminderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentCaptor.forClass;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit, negative, and validation tests for {@link ReminderEmailScheduler}.
 */
class ReminderEmailSchedulerTest {

    @Test
    void rejectsSmtpModeWithoutConfiguredHost() {
        ReminderRepository repository = mock(ReminderRepository.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);

        assertThrows(IllegalStateException.class, () -> new ReminderEmailScheduler(
                repository, mailSender, "  ", "crm@example.com", "smtp-user",
                ReminderDeliveryMode.SMTP, false));
    }

    @Test
    void releasesExpiredClaimsBeforeQueryingPendingDueReminders() {
        ReminderRepository repository = mock(ReminderRepository.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        when(repository.releaseExpiredClaims(
                any(LocalDateTime.class), eq(ReminderStatus.PENDING), eq(ReminderStatus.PROCESSING)))
                .thenReturn(2);
        when(repository.findByStatusAndDueDateLessThanEqual(
                eq(ReminderStatus.PENDING), any(LocalDateTime.class))).thenReturn(List.of());
        ReminderEmailScheduler scheduler = new ReminderEmailScheduler(
                repository, mailSender, "", "", "", ReminderDeliveryMode.LOG_ONLY, false);

        scheduler.processDueReminders();

        verify(repository).releaseExpiredClaims(
                any(LocalDateTime.class), eq(ReminderStatus.PENDING), eq(ReminderStatus.PROCESSING));
        verify(repository).findByStatusAndDueDateLessThanEqual(
                eq(ReminderStatus.PENDING), any(LocalDateTime.class));
        verify(mailSender, never()).send(any(SimpleMailMessage.class));
    }

    @Test
    void doesNotSendWhenAnotherWorkerAlreadyClaimedTheReminder() {
        ReminderRepository repository = mock(ReminderRepository.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        Reminder reminder = dueReminder();
        when(repository.findByStatusAndDueDateLessThanEqual(
                eq(ReminderStatus.PENDING), any(LocalDateTime.class))).thenReturn(List.of(reminder));
        when(repository.claimPendingReminder(
                eq(17L), any(LocalDateTime.class), eq(ReminderStatus.PENDING),
                eq(ReminderStatus.PROCESSING), anyString())).thenReturn(0);
        ReminderEmailScheduler scheduler = new ReminderEmailScheduler(
                repository, mailSender, "smtp.example.com", "", "smtp-user",
                ReminderDeliveryMode.SMTP, false);

        scheduler.processDueReminders();

        verify(mailSender, never()).send(any(SimpleMailMessage.class));
        verify(repository, never()).completeClaimedReminder(
                eq(17L), any(ReminderStatus.class), eq(ReminderStatus.PROCESSING), anyString());
    }

    @Test
    void sendsDueReminderSanitizesSubjectAndMarksItSent() {
        ReminderRepository repository = mock(ReminderRepository.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        Reminder reminder = dueReminder();
        reminder.getLead().setName("Avery\r\nSmith");
        when(repository.findByStatusAndDueDateLessThanEqual(
                eq(ReminderStatus.PENDING), any(LocalDateTime.class))).thenReturn(List.of(reminder));
        when(repository.claimPendingReminder(
                eq(17L), any(LocalDateTime.class), eq(ReminderStatus.PENDING),
                eq(ReminderStatus.PROCESSING), anyString())).thenReturn(1);
        when(repository.completeClaimedReminder(
                eq(17L), eq(ReminderStatus.SENT), eq(ReminderStatus.PROCESSING), anyString())).thenReturn(1);
        ReminderEmailScheduler scheduler = new ReminderEmailScheduler(
                repository, mailSender, "smtp.example.com", "crm@example.com", "smtp-user",
                ReminderDeliveryMode.SMTP, false);

        scheduler.processDueReminders();

        var mailCaptor = forClass(SimpleMailMessage.class);
        verify(mailSender).send(mailCaptor.capture());
        assertEquals("sales@example.com", mailCaptor.getValue().getTo()[0]);
        assertEquals("crm@example.com", mailCaptor.getValue().getFrom());
        assertEquals("CRM follow-up reminder: Avery  Smith", mailCaptor.getValue().getSubject());
        assertTrue(mailCaptor.getValue().getText().contains("Need: CRM licenses"));
        var claimToken = forClass(String.class);
        verify(repository).claimPendingReminder(
                eq(17L), any(LocalDateTime.class), eq(ReminderStatus.PENDING),
                eq(ReminderStatus.PROCESSING), claimToken.capture());
        assertFalse(claimToken.getValue().isBlank());
        verify(repository).completeClaimedReminder(
                17L, ReminderStatus.SENT, ReminderStatus.PROCESSING, claimToken.getValue());
    }

    @Test
    void fallsBackToSmtpUsernameWhenFromAddressIsBlankAndOmitsFromWhenBothBlank() {
        ReminderRepository repository = mock(ReminderRepository.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        Reminder reminder = dueReminder();
        when(repository.findByStatusAndDueDateLessThanEqual(
                eq(ReminderStatus.PENDING), any(LocalDateTime.class))).thenReturn(List.of(reminder));
        when(repository.claimPendingReminder(
                eq(17L), any(LocalDateTime.class), eq(ReminderStatus.PENDING),
                eq(ReminderStatus.PROCESSING), anyString())).thenReturn(1);
        when(repository.completeClaimedReminder(
                eq(17L), eq(ReminderStatus.SENT), eq(ReminderStatus.PROCESSING), anyString())).thenReturn(1);

        ReminderEmailScheduler withSmtpUser = new ReminderEmailScheduler(
                repository, mailSender, "smtp.example.com", "", "smtp-user@example.com",
                ReminderDeliveryMode.SMTP, false);
        withSmtpUser.processDueReminders();

        ReminderEmailScheduler withoutSender = new ReminderEmailScheduler(
                repository, mailSender, "smtp.example.com", "", "",
                ReminderDeliveryMode.SMTP, false);
        withoutSender.processDueReminders();

        var mailCaptor = forClass(SimpleMailMessage.class);
        verify(mailSender, org.mockito.Mockito.times(2)).send(mailCaptor.capture());
        assertEquals("smtp-user@example.com", mailCaptor.getAllValues().get(0).getFrom());
        assertNull(mailCaptor.getAllValues().get(1).getFrom());
    }

    @Test
    void marksReminderFailedWhenSmtpThrows() {
        ReminderRepository repository = mock(ReminderRepository.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        Reminder reminder = dueReminder();
        when(repository.findByStatusAndDueDateLessThanEqual(
                eq(ReminderStatus.PENDING), any(LocalDateTime.class))).thenReturn(List.of(reminder));
        when(repository.claimPendingReminder(
                eq(17L), any(LocalDateTime.class), eq(ReminderStatus.PENDING),
                eq(ReminderStatus.PROCESSING), anyString())).thenReturn(1);
        when(repository.completeClaimedReminder(
                eq(17L), eq(ReminderStatus.FAILED), eq(ReminderStatus.PROCESSING), anyString())).thenReturn(1);
        doThrow(new MailSendException("SMTP unavailable"))
                .when(mailSender).send(any(SimpleMailMessage.class));
        ReminderEmailScheduler scheduler = new ReminderEmailScheduler(
                repository, mailSender, "smtp.example.com", "", "smtp-user",
                ReminderDeliveryMode.SMTP, false);

        scheduler.processDueReminders();

        verify(repository).completeClaimedReminder(
                eq(17L), eq(ReminderStatus.FAILED), eq(ReminderStatus.PROCESSING), anyString());
    }

    @Test
    void marksReminderFailedWhenRecipientEmailOrLeadIsMissing() {
        ReminderRepository repository = mock(ReminderRepository.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);

        Reminder missingEmailReminder = dueReminder();
        missingEmailReminder.getAssignedUser().setEmail(" ");

        Reminder missingLeadReminder = dueReminder();
        missingLeadReminder.setId(18L);
        missingLeadReminder.setLead(null);

        when(repository.findByStatusAndDueDateLessThanEqual(
                eq(ReminderStatus.PENDING), any(LocalDateTime.class)))
                .thenReturn(List.of(missingEmailReminder, missingLeadReminder));
        when(repository.claimPendingReminder(
                any(Long.class), any(LocalDateTime.class), eq(ReminderStatus.PENDING),
                eq(ReminderStatus.PROCESSING), anyString())).thenReturn(1);
        when(repository.completeClaimedReminder(
                any(Long.class), eq(ReminderStatus.FAILED), eq(ReminderStatus.PROCESSING), anyString()))
                .thenReturn(1);

        ReminderEmailScheduler scheduler = new ReminderEmailScheduler(
                repository, mailSender, "smtp.example.com", "", "smtp-user",
                ReminderDeliveryMode.SMTP, false);

        scheduler.processDueReminders();

        verify(mailSender, never()).send(any(SimpleMailMessage.class));
        verify(repository).completeClaimedReminder(
                eq(17L), eq(ReminderStatus.FAILED), eq(ReminderStatus.PROCESSING), anyString());
        verify(repository).completeClaimedReminder(
                eq(18L), eq(ReminderStatus.FAILED), eq(ReminderStatus.PROCESSING), anyString());
    }

    @Test
    void logsAndMarksReminderLoggedInLogOnlyModeRegardlessOfLogBodyFlag() {
        ReminderRepository repository = mock(ReminderRepository.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        Reminder reminder = dueReminder();
        when(repository.findByStatusAndDueDateLessThanEqual(
                eq(ReminderStatus.PENDING), any(LocalDateTime.class))).thenReturn(List.of(reminder));
        when(repository.claimPendingReminder(
                eq(17L), any(LocalDateTime.class), eq(ReminderStatus.PENDING),
                eq(ReminderStatus.PROCESSING), anyString())).thenReturn(1);
        when(repository.completeClaimedReminder(
                eq(17L), eq(ReminderStatus.LOGGED), eq(ReminderStatus.PROCESSING), anyString())).thenReturn(1);

        new ReminderEmailScheduler(
                repository, mailSender, "", "", "", ReminderDeliveryMode.LOG_ONLY, false)
                .processDueReminders();
        new ReminderEmailScheduler(
                repository, mailSender, "", "", "", ReminderDeliveryMode.LOG_ONLY, true)
                .processDueReminders();

        verify(mailSender, never()).send(any(SimpleMailMessage.class));
        verify(repository, org.mockito.Mockito.times(2)).completeClaimedReminder(
                eq(17L), eq(ReminderStatus.LOGGED), eq(ReminderStatus.PROCESSING), anyString());
    }

    private Reminder dueReminder() {
        User user = new User("seller", "encoded", "sales@example.com", Role.SALES);
        Lead lead = new Lead();
        lead.setName("Avery Smith");
        lead.setCompany("Northwind");
        lead.setNeed("CRM licenses");
        lead.setBudget(new BigDecimal("12000"));
        Reminder reminder = new Reminder();
        reminder.setId(17L);
        reminder.setAssignedUser(user);
        reminder.setLead(lead);
        reminder.setDueDate(LocalDateTime.now().minusMinutes(1));
        reminder.setMessage("Send the proposal.");
        return reminder;
    }
}
