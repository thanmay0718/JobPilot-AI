package com.placementpilot.backend.company.dto;

/**
 * Aggregated discovery registry health and coverage metrics for administrators.
 */
public record DiscoveryOverviewResponse(
        long totalCompanies,
        long activeCompanies,
        long verifiedCompanies,
        long companiesWithCareersUrl,
        long companiesWithDetectedAts,
        long companiesRequiringManualVerification,
        long totalActiveCompanySources,
        long healthyCompanySources,
        long degradedCompanySources,
        long failingCompanySources,
        long totalActiveJobSources,
        long healthyJobSources,
        long degradedJobSources,
        long failingJobSources
) {
}
