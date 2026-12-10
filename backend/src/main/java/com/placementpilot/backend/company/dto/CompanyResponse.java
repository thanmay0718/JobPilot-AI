package com.placementpilot.backend.company.dto;

import com.placementpilot.backend.company.entity.CareersVerificationStatus;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Company registry response DTO.
 */
public record CompanyResponse(
        UUID id,
        String slug,
        String name,
        String normalizedName,
        String officialWebsite,
        String normalizedDomain,
        String careersUrl,
        CompanyIndustry industry,
        String description,
        String countryCode,
        String headquartersLocation,
        CompanySizeCategory companySizeCategory,
        CompanyVerificationStatus verificationStatus,
        CareersVerificationStatus careersVerificationStatus,
        Instant careersLastCheckedAt,
        String careersCheckNotes,
        Instant lastVerifiedAt,
        boolean active,
        int discoveryPriority,
        String sourceProvenance,
        boolean manualOverride,
        Instant createdAt,
        Instant updatedAt
) {
}
