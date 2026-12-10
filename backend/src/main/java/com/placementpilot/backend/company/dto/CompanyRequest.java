package com.placementpilot.backend.company.dto;

import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Admin request to create or update a registered company.
 */
public record CompanyRequest(
        @NotBlank(message = "Slug is required")
        @Size(max = 120)
        String slug,

        @NotBlank(message = "Company name is required")
        @Size(max = 200)
        String name,

        @NotBlank(message = "Official website is required")
        @Size(max = 500)
        String officialWebsite,

        @Size(max = 500)
        String careersUrl,

        @NotNull(message = "Industry is required")
        CompanyIndustry industry,

        @Size(max = 5000)
        String description,

        @NotBlank(message = "Country code is required")
        @Size(min = 2, max = 2)
        String countryCode,

        @NotBlank(message = "Headquarters location is required")
        @Size(max = 150)
        String headquartersLocation,

        @NotNull(message = "Company size category is required")
        CompanySizeCategory companySizeCategory,

        CompanyVerificationStatus verificationStatus,

        @Min(1)
        @Max(1000)
        Integer discoveryPriority
) {
}
