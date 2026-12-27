package com.placementpilot.backend.job.controller;

import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.common.response.PageResponseDto;
import com.placementpilot.backend.job.collection.JobCollectionOrchestrator;
import com.placementpilot.backend.job.collection.JobCollectionRunService;
import com.placementpilot.backend.job.dto.JobCollectionDtos.CollectionRunResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.SourceCollectionStatusResponse;
import com.placementpilot.backend.job.entity.CollectionRunStatus;
import com.placementpilot.backend.job.entity.JobCollectionRun;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.repository.JobCollectionRunRepository;
import com.placementpilot.backend.job.repository.JobSourceRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Admin endpoints for triggering and monitoring job collection runs.
 * Manual collection endpoints enqueue work asynchronously and return immediately.
 */
@RestController
@RequestMapping("/api/v1/admin/discovery")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Discovery Collection", description = "Trigger and monitor job collection runs")
@SecurityRequirement(name = "bearerAuth")
public class AdminDiscoveryCollectionController {

    private final JobCollectionOrchestrator orchestrator;
    private final JobCollectionRunService runService;
    private final JobSourceRepository jobSourceRepository;
    private final JobCollectionRunRepository runRepository;

    public AdminDiscoveryCollectionController(
            JobCollectionOrchestrator orchestrator,
            JobCollectionRunService runService,
            JobSourceRepository jobSourceRepository,
            JobCollectionRunRepository runRepository
    ) {
        this.orchestrator = orchestrator;
        this.runService = runService;
        this.jobSourceRepository = jobSourceRepository;
        this.runRepository = runRepository;
    }

    @PostMapping("/sources/{sourceId}/collect")
    @Operation(summary = "Enqueue an asynchronous manual collection run for one job source")
    public ResponseEntity<CollectionRunResponse> collectSource(@PathVariable UUID sourceId) {
        JobCollectionRun run = orchestrator.triggerManualAsync(sourceId);
        return ResponseEntity.accepted().body(toRunResponse(run));
    }

    @PostMapping("/collect-all")
    @Operation(summary = "Enqueue asynchronous manual collection runs for all eligible active sources")
    public ResponseEntity<List<CollectionRunResponse>> collectAll() {
        List<CollectionRunResponse> runs = orchestrator.triggerAllManualAsync().stream()
                .map(AdminDiscoveryCollectionController::toRunResponse)
                .toList();
        return ResponseEntity.accepted().body(runs);
    }

    @GetMapping("/runs")
    @Transactional(readOnly = true)
    @Operation(summary = "List job collection runs with optional source and status filters")
    public ResponseEntity<PageResponseDto<CollectionRunResponse>> listRuns(
            @RequestParam(required = false) UUID sourceId,
            @RequestParam(required = false) CollectionRunStatus status,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        Page<CollectionRunResponse> page = runService.listRuns(sourceId, status, pageable)
                .map(AdminDiscoveryCollectionController::toRunResponse);
        return ResponseEntity.ok(PageResponseDto.from(page));
    }

    @GetMapping("/runs/{runId}")
    @Transactional(readOnly = true)
    @Operation(summary = "Get details of a specific job collection run")
    public ResponseEntity<CollectionRunResponse> getRun(@PathVariable UUID runId) {
        return ResponseEntity.ok(toRunResponse(runService.getRun(runId)));
    }

    @GetMapping("/sources/{sourceId}/status")
    @Transactional(readOnly = true)
    @Operation(summary = "Get operational health and latest collection run status for a source")
    public ResponseEntity<SourceCollectionStatusResponse> getSourceStatus(@PathVariable UUID sourceId) {
        JobSource source = jobSourceRepository.findById(sourceId)
                .orElseThrow(() -> new ResourceNotFoundException("JobSource not found: " + sourceId));
        CollectionRunResponse latestRun = runRepository.findTopByJobSourceIdOrderByStartedAtDesc(sourceId)
                .map(AdminDiscoveryCollectionController::toRunResponse)
                .orElse(null);
        return ResponseEntity.ok(new SourceCollectionStatusResponse(
                source.getId(),
                source.getSourceCode(),
                source.getSourceName(),
                source.getAtsPlatform(),
                source.isActive(),
                source.getHealthStatus(),
                orchestrator.isSourceRunning(sourceId),
                source.getLastAttemptedAt(),
                source.getLastSuccessAt(),
                source.getLastFailureAt(),
                source.getConsecutiveFailureCount(),
                source.getLastHttpStatus(),
                source.getLastError(),
                latestRun
        ));
    }

    private static CollectionRunResponse toRunResponse(JobCollectionRun run) {
        JobSource source = run.getJobSource();
        return new CollectionRunResponse(
                run.getId(),
                source.getId(),
                source.getSourceCode(),
                source.getAtsPlatform(),
                run.getTriggerType(),
                run.getStatus(),
                run.getStartedAt(),
                run.getFinishedAt(),
                run.getRecordsCollected(),
                run.getRecordsCreated(),
                run.getRecordsUpdated(),
                run.getRecordsFailed(),
                run.getDuplicatesFlagged(),
                run.getNewJobs(),
                run.getRepostedJobs(),
                run.getRecordsMarkedInactive(),
                run.getErrorCategory(),
                run.getErrorSummary()
        );
    }
}
