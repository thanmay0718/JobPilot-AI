package com.placementpilot.backend.notification.repository;

import com.placementpilot.backend.notification.entity.NotificationPreference;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreference, UUID> {

    Optional<NotificationPreference> findByUserId(UUID userId);

    @Query("""
            SELECT p.user.id FROM NotificationPreference p
             WHERE p.emailEnabled = true
               AND p.paused = false
               AND p.deliveryMode IN ('DAILY_DIGEST', 'CUSTOM_SCHEDULE', 'HYBRID')
               AND p.nextExecutionAt IS NOT NULL
               AND p.nextExecutionAt <= :now
             ORDER BY p.nextExecutionAt ASC, p.id ASC
            """)
    List<UUID> findDueScheduledUserIds(@Param("now") Instant now, Pageable pageable);

    /**
     * Atomically claims a due scheduled execution slot guarded by scheduleVersion
     * so concurrent scheduler passes cannot double-send and preference edits invalidate
     * obsolete in-flight slots.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("""
            UPDATE NotificationPreference p
               SET p.nextExecutionAt = :nextExecutionAt,
                   p.lastAttemptAt = :now
             WHERE p.user.id = :userId
               AND p.emailEnabled = true
               AND p.paused = false
               AND p.deliveryMode IN ('DAILY_DIGEST', 'CUSTOM_SCHEDULE', 'HYBRID')
               AND p.scheduleVersion = :expectedVersion
               AND p.nextExecutionAt IS NOT NULL
               AND p.nextExecutionAt <= :now
            """)
    int tryClaimScheduleSlot(
            @Param("userId") UUID userId,
            @Param("expectedVersion") Integer expectedVersion,
            @Param("now") Instant now,
            @Param("nextExecutionAt") Instant nextExecutionAt
    );
}
