package com.placementpilot.backend.analytics.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Strictly read-only response DTOs for Career Analytics endpoints (/api/v1/analytics/*).
 * Every rate carries its explicit numerator and denominator so callers can distinguish
 * insufficient evidence from a true 0% outcome.
 */
public final class CareerAnalyticsDtos {

    private CareerAnalyticsDtos() {
    }

    public record AppliedFilterMeta(
            String range,
            LocalDate fromDate,
            LocalDate toDate,
            String timezone,
            LocalDate previousFromDate,
            LocalDate previousToDate,
            boolean comparisonAvailable,
            String company,
            String role,
            String location,
            String employmentType,
            String workMode,
            UUID resumeId
    ) {
    }

    public record TrendPoint(
            String label,
            LocalDate date,
            BigDecimal value
    ) {
    }

    public record KpiMetric(
            String key,
            String label,
            BigDecimal currentValue,
            BigDecimal previousValue,
            BigDecimal absoluteDelta,
            BigDecimal changeValue,
            String changeUnit, // "COUNT" | "PERCENT" | "PERCENTAGE_POINTS" | "SCORE"
            Long numerator,
            Long denominator,
            boolean comparisonAvailable,
            String comparisonNote,
            String populationBasis, // "SUBMITTED_IN_PERIOD" | "EVENTS_IN_PERIOD" | "CURRENT_STATE" | "UPCOMING"
            String explanation,
            List<TrendPoint> trend
    ) {
    }

    public record OverviewResponse(
            AppliedFilterMeta filters,
            long totalSavedJobs,
            long totalApplicationsAllTime,
            long totalSubmittedInPeriod,
            long totalSubmittedAllTime,
            long upcomingFollowUps,
            long overdueFollowUps,
            long upcomingInterviews,
            long assessmentsPending,
            long offersAccepted,
            long offersDeclined,
            long undecidedOffers,
            BigDecimal offerAcceptanceRate,
            List<KpiMetric> kpis,
            List<MilestoneCount> milestones,
            List<InsightItem> topInsights,
            FilterOptions availableFilters
    ) {
    }

    public record FilterOptions(
            List<String> companies,
            List<String> roles,
            List<String> locations,
            List<String> employmentTypes,
            List<String> workModes,
            List<ResumeFilterOption> resumes
    ) {
    }

    public record ResumeFilterOption(
            UUID id,
            String displayName,
            Integer versionNumber,
            boolean primary,
            boolean deleted
    ) {
    }

    public record TimelineBucket(
            String label,
            LocalDate startDate,
            LocalDate endDate,
            long currentCount,
            long previousCount
    ) {
    }

    public record MilestoneCount(
            String milestone,
            String label,
            long count,
            long denominator,
            BigDecimal rate,
            String evidenceNote
    ) {
    }

    public record StatusCount(
            String status,
            String label,
            long count
    ) {
    }

    public record OutcomeSummary(
            long rejected,
            long withdrawn,
            long offerAccepted,
            long offerDeclined,
            long pendingActive,
            long totalSubmitted
    ) {
    }

    public record CalendarDay(
            LocalDate date,
            long count,
            int weekday
    ) {
    }

    public record ApplicationPerformanceResponse(
            AppliedFilterMeta filters,
            String granularity,
            long totalSubmittedInPeriod,
            long totalSubmittedPreviousPeriod,
            List<TimelineBucket> timeline,
            List<MilestoneCount> milestones,
            List<StatusCount> statusDistribution,
            OutcomeSummary outcomes,
            List<CalendarDay> activityCalendar,
            String methodologyNote
    ) {
    }

    public record RoundTypeBreakdown(
            String roundType,
            String label,
            long total,
            long scheduled,
            long completed,
            long passed,
            long failed,
            long resultPending,
            long cancelled,
            long rescheduled,
            long pastAwaitingUpdate
    ) {
    }

    public record FeedbackSummary(
            UUID roundId,
            UUID applicationId,
            String companyName,
            String jobTitle,
            String roundType,
            String status,
            String result,
            Instant completedAt,
            String feedback
    ) {
    }

    public record InterviewPerformanceResponse(
            AppliedFilterMeta filters,
            long totalRounds,
            long scheduledRounds,
            long completedRounds,
            long cancelledRounds,
            long rescheduledRounds,
            long upcomingInterviews,
            long assessmentsPending,
            long assessmentsCompleted,
            long pastAwaitingUpdate,
            BigDecimal medianDaysToFirstInterview,
            int submissionToInterviewSamples,
            BigDecimal medianDaysInterviewToOffer,
            int interviewToOfferSamples,
            List<RoundTypeBreakdown> byRoundType,
            List<FeedbackSummary> recentFeedback,
            String methodologyNote
    ) {
    }

    public record ResumePerformanceItem(
            String key,
            UUID resumeId,
            UUID collectionId,
            String displayName,
            Integer versionNumber,
            boolean primary,
            boolean deleted,
            boolean unattributed,
            long applicationsSubmitted,
            long shortlists,
            long interviewsReached,
            long offersReceived,
            BigDecimal interviewRate,
            BigDecimal offerRate,
            BigDecimal averageMatchScore,
            int scoreSampleCount,
            boolean lowSampleWarning,
            String sampleWarningMessage
    ) {
    }

    public record ResumePerformanceResponse(
            AppliedFilterMeta filters,
            int totalVersions,
            long totalSubmittedInPeriod,
            long unattributedApplications,
            List<ResumePerformanceItem> versions,
            String methodologyNote
    ) {
    }

    public record SkillDemandItem(
            String skillKey,
            String skillName,
            long requiredByJobs,
            long preferredByJobs,
            long totalDistinctJobs,
            long matchedInJobs,
            long missingRequiredInJobs,
            long missingPreferredInJobs,
            BigDecimal coverageRate,
            long companyCount,
            List<String> companies,
            List<String> roles,
            List<UUID> jobIds
    ) {
    }

    public record SkillPriorityItem(
            String skillKey,
            String skillName,
            BigDecimal priorityScore,
            long requiredByJobs,
            long preferredByJobs,
            long missingEvidenceJobs,
            long companyCount,
            String rationale,
            List<String> companies,
            List<UUID> jobIds
    ) {
    }

    public record SkillIntelligenceResponse(
            AppliedFilterMeta filters,
            String dataProvenance,
            long analyzedJobsCount,
            long jobsWithSkillRequirements,
            BigDecimal overallRequiredSkillCoverage,
            long totalRequiredMentions,
            long matchedRequiredMentions,
            boolean hasResumeEvidence,
            List<SkillDemandItem> mostRequestedSkills,
            List<SkillDemandItem> mostMatchedSkills,
            List<SkillDemandItem> missingRequiredSkills,
            List<SkillDemandItem> missingPreferredSkills,
            List<SkillDemandItem> resumeSupportedSkills,
            List<SkillPriorityItem> improvementPriorities,
            String methodologyNote
    ) {
    }

    public record CompanyApplicationItem(
            UUID applicationId,
            UUID jobId,
            String jobTitle,
            String status,
            Instant appliedAt,
            Instant updatedAt,
            BigDecimal snapshotMatchScore,
            String snapshotResumeName
    ) {
    }

    public record CompanyPerformanceItem(
            String companyName,
            long applicationsCount,
            long submittedCount,
            long shortlistsCount,
            long interviewsCount,
            long offersCount,
            Map<String, Long> currentStatuses,
            Instant lastInteractionAt,
            BigDecimal averageMatchScore,
            int scoreSampleCount,
            List<CompanyApplicationItem> applications
    ) {
    }

    public record CompanyInsightsResponse(
            AppliedFilterMeta filters,
            long totalCompanies,
            int page,
            int size,
            int totalPages,
            List<CompanyPerformanceItem> companies,
            String methodologyNote
    ) {
    }

    public record InsightItem(
            String id,
            String category,
            String severity, // "ACTION" | "POSITIVE" | "WARNING" | "INFO"
            String title,
            String observation,
            String evidence,
            String timePeriod,
            Long sampleSize,
            String suggestedAction,
            String targetRoute
    ) {
    }

    public record CareerInsightsResponse(
            AppliedFilterMeta filters,
            List<InsightItem> insights,
            String methodologyNote
    ) {
    }
}
