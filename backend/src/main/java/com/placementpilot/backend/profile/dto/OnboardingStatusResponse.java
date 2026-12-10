package com.placementpilot.backend.profile.dto;

import java.time.Instant;
import java.util.List;

/**
 * Backend-calculated onboarding & profile completion status.
 */
public record OnboardingStatusResponse(
        boolean onboardingCompleted,
        Instant onboardingCompletedAt,
        short profileCompletionPercentage,
        List<String> completedSections,
        List<String> pendingSections,
        List<String> missingRequiredFields
) {
}
