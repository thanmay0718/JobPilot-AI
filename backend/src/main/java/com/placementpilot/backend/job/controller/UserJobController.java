package com.placementpilot.backend.job.controller;

import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.common.response.PageResponseDto;
import com.placementpilot.backend.job.dto.JobCollectionDtos.EligibleJobResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.JobFilterOptionsResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.PublicJobDetailResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.PublicJobSummaryResponse;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.WorkMode;
import com.placementpilot.backend.job.service.JobQueryService;
import com.placementpilot.backend.user.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Authenticated job discovery endpoints for candidates.
 * Exposes only ACTIVE canonical jobs and never leaks raw payloads, credentials, or admin metadata.
 */
@RestController
@RequestMapping("/api/v1/jobs")
@Tag(name = "Jobs", description = "Browse and filter active canonical job openings")
@SecurityRequirement(name = "bearerAuth")
public class UserJobController {

    private final JobQueryService jobQueryService;

    public UserJobController(JobQueryService jobQueryService) {
        this.jobQueryService = jobQueryService;
    }

    @GetMapping
    @Operation(summary = "Search and filter active canonical job openings")
    public ResponseEntity<PageResponseDto<PublicJobSummaryResponse>> searchJobs(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID companyId,
            @RequestParam(required = false) List<UUID> companyIds,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) List<String> locations,
            @RequestParam(required = false) List<RoleCategory> roleCategories,
            @RequestParam(required = false) JobEmploymentType employmentType,
            @RequestParam(required = false) WorkMode workMode,
            @RequestParam(required = false) Instant postedAfter,
            @RequestParam(required = false, defaultValue = "false") boolean fresherOnly,
            @PageableDefault(size = 20, sort = "postedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(PageResponseDto.from(jobQueryService.searchPublicJobs(
                q, companyId, companyIds, location, locations, roleCategories,
                employmentType, workMode, postedAfter, fresherOnly, pageable)));
    }

    @GetMapping("/eligible")
    @Operation(summary = "Retrieve active jobs matching the authenticated candidate's saved preferences")
    public ResponseEntity<PageResponseDto<EligibleJobResponse>> getEligibleJobs(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(required = false) List<UUID> companyIds,
            @RequestParam(required = false) Instant postedAfter,
            @PageableDefault(size = 20, sort = "postedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(PageResponseDto.from(jobQueryService.findEligibleJobs(
                principal.getId(), companyIds, postedAfter, pageable)));
    }

    @GetMapping("/{jobId}")
    @Operation(summary = "Get active canonical job details by ID")
    public ResponseEntity<PublicJobDetailResponse> getJob(@PathVariable UUID jobId) {
        return ResponseEntity.ok(jobQueryService.getPublicJob(jobId));
    }

    @GetMapping("/filters")
    @Operation(summary = "Get available job filter options")
    public ResponseEntity<JobFilterOptionsResponse> getFilterOptions() {
        return ResponseEntity.ok(jobQueryService.getFilterOptions());
    }
}
