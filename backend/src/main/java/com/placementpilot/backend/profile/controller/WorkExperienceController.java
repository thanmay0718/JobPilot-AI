package com.placementpilot.backend.profile.controller;

import com.placementpilot.backend.profile.dto.WorkExperienceRequest;
import com.placementpilot.backend.profile.dto.WorkExperienceResponse;
import com.placementpilot.backend.profile.service.WorkExperienceService;
import com.placementpilot.backend.user.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * REST endpoints for managing the authenticated candidate's work and internship experience.
 */
@RestController
@RequestMapping("/api/v1/profile/experience")
@Tag(name = "Work Experience", description = "Manage candidate work and internship experience entries")
@SecurityRequirement(name = "bearerAuth")
public class WorkExperienceController {

    private final WorkExperienceService workExperienceService;

    public WorkExperienceController(WorkExperienceService workExperienceService) {
        this.workExperienceService = workExperienceService;
    }

    @GetMapping
    @Operation(summary = "List work experience entries for the authenticated candidate")
    public ResponseEntity<List<WorkExperienceResponse>> list(@AuthenticationPrincipal CustomUserDetails principal) {
        return ResponseEntity.ok(workExperienceService.list(principal.getId()));
    }

    @PostMapping
    @Operation(summary = "Add a work experience entry")
    public ResponseEntity<WorkExperienceResponse> create(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody WorkExperienceRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(workExperienceService.create(principal.getId(), request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an owned work experience entry")
    public ResponseEntity<WorkExperienceResponse> update(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id,
            @Valid @RequestBody WorkExperienceRequest request
    ) {
        return ResponseEntity.ok(workExperienceService.update(principal.getId(), id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an owned work experience entry")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        workExperienceService.delete(principal.getId(), id);
        return ResponseEntity.noContent().build();
    }
}
