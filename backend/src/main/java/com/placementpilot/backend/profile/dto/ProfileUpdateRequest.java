package com.placementpilot.backend.profile.dto;

import com.placementpilot.backend.common.model.AcademicScoreScale;
import com.placementpilot.backend.profile.entity.ExperienceLevel;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Profile update payload. Null fields preserve existing persisted values.
 */
public record ProfileUpdateRequest(
        @Size(min = 1, max = 150, message = "Full name must be between 1 and 150 characters")
        String fullName,

        @Pattern(regexp = "^\\+?[0-9\\s\\-()]{7,20}$", message = "Phone number format is invalid")
        String phoneNumber,

        @Size(max = 255, message = "College name must not exceed 255 characters")
        String collegeName,

        @Size(max = 100, message = "Degree must not exceed 100 characters")
        String degree,

        @Size(max = 120, message = "Branch must not exceed 120 characters")
        String branch,

        @Min(value = 1990, message = "Graduation year must be >= 1990")
        @Max(value = 2050, message = "Graduation year must be <= 2050")
        Short graduationYear,

        @DecimalMin(value = "0.0", message = "Academic score must be >= 0")
        @DecimalMax(value = "100.0", message = "Academic score must be <= 100")
        BigDecimal academicScore,

        AcademicScoreScale academicScoreType,

        ExperienceLevel experienceLevel,

        @DecimalMin(value = "0.0", message = "Total experience years must be >= 0")
        @DecimalMax(value = "60.0", message = "Total experience years must be <= 60")
        BigDecimal totalExperienceYears,

        @Pattern(regexp = "^https?://.+", message = "GitHub URL must start with http:// or https://")
        @Size(max = 500, message = "GitHub URL must not exceed 500 characters")
        String githubUrl,

        @Pattern(regexp = "^https?://.+", message = "LinkedIn URL must start with http:// or https://")
        @Size(max = 500, message = "LinkedIn URL must not exceed 500 characters")
        String linkedinUrl,

        @Pattern(regexp = "^https?://.+", message = "Portfolio URL must start with http:// or https://")
        @Size(max = 500, message = "Portfolio URL must not exceed 500 characters")
        String portfolioUrl,

        @Size(max = 100, message = "Current city must not exceed 100 characters")
        String currentCity,

        @Size(max = 100, message = "Current state must not exceed 100 characters")
        String currentState,

        @Size(max = 100, message = "Current country must not exceed 100 characters")
        String currentCountry
) {
    public ProfileUpdateRequest {
        fullName = trimOrNull(fullName);
        phoneNumber = trimOrNull(phoneNumber);
        collegeName = trimOrNull(collegeName);
        degree = trimOrNull(degree);
        branch = trimOrNull(branch);
        githubUrl = trimOrNull(githubUrl);
        linkedinUrl = trimOrNull(linkedinUrl);
        portfolioUrl = trimOrNull(portfolioUrl);
        currentCity = trimOrNull(currentCity);
        currentState = trimOrNull(currentState);
        currentCountry = trimOrNull(currentCountry);
    }

    private static String trimOrNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
