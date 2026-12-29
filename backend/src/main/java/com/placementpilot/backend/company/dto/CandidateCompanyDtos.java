package com.placementpilot.backend.company.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Strictly candidate-safe DTOs for Company Intelligence APIs (/api/v1/companies/*).
 * Excludes internal discovery priority, source provenance, manual override flags,
 * and administrative verification notes.
 */
public final class CandidateCompanyDtos {

    private CandidateCompanyDtos() {
    }

    public record CompanyDirectoryItem(
            UUID id,
            String slug,
            String name,
            String industry,
            String headquartersLocation,
            String countryCode,
            String companySizeCategory,
            String verificationStatus,
            String careersVerificationStatus,
            String officialWebsite,
            String careersUrl,
            long activeOpenings,
            long qualifiedMatches,
            long analyzedJobsCount,
            BigDecimal bestMatchScore,
            boolean previouslyApplied,
            long savedJobsCount,
            List<String> roleTags,
            List<String> recommendationReasons,
            Instant latestPostedAt
    ) {
    }

    public record CompanyDirectorySummary(
            long totalVerifiedCompanies,
            long companiesWithOpenings,
            long companiesWithQualifiedMatches,
            long companiesPreviouslyApplied
    ) {
    }

    public record CompanyDirectoryResponse(
            CompanyDirectorySummary summary,
            List<CompanyDirectoryItem> content,
            int page,
            int size,
            long totalElements,
            int totalPages,
            boolean first,
            boolean last,
            boolean empty
    ) {
    }

    public record CompanyDetailResponse(
            UUID id,
            String slug,
            String name,
            String industry,
            String description,
            String headquartersLocation,
            String countryCode,
            String companySizeCategory,
            String verificationStatus,
            Instant lastVerifiedAt,
            String officialWebsite,
            String careersUrl,
            String careersVerificationStatus,
            long activeOpenings,
            long analyzedJobsCount,
            long qualifiedMatches,
            long belowThresholdMatches,
            BigDecimal bestMatchScore,
            BigDecimal averageMatchScore,
            long savedJobsCount,
            long submittedApplicationsCount,
            boolean previouslyApplied,
            List<String> roleTags,
            List<String> activeLocations,
            List<String> recommendationReasons
    ) {
    }

    public record CompanySkillItem(
            String skillKey,
            String skillName,
            long requiredInJobs,
            long preferredInJobs,
            long matchedInJobs,
            long missingRequiredInJobs,
            List<UUID> jobIds
    ) {
    }

    public record CompanyInsightsResponse(
            UUID companyId,
            String companyName,
            long activeOpenings,
            long analyzedJobsCount,
            long qualifiedMatches,
            long belowThresholdMatches,
            BigDecimal bestMatchScore,
            BigDecimal averageMatchScore,
            List<CompanySkillItem> requiredSkills,
            List<CompanySkillItem> preferredSkills,
            List<CompanySkillItem> missingRequiredSkills,
            String methodologyNote
    ) {
    }

    public record CompanyHistoryApplicationItem(
            UUID applicationId,
            UUID jobId,
            String jobTitle,
            String status,
            Instant appliedAt,
            Instant updatedAt,
            BigDecimal snapshotMatchScore,
            String snapshotResumeName,
            String followUpDate
    ) {
    }

    public record CompanyHistoryResponse(
            UUID companyId,
            String companyName,
            long totalSubmitted,
            long savedJobsCount,
            long activeApplications,
            long interviewMilestones,
            long offersReceived,
            long rejections,
            long withdrawals,
            Instant lastActivityAt,
            List<CompanyHistoryApplicationItem> applications,
            String methodologyNote
    ) {
    }

    public record CompanyFilterOptionsResponse(
            List<String> industries,
            List<String> sizeCategories,
            List<String> headquartersLocations,
            List<String> employmentTypes,
            List<String> workModes
    ) {
    }
}
