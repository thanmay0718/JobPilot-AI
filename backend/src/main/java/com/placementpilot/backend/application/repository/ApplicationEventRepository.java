package com.placementpilot.backend.application.repository;

import com.placementpilot.backend.application.entity.ApplicationEvent;
import com.placementpilot.backend.common.model.ApplicationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ApplicationEventRepository extends JpaRepository<ApplicationEvent, UUID> {

    List<ApplicationEvent> findByApplicationIdOrderByOccurredAtAsc(UUID applicationId);

    List<ApplicationEvent> findByApplicationIdOrderByOccurredAtAscIdAsc(UUID applicationId);

    @Query("""
            SELECT e
              FROM ApplicationEvent e
             WHERE e.application.user.id = :userId
             ORDER BY e.occurredAt ASC, e.id ASC
            """)
    List<ApplicationEvent> findAllByUserIdOrderByOccurredAtAsc(@Param("userId") UUID userId);

    @Query("""
            SELECT COUNT(DISTINCT e.application.id)
              FROM ApplicationEvent e
             WHERE e.application.user.id = :userId
               AND e.application.appliedAt IS NOT NULL
               AND e.toStatus IN :statuses
            """)
    long countDistinctSubmittedApplicationsEverReached(
            @Param("userId") UUID userId,
            @Param("statuses") List<ApplicationStatus> statuses
    );
}
