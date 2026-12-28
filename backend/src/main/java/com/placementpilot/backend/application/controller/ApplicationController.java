package com.placementpilot.backend.application.controller;

import com.placementpilot.backend.application.dto.ApplicationDtos.ApplicationEventResponse;
import com.placementpilot.backend.application.dto.ApplicationDtos.ApplicationResponse;
import com.placementpilot.backend.application.dto.ApplicationDtos.ApplicationStatisticsResponse;
import com.placementpilot.backend.application.dto.ApplicationDtos.CreateApplicationRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.CreateInterviewRoundRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.InterviewRoundResponse;
import com.placementpilot.backend.application.dto.ApplicationDtos.MarkAppliedRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.OfferRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.OfferResponse;
import com.placementpilot.backend.application.dto.ApplicationDtos.RecruiterRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.RecruiterResponse;
import com.placementpilot.backend.application.dto.ApplicationDtos.StatusUpdateRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.UpdateApplicationRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.UpdateInterviewRoundRequest;
import com.placementpilot.backend.application.service.ApplicationStatisticsService;
import com.placementpilot.backend.application.service.ApplicationTrackingService;
import com.placementpilot.backend.common.model.ApplicationStatus;
import com.placementpilot.backend.common.response.PageResponseDto;
import com.placementpilot.backend.user.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/applications")
@Tag(name = "Applications", description = "Human-in-the-loop application tracking, history, interviews, offers, and analytics")
@SecurityRequirement(name = "bearerAuth")
public class ApplicationController {

    private final ApplicationTrackingService trackingService;
    private final ApplicationStatisticsService statisticsService;

    public ApplicationController(
            ApplicationTrackingService trackingService,
            ApplicationStatisticsService statisticsService
    ) {
        this.trackingService = trackingService;
        this.statisticsService = statisticsService;
    }

    @PostMapping
    @Operation(summary = "Create a tracked application record (never submits externally)")
    public ResponseEntity<ApplicationResponse> create(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody CreateApplicationRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(trackingService.createApplication(principal.getId(), request));
    }

    @GetMapping
    @Operation(summary = "List, search, filter, and sort applications owned by the authenticated candidate")
    public ResponseEntity<PageResponseDto<ApplicationResponse>> list(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) ApplicationStatus status,
            @RequestParam(required = false) String company,
            @RequestParam(required = false) String jobTitle,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) java.time.Instant appliedFrom,
            @RequestParam(required = false) java.time.Instant appliedTo,
            @RequestParam(required = false) java.math.BigDecimal minMatchScore,
            @RequestParam(required = false) java.math.BigDecimal maxMatchScore,
            @RequestParam(required = false) UUID resumeId,
            @RequestParam(required = false) com.placementpilot.backend.job.entity.JobEmploymentType employmentType,
            @RequestParam(required = false) com.placementpilot.backend.job.entity.WorkMode workMode,
            @RequestParam(required = false) Boolean hasUpcomingInterviews,
            @RequestParam(required = false) Boolean hasPendingFollowUp,
            @PageableDefault(size = 20, sort = "updatedAt", direction = org.springframework.data.domain.Sort.Direction.DESC) Pageable pageable
    ) {
        ApplicationTrackingService.ApplicationFilterCriteria criteria =
                new ApplicationTrackingService.ApplicationFilterCriteria(
                        status, company, jobTitle, location, appliedFrom, appliedTo,
                        minMatchScore, maxMatchScore, resumeId, employmentType, workMode,
                        hasUpcomingInterviews, hasPendingFollowUp, q);
        return ResponseEntity.ok(PageResponseDto.from(trackingService.listApplications(principal.getId(), criteria, pageable)));
    }

    @GetMapping("/statistics")
    @Operation(summary = "Get user-scoped application analytics and historical conversion rates")
    public ResponseEntity<ApplicationStatisticsResponse> statistics(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(statisticsService.getStatistics(principal.getId()));
    }

    @GetMapping("/upcoming-interviews")
    @Operation(summary = "List upcoming scheduled/rescheduled interview rounds")
    public ResponseEntity<List<InterviewRoundResponse>> upcomingInterviews(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(trackingService.listUpcomingInterviews(principal.getId()));
    }

    @GetMapping("/interviews")
    @Operation(summary = "List all interview and assessment rounds owned by the authenticated candidate")
    public ResponseEntity<List<InterviewRoundResponse>> allInterviews(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(trackingService.listAllInterviews(principal.getId()));
    }

    @GetMapping("/recruiters")
    @Operation(summary = "List all recruiter contacts owned by the authenticated candidate")
    public ResponseEntity<List<RecruiterResponse>> allRecruiters(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(trackingService.listAllRecruiters(principal.getId()));
    }

    @GetMapping("/offers")
    @Operation(summary = "List all recorded offers owned by the authenticated candidate")
    public ResponseEntity<List<OfferResponse>> allOffers(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(trackingService.listAllOffers(principal.getId()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApplicationResponse> getById(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(trackingService.getApplication(principal.getId(), id));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Update metadata/notes/resume reference without bypassing lifecycle transitions")
    public ResponseEntity<ApplicationResponse> updateMetadata(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateApplicationRequest request
    ) {
        return ResponseEntity.ok(trackingService.updateMetadata(principal.getId(), id, request));
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<ApplicationResponse> approve(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(trackingService.approve(principal.getId(), id));
    }

    @PostMapping("/{id}/skip")
    public ResponseEntity<ApplicationResponse> skip(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(trackingService.skip(principal.getId(), id));
    }

    @PostMapping("/{id}/mark-applied")
    @Operation(summary = "Explicitly record that the candidate submitted the application externally")
    public ResponseEntity<ApplicationResponse> markApplied(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) MarkAppliedRequest request
    ) {
        return ResponseEntity.ok(trackingService.markApplied(principal.getId(), id, request));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<ApplicationResponse> updateStatus(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id,
            @Valid @RequestBody StatusUpdateRequest request
    ) {
        return ResponseEntity.ok(trackingService.transitionStatus(principal.getId(), id, request));
    }

    @GetMapping("/{id}/history")
    public ResponseEntity<List<ApplicationEventResponse>> history(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(trackingService.getHistory(principal.getId(), id));
    }

    @PostMapping("/{id}/interviews")
    public ResponseEntity<InterviewRoundResponse> addInterview(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id,
            @Valid @RequestBody CreateInterviewRoundRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(trackingService.addInterviewRound(principal.getId(), id, request));
    }

    @GetMapping("/{id}/interviews")
    public ResponseEntity<List<InterviewRoundResponse>> listInterviews(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(trackingService.listInterviewRounds(principal.getId(), id));
    }

    @PatchMapping("/{id}/interviews/{roundId}")
    public ResponseEntity<InterviewRoundResponse> updateInterview(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id,
            @PathVariable UUID roundId,
            @Valid @RequestBody UpdateInterviewRoundRequest request
    ) {
        return ResponseEntity.ok(trackingService.updateInterviewRound(principal.getId(), id, roundId, request));
    }

    @PutMapping("/{id}/recruiter")
    public ResponseEntity<RecruiterResponse> upsertRecruiter(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id,
            @Valid @RequestBody RecruiterRequest request
    ) {
        return ResponseEntity.ok(trackingService.upsertRecruiter(principal.getId(), id, request));
    }

    @GetMapping("/{id}/recruiter")
    public ResponseEntity<RecruiterResponse> getRecruiter(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(trackingService.getRecruiter(principal.getId(), id));
    }

    @PutMapping("/{id}/offer")
    public ResponseEntity<OfferResponse> upsertOffer(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id,
            @Valid @RequestBody OfferRequest request
    ) {
        return ResponseEntity.ok(trackingService.upsertOffer(principal.getId(), id, request));
    }

    @GetMapping("/{id}/offer")
    public ResponseEntity<OfferResponse> getOffer(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(trackingService.getOffer(principal.getId(), id));
    }
}
