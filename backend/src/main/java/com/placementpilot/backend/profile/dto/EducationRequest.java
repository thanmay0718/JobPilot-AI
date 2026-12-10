package com.placementpilot.backend.profile.dto;

import com.placementpilot.backend.common.model.AcademicScoreScale;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Create/update request for an education history entry.
 */
public record EducationRequest(
        @NotBlank(message = "Institution name is required")
        @Size(max = 255, message = "Institution name must not exceed 255 characters")
        String institutionName,

        @NotBlank(message = "Degree is required")
        @Size(max = 100, message = "Degree must not exceed 100 characters")
        String degree,

        @Size(max = 120, message = "Field of study must not exceed 120 characters")
        String fieldOfStudy,

        LocalDate startDate,
        LocalDate endDate,
        boolean current,

        @DecimalMin(value = "0.0", message = "Grade value must be >= 0")
        BigDecimal gradeValue,

        AcademicScoreScale gradeScale,

        @Size(max = 2000, message = "Description must not exceed 2000 characters")
        String description
) {
    public EducationRequest {
        institutionName = institutionName == null ? null : institutionName.trim();
        degree = degree == null ? null : degree.trim();
        fieldOfStudy = fieldOfStudy == null ? null : fieldOfStudy.trim();
        description = description == null ? null : description.trim();
    }
}
