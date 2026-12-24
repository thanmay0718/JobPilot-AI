package com.placementpilot.backend.profile.repository;

import com.placementpilot.backend.profile.entity.ResumeParseResult;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ResumeParseResultRepository extends JpaRepository<ResumeParseResult, UUID> {

    Optional<ResumeParseResult> findByResumeId(UUID resumeId);
}
