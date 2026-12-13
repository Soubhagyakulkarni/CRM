package com.example.crm.repository;

import com.example.crm.entity.Reminder;
import com.example.crm.entity.ReminderStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Database operations for follow-up reminders.
 */
public interface ReminderRepository extends JpaRepository<Reminder, Long> {

    /**
     * Finds reminders that are due and still need delivery.
     *
     * @param status reminder status to match
     * @param dueDate latest due time to include
     * @return reminders matching the status and due-time limit
     */
    @EntityGraph(attributePaths = {"lead", "assignedUser"})
    List<Reminder> findByStatusAndDueDateLessThanEqual(ReminderStatus status, LocalDateTime dueDate);

    /**
     * Counts reminders in the supplied delivery state.
     *
     * @param status reminder status to count
     * @return number of matching reminders
     */
    long countByStatus(ReminderStatus status);

    /**
     * Claims one due pending reminder so another scheduler instance cannot send it concurrently.
     *
     * @param reminderId reminder identifier
     * @param now claim timestamp and due-time cutoff
     * @param pendingStatus expected pending status before claiming
     * @param processingStatus status assigned while this worker processes the reminder
     * @param processingToken unique ownership token for this worker
     * @return one when this worker claimed it, otherwise zero
     */
    @Modifying
    @Transactional
    @Query("""
            update Reminder reminder
            set reminder.status = :processingStatus,
                reminder.processingStartedAt = :now,
                reminder.processingToken = :processingToken
            where reminder.id = :reminderId
              and reminder.status = :pendingStatus
              and reminder.dueDate <= :now
            """)
    int claimPendingReminder(
            @Param("reminderId") Long reminderId,
            @Param("now") LocalDateTime now,
            @Param("pendingStatus") ReminderStatus pendingStatus,
            @Param("processingStatus") ReminderStatus processingStatus,
            @Param("processingToken") String processingToken);

    /**
     * Completes a claimed reminder only when the caller still owns its claim.
     *
     * @param reminderId reminder identifier
     * @param status final delivery state
     * @param processingStatus expected in-flight status before completion
     * @param processingToken unique ownership token
     * @return one when the claim was still owned, otherwise zero
     */
    @Modifying
    @Transactional
    @Query("""
            update Reminder reminder
            set reminder.status = :status,
                reminder.processingStartedAt = null,
                reminder.processingToken = null
            where reminder.id = :reminderId
              and reminder.status = :processingStatus
              and reminder.processingToken = :processingToken
            """)
    int completeClaimedReminder(
            @Param("reminderId") Long reminderId,
            @Param("status") ReminderStatus status,
            @Param("processingStatus") ReminderStatus processingStatus,
            @Param("processingToken") String processingToken);

    /**
     * Releases abandoned claims so a later scheduler pass can retry them.
     *
     * @param expiredBefore lease expiration cutoff
     * @param pendingStatus pending state to restore
     * @param processingStatus claimed state to match
     * @return number of released reminders
     */
    @Modifying
    @Transactional
    @Query("""
            update Reminder reminder
            set reminder.status = :pendingStatus,
                reminder.processingStartedAt = null,
                reminder.processingToken = null
            where reminder.status = :processingStatus
              and reminder.processingStartedAt <= :expiredBefore
            """)
    int releaseExpiredClaims(
            @Param("expiredBefore") LocalDateTime expiredBefore,
            @Param("pendingStatus") ReminderStatus pendingStatus,
            @Param("processingStatus") ReminderStatus processingStatus);
}
