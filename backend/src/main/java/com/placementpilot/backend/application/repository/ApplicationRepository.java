package com.placementpilot.backend.application.repository;

import com.placementpilot.backend.application.entity.Application;
import com.placementpilot.backend.common.model.ApplicationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ApplicationRepository extends JpaRepository<Application, UUID> {

    Optional<Application> findByUserIdAndJobId(UUID userId, UUID jobId);

    boolean existsByUserIdAndJobId(UUID userId, UUID jobId);

    Page<Application> findByUserIdAndStatusOrderByUpdatedAtDesc(UUID userId, ApplicationStatus status, Pageable pageable);

    Page<Application> findByUserIdOrderByUpdatedAtDesc(UUID userId, Pageable pageable);
}
