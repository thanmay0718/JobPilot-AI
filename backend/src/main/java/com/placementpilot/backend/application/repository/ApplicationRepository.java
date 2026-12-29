package com.placementpilot.backend.application.repository;

import com.placementpilot.backend.application.entity.Application;
import com.placementpilot.backend.common.model.ApplicationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ApplicationRepository extends JpaRepository<Application, UUID>, JpaSpecificationExecutor<Application> {

    Optional<Application> findByIdAndUserId(UUID id, UUID userId);

    Optional<Application> findByUserIdAndJobId(UUID userId, UUID jobId);

    boolean existsByUserIdAndJobId(UUID userId, UUID jobId);

    Page<Application> findByUserIdAndStatusOrderByUpdatedAtDesc(UUID userId, ApplicationStatus status, Pageable pageable);

    Page<Application> findByUserIdOrderByUpdatedAtDesc(UUID userId, Pageable pageable);

    List<Application> findByUserId(UUID userId);

    List<Application> findByUserIdAndJobCompanyId(UUID userId, UUID companyId);

    long countByUserIdAndJobCompanyIdAndAppliedAtIsNotNull(UUID userId, UUID companyId);

    long countByUserIdAndStatus(UUID userId, ApplicationStatus status);

    long countByUserIdAndAppliedAtIsNotNull(UUID userId);

    @Query("""
            SELECT COUNT(a) FROM Application a
             WHERE a.user.id = :userId
               AND a.followUpDate IS NOT NULL
               AND a.followUpDate >= :today
               AND a.status NOT IN :excludedStatuses
            """)
    long countUpcomingFollowUps(
            @Param("userId") UUID userId,
            @Param("today") LocalDate today,
            @Param("excludedStatuses") Collection<ApplicationStatus> excludedStatuses
    );

    @Query("SELECT AVG(a.snapshotMatchScore) FROM Application a WHERE a.user.id = :userId AND a.snapshotMatchScore IS NOT NULL AND a.appliedAt IS NOT NULL")
    BigDecimal findAverageMatchScoreForSubmitted(@Param("userId") UUID userId);

    long countByUserIdAndAppliedAtGreaterThanEqual(UUID userId, Instant since);
}
