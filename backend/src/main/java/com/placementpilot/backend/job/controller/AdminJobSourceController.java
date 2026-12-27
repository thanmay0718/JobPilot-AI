package com.placementpilot.backend.job.controller;

import com.placementpilot.backend.company.dto.CompanySourceDtos.StatusToggleRequest;
import com.placementpilot.backend.common.response.PageResponseDto;
import com.placementpilot.backend.company.entity.SourceHealthStatus;
import com.placementpilot.backend.job.dto.JobSourceDtos.JobSourceHealthSummary;
import com.placementpilot.backend.job.dto.JobSourceDtos.JobSourceRequest;
import com.placementpilot.backend.job.dto.JobSourceDtos.JobSourceResponse;
import com.placementpilot.backend.job.dto.JobSourceDtos.ProvisionJobSourcesResponse;
import com.placementpilot.backend.job.service.JobSourceRegistryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Admin endpoints for managing job discovery source adapters and inspecting source health.
 */
@RestController
@RequestMapping("/api/v1/admin/job-sources")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Job Sources", description = "Manage job discovery sources and inspect operational health")
@SecurityRequirement(name = "bearerAuth")
public class AdminJobSourceController {

    private final JobSourceRegistryService jobSourceRegistryService;

    public AdminJobSourceController(JobSourceRegistryService jobSourceRegistryService) {
        this.jobSourceRegistryService = jobSourceRegistryService;
    }

    @GetMapping
    @Operation(summary = "List registered job sources with pagination and filtering")
    public ResponseEntity<PageResponseDto<JobSourceResponse>> list(
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) SourceHealthStatus healthStatus,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(PageResponseDto.from(jobSourceRegistryService.list(active, healthStatus, pageable)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a job source by ID")
    public ResponseEntity<JobSourceResponse> get(@PathVariable UUID id) {
        return ResponseEntity.ok(jobSourceRegistryService.get(id));
    }

    @PostMapping
    @Operation(summary = "Register a new job source")
    public ResponseEntity<JobSourceResponse> create(@Valid @RequestBody JobSourceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(jobSourceRegistryService.create(request));
    }

    @PostMapping("/provision-verified")
    @Operation(summary = "Idempotently provision JobSource records for verified active CompanySources")
    public ResponseEntity<ProvisionJobSourcesResponse> provisionVerified() {
        return ResponseEntity.ok(jobSourceRegistryService.provisionVerifiedSources());
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Enable or disable a job source")
    public ResponseEntity<JobSourceResponse> updateStatus(
            @PathVariable UUID id,
            @RequestBody StatusToggleRequest request
    ) {
        return ResponseEntity.ok(jobSourceRegistryService.updateStatus(id, request.active()));
    }

    @GetMapping("/health")
    @Operation(summary = "Get health summary for all registered job sources")
    public ResponseEntity<List<JobSourceHealthSummary>> getHealthSummary() {
        return ResponseEntity.ok(jobSourceRegistryService.getHealthSummary());
    }
}
