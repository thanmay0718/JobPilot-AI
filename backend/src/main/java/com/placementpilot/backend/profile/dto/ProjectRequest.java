package com.placementpilot.backend.profile.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record ProjectRequest(
        @NotBlank(message = "Project title is required")
        @Size(max = 200, message = "Project title must not exceed 200 characters")
        String title,

        @Size(max = 3000, message = "Summary must not exceed 3000 characters")
        String summary,

        @Size(max = 500, message = "Tech stack summary must not exceed 500 characters")
        String techStackSummary,

        @Pattern(regexp = "^https?://.+", message = "Repository URL must start with http:// or https://")
        @Size(max = 500, message = "Repository URL must not exceed 500 characters")
        String repositoryUrl,

        @Pattern(regexp = "^https?://.+", message = "Live URL must start with http:// or https://")
        @Size(max = 500, message = "Live URL must not exceed 500 characters")
        String liveUrl,

        LocalDate startDate,
        LocalDate endDate,
        boolean current
) {
    public ProjectRequest {
        title = title == null ? null : title.trim();
        summary = trimOrNull(summary);
        techStackSummary = trimOrNull(techStackSummary);
        repositoryUrl = trimOrNull(repositoryUrl);
        liveUrl = trimOrNull(liveUrl);
    }

    private static String trimOrNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
