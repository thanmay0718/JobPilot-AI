package com.placementpilot.backend.profile.dto;

import com.placementpilot.backend.common.model.AcademicScoreScale;
import com.placementpilot.backend.profile.entity.ExperienceLevel;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Candidate personal, academic, and completion summary DTO.
 */
public record ProfileSummaryResponse(
        UUID userId,
        String email,
        String fullName,
        String phoneNumber,
        String collegeName,
        String degree,
        String branch,
        Short graduationYear,
        BigDecimal academicScore,
        AcademicScoreScale academicScoreType,
        ExperienceLevel experienceLevel,
        BigDecimal totalExperienceYears,
        String githubUrl,
        String linkedinUrl,
        String portfolioUrl,
        String currentCity,
        String currentState,
        String currentCountry,
        short profileCompletionPercentage,
        boolean profileComplete,
        boolean onboardingCompleted,
        Instant onboardingCompletedAt
) {
}
