package com.placementpilot.backend.profile.dto;

import com.placementpilot.backend.common.model.AcademicScoreScale;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record EducationResponse(
        UUID id,
        String institutionName,
        String degree,
        String fieldOfStudy,
        LocalDate startDate,
        LocalDate endDate,
        boolean current,
        BigDecimal gradeValue,
        AcademicScoreScale gradeScale,
        String description
) {
}
