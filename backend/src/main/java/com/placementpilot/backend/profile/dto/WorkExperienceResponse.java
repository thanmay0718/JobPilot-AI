package com.placementpilot.backend.profile.dto;

import com.placementpilot.backend.profile.entity.EmploymentType;

import java.time.LocalDate;
import java.util.UUID;

public record WorkExperienceResponse(
        UUID id,
        String companyName,
        String jobTitle,
        EmploymentType employmentType,
        String location,
        boolean remote,
        LocalDate startDate,
        LocalDate endDate,
        boolean current,
        String description
) {
}
