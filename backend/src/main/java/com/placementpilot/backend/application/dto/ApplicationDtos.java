package com.placementpilot.backend.application.dto;

import com.placementpilot.backend.application.entity.InterviewMode;
import com.placementpilot.backend.application.entity.InterviewRoundStatus;
import com.placementpilot.backend.application.entity.InterviewRoundType;
import com.placementpilot.backend.application.entity.OfferDecision;
import com.placementpilot.backend.common.model.ApplicationStatus;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ApplicationDtos {

    private ApplicationDtos() {
    }

    public record SaveJobRequest(
            @NotNull UUID jobId,
            @Size(max = 2000) String notes
    ) {
    }

    public record SavedJobResponse(
            UUID id,
            UUID jobId,
            String jobTitle,
            String companyName,
            String jobStatus,
            String applicationUrl,
            String notes,
            boolean alreadyApplied,
            Instant savedAt
    ) {
    }

    public record CreateApplicationRequest(
            @NotNull UUID jobId,
            UUID resumeId,
            UUID jobMatchId,
            @Size(max = 1000) String applicationUrl,
            @Size(max = 40) String applicationSource,
            @Size(max = 120) String referenceNumber,
            LocalDate followUpDate,
            @Size(max = 4000) String notes
    ) {
    }

    public record UpdateApplicationRequest(
            UUID resumeId,
            @Size(max = 120) String referenceNumber,
            LocalDate followUpDate,
            @Size(max = 4000) String notes,
            @Size(max = 500) String rejectionReason,
            @Size(max = 500) String withdrawalReason
    ) {
    }

    public record MarkAppliedRequest(
            UUID resumeId,
            Instant appliedAt,
            @Size(max = 120) String referenceNumber,
            @Size(max = 2000) String comment
    ) {
    }

    public record StatusUpdateRequest(
            @NotNull ApplicationStatus status,
            @Size(max = 2000) String comment,
            boolean correction,
            @Size(max = 500) String reason,
            UUID resumeId,
            Instant appliedAt,
            @Size(max = 120) String referenceNumber
    ) {
        public StatusUpdateRequest(ApplicationStatus status, String comment, boolean correction, String reason) {
            this(status, comment, correction, reason, null, null, null);
        }
    }

    public record ApplicationResponse(
            UUID id,
            UUID jobId,
            UUID jobMatchId,
            UUID resumeId,
            String applicationUrl,
            String applicationSource,
            ApplicationStatus status,
            Instant userApprovedAt,
            Instant appliedAt,
            LocalDate followUpDate,
            String referenceNumber,
            String rejectionReason,
            String withdrawalReason,
            String notes,
            String snapshotJobTitle,
            String snapshotCompanyName,
            String snapshotLocation,
            BigDecimal snapshotMatchScore,
            String snapshotMatchedSkills,
            String snapshotMissingSkills,
            String snapshotResumeName,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record ApplicationEventResponse(
            UUID id,
            UUID applicationId,
            ApplicationStatus fromStatus,
            ApplicationStatus toStatus,
            String actorType,
            UUID actorUserId,
            String comment,
            Instant occurredAt
    ) {
    }

    public record CreateInterviewRoundRequest(
            @NotNull @Min(1) Integer roundNumber,
            @NotNull InterviewRoundType roundType,
            @NotBlank @Size(max = 200) String title,
            InterviewMode mode,
            Instant scheduledAt,
            @Size(max = 64) String timezone,
            @Min(1) Integer durationMinutes,
            @Size(max = 1000) String meetingUrl,
            @Size(max = 255) String location,
            @Size(max = 150) String interviewerName,
            @Size(max = 4000) String preparationNotes
    ) {
    }

    public record UpdateInterviewRoundRequest(
            InterviewRoundStatus status,
            InterviewMode mode,
            Instant scheduledAt,
            @Size(max = 64) String timezone,
            @Min(1) Integer durationMinutes,
            @Size(max = 1000) String meetingUrl,
            @Size(max = 255) String location,
            @Size(max = 150) String interviewerName,
            @Size(max = 4000) String preparationNotes,
            @Size(max = 4000) String feedback,
            @Size(max = 30) String result,
            Instant completedAt
    ) {
    }

    public record InterviewRoundResponse(
            UUID id,
            UUID applicationId,
            String jobTitle,
            String companyName,
            Integer roundNumber,
            InterviewRoundType roundType,
            String title,
            InterviewRoundStatus status,
            InterviewMode mode,
            Instant scheduledAt,
            String timezone,
            Integer durationMinutes,
            String meetingUrl,
            String location,
            String interviewerName,
            String preparationNotes,
            String feedback,
            String result,
            Instant completedAt
    ) {
    }

    public record RecruiterRequest(
            @NotBlank @Size(max = 150) String name,
            @Size(max = 150) String designation,
            @Size(max = 150) String company,
            @Email @Size(max = 255) String email,
            @Size(max = 40) String phoneNumber,
            @Size(max = 500) String profileUrl,
            LocalDate lastContactedAt,
            LocalDate followUpDate,
            @Size(max = 4000) String notes
    ) {
    }

    public record RecruiterResponse(
            UUID id,
            UUID applicationId,
            String name,
            String designation,
            String company,
            String email,
            String phoneNumber,
            String profileUrl,
            LocalDate lastContactedAt,
            LocalDate followUpDate,
            String notes
    ) {
    }

    public record OfferRequest(
            LocalDate receivedDate,
            @Size(max = 200) String offeredDesignation,
            @Size(max = 40) String employmentType,
            @Size(max = 200) String workLocation,
            @Size(max = 20) String workMode,
            LocalDate joiningDate,
            LocalDate responseDeadline,
            @DecimalMin("0") BigDecimal annualCompensation,
            @DecimalMin("0") BigDecimal fixedCompensation,
            @DecimalMin("0") BigDecimal variableComp,
            @DecimalMin("0") BigDecimal internshipStipend,
            @Size(min = 3, max = 3) String currency,
            OfferDecision decision,
            LocalDate decisionDate,
            @Size(max = 4000) String notes
    ) {
    }

    public record OfferResponse(
            UUID id,
            UUID applicationId,
            LocalDate receivedDate,
            String offeredDesignation,
            String employmentType,
            String workLocation,
            String workMode,
            LocalDate joiningDate,
            LocalDate responseDeadline,
            BigDecimal annualCompensation,
            BigDecimal fixedCompensation,
            BigDecimal variableComp,
            BigDecimal internshipStipend,
            String currency,
            OfferDecision decision,
            LocalDate decisionDate,
            String notes
    ) {
    }

    public record ApplicationStatisticsResponse(
            long totalSavedJobs,
            long totalSubmitted,
            long underReview,
            long shortlisted,
            long assessmentsPending,
            long interviewsScheduled,
            long interviewsCompleted,
            long offersReceived,
            long offersAccepted,
            long offersDeclined,
            long rejections,
            long withdrawals,
            long upcomingInterviews,
            long upcomingFollowUps,
            long submittedToday,
            long submittedThisWeek,
            long submittedThisMonth,
            BigDecimal averageMatchScore,
            BigDecimal applicationToShortlistRate,
            BigDecimal applicationToInterviewRate,
            BigDecimal applicationToOfferRate,
            BigDecimal offerAcceptanceRate
    ) {
    }
}
