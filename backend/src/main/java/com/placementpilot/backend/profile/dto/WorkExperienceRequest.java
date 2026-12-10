package com.placementpilot.backend.profile.dto;

import com.placementpilot.backend.profile.entity.EmploymentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record WorkExperienceRequest(
        @NotBlank(message = "Company name is required")
        @Size(max = 200, message = "Company name must not exceed 200 characters")
        String companyName,

        @NotBlank(message = "Job title is required")
        @Size(max = 150, message = "Job title must not exceed 150 characters")
        String jobTitle,

        @NotNull(message = "Employment type is required")
        EmploymentType employmentType,

        @Size(max = 150, message = "Location must not exceed 150 characters")
        String location,

        boolean remote,

        @NotNull(message = "Start date is required")
        LocalDate startDate,

        LocalDate endDate,
        boolean current,

        @Size(max = 3000, message = "Description must not exceed 3000 characters")
        String description
) {
    public WorkExperienceRequest {
        companyName = companyName == null ? null : companyName.trim();
        jobTitle = jobTitle == null ? null : jobTitle.trim();
        location = location == null ? null : location.trim();
        description = description == null ? null : description.trim();
    }
}
