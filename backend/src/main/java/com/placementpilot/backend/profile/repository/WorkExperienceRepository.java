package com.placementpilot.backend.profile.repository;

import com.placementpilot.backend.profile.entity.WorkExperience;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkExperienceRepository extends JpaRepository<WorkExperience, UUID> {

    List<WorkExperience> findByUserIdOrderByStartDateDesc(UUID userId);

    Optional<WorkExperience> findByIdAndUserId(UUID id, UUID userId);
}
