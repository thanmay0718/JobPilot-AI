package com.placementpilot.backend.application.repository;

import com.placementpilot.backend.application.entity.ApplicationRecruiter;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ApplicationRecruiterRepository extends JpaRepository<ApplicationRecruiter, UUID> {

    Optional<ApplicationRecruiter> findByApplicationId(UUID applicationId);
}
