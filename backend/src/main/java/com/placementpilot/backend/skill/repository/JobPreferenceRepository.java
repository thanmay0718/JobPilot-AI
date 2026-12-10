package com.placementpilot.backend.skill.repository;

import com.placementpilot.backend.skill.entity.JobPreference;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface JobPreferenceRepository extends JpaRepository<JobPreference, UUID> {

    Optional<JobPreference> findByUserId(UUID userId);
}
