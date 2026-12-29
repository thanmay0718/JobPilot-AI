package com.placementpilot.backend.matching.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * DTOs for explainable resume-to-job matching APIs and the internal AI-service contract.
 */
public final class MatchDtos {

    private MatchDtos() {
    }

    public record MatchJobRequest(
            UUID resumeId
    ) {
    }

    public record AiMatchCandidateInput(
            List<String> skills,
            Integer totalExperienceMonths,
            String experienceDurationStatus,
            String resumeConfidence,
            Integer graduationYear,
            List<String> preferredRoles,
            List<String> preferredLocations,
            String remotePreference,
            boolean hasParsedResume
    ) {
    }

    public record AiMatchLocationInput(
            String city,
            String state,
            String countryCode,
            boolean remote
    ) {
    }

    public record AiMatchJobInput(
            String title,
            String roleCategory,
            List<String> requiredSkills,
            List<String> preferredSkills,
            Double experienceMinYears,
            Double experienceMaxYears,
            Integer graduationYearMin,
            Integer graduationYearMax,
            String workMode,
            List<AiMatchLocationInput> locations
    ) {
    }

    public record AiMatchScoreRequest(
            AiMatchCandidateInput candidate,
            AiMatchJobInput job
    ) {
    }

    public record SkillComparisonDto(
            List<String> matchedRequired,
            List<String> missingRequired,
            List<String> matchedPreferred,
            List<String> missingPreferred
    ) {
    }

    public record FactorResultDto(
            String factor,
            Double weight,
            String status,
            Double score,
            String note
    ) {
    }

    public record AiMatchScorePayload(
            String algorithmVersion,
            BigDecimal matchScore,
            BigDecimal skillMatchScore,
            BigDecimal roleRelevanceScore,
            BigDecimal dataCompletenessScore,
            String confidenceLevel,
            String experienceFit,
            String locationFit,
            String workModeFit,
            String graduationFit,
            SkillComparisonDto skills,
            List<FactorResultDto> factors,
            List<String> unknownData,
            String summary,
            String matchedSkillsSummary,
            String missingSkillsSummary,
            String eligibilityNotes
    ) {
    }

    public record MatchDetailsPayload(
            String experienceFit,
            String locationFit,
            String workModeFit,
            String graduationFit,
            SkillComparisonDto skills,
            List<FactorResultDto> factors,
            List<String> unknownData,
            List<String> candidateSkillSources
    ) {
    }

    public record MatchExplanationDto(
            String summary,
            String matchedSkillsSummary,
            String missingSkillsSummary,
            String eligibilityNotes
    ) {
    }

    public record JobMatchResponse(
            UUID id,
            UUID jobId,
            String jobTitle,
            String companyName,
            String jobStatus,
            String applicationUrl,
            String location,
            String workMode,
            String employmentType,
            BigDecimal experienceMinYears,
            BigDecimal experienceMaxYears,
            BigDecimal salaryMin,
            BigDecimal salaryMax,
            String salaryCurrency,
            Instant postedAt,
            Instant firstSeenAt,
            UUID resumeId,
            UUID resumeParseResultId,
            String algorithmVersion,
            BigDecimal matchScore,
            BigDecimal skillMatchScore,
            BigDecimal roleRelevanceScore,
            BigDecimal dataCompletenessScore,
            String confidenceLevel,
            boolean locationCompatible,
            boolean graduationEligible,
            boolean experienceCompatible,
            String experienceFit,
            String locationFit,
            String workModeFit,
            String graduationFit,
            boolean latest,
            boolean stale,
            Instant generatedAt,
            SkillComparisonDto skills,
            List<FactorResultDto> factors,
            List<String> unknownData,
            List<String> candidateSkillSources,
            MatchExplanationDto explanation,
            String qualificationStatus,
            String qualificationReason
    ) {
    }

    /**
     * Side-effect-free job-specific resume analysis response.
     * Never persists to job_matches, never mutates primary resume, never triggers notifications.
     */
    public record JobMatchAnalysisResponse(
            boolean sideEffectFree,
            UUID jobId,
            String jobTitle,
            String companyName,
            String jobStatus,
            String location,
            String workMode,
            String employmentType,
            UUID resumeId,
            String resumeDisplayName,
            Integer resumeVersionNumber,
            boolean resumePrimary,
            String resumeParseStatus,
            UUID resumeParseResultId,
            String algorithmVersion,
            BigDecimal matchScore,
            BigDecimal skillMatchScore,
            BigDecimal roleRelevanceScore,
            BigDecimal dataCompletenessScore,
            String confidenceLevel,
            String experienceFit,
            String locationFit,
            String workModeFit,
            String graduationFit,
            SkillComparisonDto skills,
            List<FactorResultDto> factors,
            List<String> unknownData,
            List<String> candidateSkillSources,
            MatchExplanationDto explanation,
            Instant analyzedAt
    ) {
    }

    /**
     * Authoritative backend readiness snapshot used to render truthful, actionable
     * empty states on Recommended Jobs without guessing or falling back.
     */
    public record MatchReadinessResponse(
            String state,
            long activeJobsCount,
            long eligibleJobsCount,
            boolean hasPrimaryResume,
            UUID primaryResumeId,
            String primaryResumeFileName,
            String primaryResumeParseStatus,
            long evaluatedMatchesCount,
            long qualifiedMatchesCount,
            long belowThresholdMatchesCount,
            long staleMatchesCount,
            long savedMatchesCount,
            boolean aiServiceConfigured,
            boolean aiServiceHealthy,
            boolean matchingInProgress,
            Integer minMatchScoreThreshold
    ) {
    }

    /**
     * Exact completion summary returned by the user-triggered "Find My Matches" action.
     */
    public record FindMyMatchesSummaryResponse(
            int evaluated,
            int qualified,
            int belowThreshold,
            int ineligible,
            int alreadyCurrent,
            int failed,
            int obsoleteDiscarded,
            long durationMs
    ) {
    }
}
