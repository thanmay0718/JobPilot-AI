package com.placementpilot.backend.notification.repository;

import com.placementpilot.backend.notification.entity.DeliveryStatus;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.entity.NotificationDeliveryLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationDeliveryLogRepository extends JpaRepository<NotificationDeliveryLog, UUID> {

    Optional<NotificationDeliveryLog> findByIdempotencyKey(String idempotencyKey);

    Optional<NotificationDeliveryLog> findByNotificationIdAndChannel(UUID notificationId, NotificationChannel channel);

    List<NotificationDeliveryLog> findByNotificationIdOrderByCreatedAtAsc(UUID notificationId);

    Page<NotificationDeliveryLog> findByDeliveryStatusAndNextRetryAtBefore(
            DeliveryStatus deliveryStatus,
            Instant cutoff,
            Pageable pageable
    );

    Page<NotificationDeliveryLog> findByDeliveryStatusInOrderByCreatedAtAsc(
            Collection<DeliveryStatus> statuses,
            Pageable pageable
    );

    @Query("""
            SELECT d FROM NotificationDeliveryLog d
             WHERE d.deliveryStatus IN :statuses
               AND (
                   :afterTime IS NULL
                   OR d.createdAt > :afterTime
                   OR (d.createdAt = :afterTime AND d.id > :afterId)
               )
             ORDER BY d.createdAt ASC, d.id ASC
            """)
    List<NotificationDeliveryLog> findByStatusesAfter(
            @Param("statuses") Collection<DeliveryStatus> statuses,
            @Param("afterTime") Instant afterTime,
            @Param("afterId") UUID afterId,
            Pageable pageable
    );

    @Query("""
            SELECT d FROM NotificationDeliveryLog d
             WHERE d.channel = :channel
               AND (
                   d.deliveryStatus = com.placementpilot.backend.notification.entity.DeliveryStatus.PENDING
                   OR (
                       d.deliveryStatus = com.placementpilot.backend.notification.entity.DeliveryStatus.RETRY_SCHEDULED
                       AND (d.nextRetryAt IS NULL OR d.nextRetryAt <= :now)
                   )
               )
             ORDER BY d.createdAt ASC, d.id ASC
            """)
    List<NotificationDeliveryLog> findClaimableDeliveries(
            @Param("channel") NotificationChannel channel,
            @Param("now") Instant now,
            Pageable pageable
    );

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("""
            UPDATE NotificationDeliveryLog d
               SET d.deliveryStatus = com.placementpilot.backend.notification.entity.DeliveryStatus.PROCESSING,
                   d.lockedAt = :now,
                   d.lockedBy = :workerId,
                   d.attemptCount = CAST(d.attemptCount + 1 AS short)
             WHERE d.id = :id
               AND (
                   d.deliveryStatus = com.placementpilot.backend.notification.entity.DeliveryStatus.PENDING
                   OR (
                       d.deliveryStatus = com.placementpilot.backend.notification.entity.DeliveryStatus.RETRY_SCHEDULED
                       AND (d.nextRetryAt IS NULL OR d.nextRetryAt <= :now)
                   )
               )
            """)
    int tryClaimDelivery(
            @Param("id") UUID id,
            @Param("workerId") String workerId,
            @Param("now") Instant now
    );

    /**
     * Recovers stale PROCESSING claims safely:
     * - If submissionStartedAt is set (crash occurred after/during Gmail API call), move to
     *   UNKNOWN_OUTCOME so we never blindly send a duplicate email.
     * - Otherwise (crash occurred before submission), return to PENDING and decrement attemptCount.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("""
            UPDATE NotificationDeliveryLog d
               SET d.deliveryStatus = com.placementpilot.backend.notification.entity.DeliveryStatus.UNKNOWN_OUTCOME,
                   d.lockedAt = null,
                   d.lockedBy = null,
                   d.errorCode = 'CLAIM_EXPIRED_AFTER_SUBMIT',
                   d.errorMessage = 'Worker lease expired after submission started; manual reconciliation required to avoid duplicate email.'
             WHERE d.channel = :channel
               AND d.deliveryStatus = com.placementpilot.backend.notification.entity.DeliveryStatus.PROCESSING
               AND d.lockedAt < :staleBefore
               AND d.submissionStartedAt IS NOT NULL
            """)
    int recoverStaleSubmittedClaims(
            @Param("channel") NotificationChannel channel,
            @Param("staleBefore") Instant staleBefore
    );

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("""
            UPDATE NotificationDeliveryLog d
               SET d.deliveryStatus = com.placementpilot.backend.notification.entity.DeliveryStatus.PENDING,
                   d.lockedAt = null,
                   d.lockedBy = null,
                   d.attemptCount = CASE WHEN d.attemptCount > 0 THEN CAST(d.attemptCount - 1 AS short) ELSE d.attemptCount END
             WHERE d.channel = :channel
               AND d.deliveryStatus = com.placementpilot.backend.notification.entity.DeliveryStatus.PROCESSING
               AND d.lockedAt < :staleBefore
               AND d.submissionStartedAt IS NULL
            """)
    int recoverStaleUnsubmittedClaims(
            @Param("channel") NotificationChannel channel,
            @Param("staleBefore") Instant staleBefore
    );

    /**
     * Atomically recovers or updates a provably unsent delivery row after a stale match
     * is replaced by a fresh qualified match. Fails closed (returns 0) if a worker has
     * claimed, attempted, submitted, or sent the delivery, or if it was cancelled for
     * any reason other than MATCH_STALE.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("""
            UPDATE NotificationDeliveryLog d
               SET d.deliveryStatus = :newStatus,
                   d.scheduledFor = :scheduledFor,
                   d.cancelledReason = null
             WHERE d.id = :id
               AND d.attemptCount = 0
               AND d.submissionStartedAt IS NULL
               AND d.sentAt IS NULL
               AND d.providerMessageId IS NULL
               AND d.lockedAt IS NULL
               AND d.lockedBy IS NULL
               AND (
                   d.deliveryStatus = com.placementpilot.backend.notification.entity.DeliveryStatus.PENDING
                   OR d.deliveryStatus = com.placementpilot.backend.notification.entity.DeliveryStatus.DEFERRED
                   OR (
                       d.deliveryStatus = com.placementpilot.backend.notification.entity.DeliveryStatus.CANCELLED
                       AND d.cancelledReason = 'MATCH_STALE'
                   )
               )
            """)
    int tryRecoverUnsentDelivery(
            @Param("id") UUID id,
            @Param("newStatus") DeliveryStatus newStatus,
            @Param("scheduledFor") Instant scheduledFor
    );
}
