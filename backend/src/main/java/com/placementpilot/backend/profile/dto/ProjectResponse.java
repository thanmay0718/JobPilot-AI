package com.placementpilot.backend.profile.dto;

import java.time.LocalDate;
import java.util.UUID;

public record ProjectResponse(
        UUID id,
        String title,
        String summary,
        String techStackSummary,
        String repositoryUrl,
        String liveUrl,
        LocalDate startDate,
        LocalDate endDate,
        boolean current
) {
}
