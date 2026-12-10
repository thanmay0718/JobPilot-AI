package com.placementpilot.backend.skill.dto;

import com.placementpilot.backend.skill.entity.RemotePreference;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record JobPreferencesRequest(
        @NotNull(message = "Remote preference is required")
        RemotePreference remotePreference,

        @DecimalMin(value = "0.0", message = "Minimum expected salary must be >= 0")
        BigDecimal minExpectedSalary,

        @DecimalMin(value = "0.0", message = "Maximum expected salary must be >= 0")
        BigDecimal maxExpectedSalary,

        @Size(min = 3, max = 3, message = "Salary currency must be a 3-letter ISO code")
        String salaryCurrency,

        @Min(value = 0, message = "Minimum match score must be >= 0")
        @Max(value = 100, message = "Minimum match score must be <= 100")
        Short minMatchScore,

        @Min(value = 0, message = "Notice period days must be >= 0")
        Short noticePeriodDays,

        @Valid
        List<PreferredRoleDto> preferredRoles,

        @Valid
        List<PreferredLocationDto> preferredLocations
) {
    public JobPreferencesRequest {
        salaryCurrency = (salaryCurrency == null || salaryCurrency.isBlank())
                ? "INR"
                : salaryCurrency.trim().toUpperCase();
        if (minMatchScore == null) {
            minMatchScore = 70;
        }
    }
}
