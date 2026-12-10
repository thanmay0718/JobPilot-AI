package com.placementpilot.backend.skill.dto;

import com.placementpilot.backend.skill.entity.RemotePreference;

import java.math.BigDecimal;
import java.util.List;

public record JobPreferencesResponse(
        RemotePreference remotePreference,
        BigDecimal minExpectedSalary,
        BigDecimal maxExpectedSalary,
        String salaryCurrency,
        Short minMatchScore,
        Short noticePeriodDays,
        List<PreferredRoleDto> preferredRoles,
        List<PreferredLocationDto> preferredLocations
) {
}
