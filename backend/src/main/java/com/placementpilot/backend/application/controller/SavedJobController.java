package com.placementpilot.backend.application.controller;

import com.placementpilot.backend.application.dto.ApplicationDtos.SaveJobRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.SavedJobResponse;
import com.placementpilot.backend.application.service.SavedJobService;
import com.placementpilot.backend.common.response.PageResponseDto;
import com.placementpilot.backend.user.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/saved-jobs")
@Tag(name = "Saved Jobs", description = "Bookmark jobs independently from application submission status")
@SecurityRequirement(name = "bearerAuth")
public class SavedJobController {

    private final SavedJobService savedJobService;

    public SavedJobController(SavedJobService savedJobService) {
        this.savedJobService = savedJobService;
    }

    @PostMapping
    @Operation(summary = "Save/bookmark a job (idempotent)")
    public ResponseEntity<SavedJobResponse> saveJob(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody SaveJobRequest request
    ) {
        return ResponseEntity.ok(savedJobService.saveJob(principal.getId(), request));
    }

    @GetMapping
    @Operation(summary = "List saved jobs for the authenticated candidate")
    public ResponseEntity<PageResponseDto<SavedJobResponse>> listSavedJobs(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(PageResponseDto.from(savedJobService.listSavedJobs(principal.getId(), pageable)));
    }

    @DeleteMapping("/{jobId}")
    @Operation(summary = "Remove a bookmark without deleting canonical job or application history")
    public ResponseEntity<Void> removeSavedJob(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID jobId
    ) {
        savedJobService.removeSavedJob(principal.getId(), jobId);
        return ResponseEntity.noContent().build();
    }
}
