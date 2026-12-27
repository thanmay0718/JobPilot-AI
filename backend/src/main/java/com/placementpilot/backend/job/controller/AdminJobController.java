package com.placementpilot.backend.job.controller;

import com.placementpilot.backend.job.collection.lifecycle.JobLifecycleService;
import com.placementpilot.backend.common.response.PageResponseDto;
import com.placementpilot.backend.job.dto.JobCollectionDtos.AdminJobResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.ExpireStaleResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.JobObservationResponse;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.entity.WorkMode;
import com.placementpilot.backend.job.service.JobQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Admin endpoints for inspecting canonical jobs, source observations, duplicate flags,
 * and controlling job lifecycle expiration.
 */
@RestController
@RequestMapping("/api/v1/admin/jobs")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Jobs", description = "Inspect canonical jobs, source observations, duplicates, and lifecycle")
@SecurityRequirement(name = "bearerAuth")
public class AdminJobController {

    private final JobQueryService jobQueryService;
    private final JobLifecycleService jobLifecycleService;

    public AdminJobController(
            JobQueryService jobQueryService,
            JobLifecycleService jobLifecycleService
    ) {
        this.jobQueryService = jobQueryService;
        this.jobLifecycleService = jobLifecycleService;
    }

    @GetMapping
    @Operation(summary = "Search and filter canonical jobs (admin view)")
    public ResponseEntity<PageResponseDto<AdminJobResponse>> listJobs(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID companyId,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) JobEmploymentType employmentType,
            @RequestParam(required = false) WorkMode workMode,
            @RequestParam(required = false) JobStatus status,
            @RequestParam(required = false) Instant postedAfter,
            @PageableDefault(size = 20, sort = "lastSeenAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(PageResponseDto.from(jobQueryService.searchAdminJobs(
                q, companyId, location, employmentType, workMode, status, postedAfter, pageable)));
    }

    @GetMapping("/{jobId}")
    @Operation(summary = "Get canonical job details by ID (admin view)")
    public ResponseEntity<AdminJobResponse> getJob(@PathVariable UUID jobId) {
        return ResponseEntity.ok(jobQueryService.getAdminJob(jobId));
    }

    @GetMapping("/{jobId}/observations")
    @Operation(summary = "List source observations linked to a canonical job")
    public ResponseEntity<List<JobObservationResponse>> getObservations(@PathVariable UUID jobId) {
        return ResponseEntity.ok(jobQueryService.getJobObservations(jobId));
    }

    @GetMapping("/duplicates")
    @Operation(summary = "List observations flagged as possible duplicates or requiring manual review")
    public ResponseEntity<PageResponseDto<JobObservationResponse>> listDuplicates(
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(PageResponseDto.from(jobQueryService.listFlaggedDuplicates(pageable)));
    }

    @PostMapping("/{jobId}/recheck")
    @Operation(summary = "Re-evaluate lifecycle expiration eligibility for a single job")
    public ResponseEntity<AdminJobResponse> recheckJob(@PathVariable UUID jobId) {
        Job updated = jobLifecycleService.recheckJob(jobId, Instant.now());
        return ResponseEntity.ok(jobQueryService.getAdminJob(updated.getId()));
    }

    @PostMapping("/expire-stale")
    @Operation(summary = "Run the controlled 72-hour stale-job expiration sweep")
    public ResponseEntity<ExpireStaleResponse> expireStaleJobs() {
        Instant now = Instant.now();
        int expired = jobLifecycleService.expireStaleJobs(now);
        return ResponseEntity.ok(new ExpireStaleResponse(expired, now));
    }
}
