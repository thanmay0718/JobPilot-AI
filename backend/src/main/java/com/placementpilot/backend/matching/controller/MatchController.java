package com.placementpilot.backend.matching.controller;

import com.placementpilot.backend.common.response.PageResponseDto;
import com.placementpilot.backend.matching.dto.MatchDtos.JobMatchResponse;
import com.placementpilot.backend.matching.dto.MatchDtos.MatchJobRequest;
import com.placementpilot.backend.matching.service.JobMatchingService;
import com.placementpilot.backend.user.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Authenticated candidate endpoints for explainable resume-to-job matching.
 * User identity is derived strictly from the authenticated JWT principal.
 */
@RestController
@RequestMapping("/api/v1/matches")
@Tag(name = "Matching", description = "Explainable resume-to-job matching and skill-gap analysis")
@SecurityRequirement(name = "bearerAuth")
public class MatchController {

    private final JobMatchingService jobMatchingService;

    public MatchController(JobMatchingService jobMatchingService) {
        this.jobMatchingService = jobMatchingService;
    }

    @PostMapping("/jobs/{jobId}")
    @Operation(summary = "Compute and persist a versioned match snapshot for an active job")
    public ResponseEntity<JobMatchResponse> scoreJob(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID jobId,
            @RequestBody(required = false) MatchJobRequest request
    ) {
        UUID resumeId = request != null ? request.resumeId() : null;
        return ResponseEntity.ok(jobMatchingService.scoreJobForUser(principal.getId(), jobId, resumeId));
    }

    @GetMapping
    @Operation(summary = "List latest match results for the authenticated candidate")
    public ResponseEntity<PageResponseDto<JobMatchResponse>> listLatest(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(required = false) BigDecimal minScore,
            @RequestParam(required = false, defaultValue = "false") boolean qualifiedOnly,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(PageResponseDto.from(jobMatchingService.listLatestMatches(principal.getId(), minScore, qualifiedOnly, pageable)));
    }

    @GetMapping("/{matchId}")
    @Operation(summary = "Get a specific owned match snapshot and explanation")
    public ResponseEntity<JobMatchResponse> getById(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID matchId
    ) {
        return ResponseEntity.ok(jobMatchingService.getMatchById(principal.getId(), matchId));
    }

    @GetMapping("/jobs/{jobId}")
    @Operation(summary = "Get the latest match snapshot for an active job")
    public ResponseEntity<JobMatchResponse> getLatestForJob(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID jobId
    ) {
        return ResponseEntity.ok(jobMatchingService.getLatestMatchForJob(principal.getId(), jobId));
    }

    @GetMapping("/jobs/{jobId}/history")
    @Operation(summary = "Get historical match snapshots for a job owned by the authenticated candidate")
    public ResponseEntity<List<JobMatchResponse>> getHistoryForJob(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID jobId
    ) {
        return ResponseEntity.ok(jobMatchingService.getMatchHistoryForJob(principal.getId(), jobId));
    }
}
