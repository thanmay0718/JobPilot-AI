package com.placementpilot.backend.skill.controller;

import com.placementpilot.backend.skill.dto.JobPreferencesRequest;
import com.placementpilot.backend.skill.dto.JobPreferencesResponse;
import com.placementpilot.backend.skill.service.JobPreferenceService;
import com.placementpilot.backend.user.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for managing the authenticated candidate's job preferences.
 */
@RestController
@RequestMapping("/api/v1/profile/preferences")
@Tag(name = "Job Preferences", description = "Manage candidate job preferences, preferred roles, and locations")
@SecurityRequirement(name = "bearerAuth")
public class JobPreferenceController {

    private final JobPreferenceService jobPreferenceService;

    public JobPreferenceController(JobPreferenceService jobPreferenceService) {
        this.jobPreferenceService = jobPreferenceService;
    }

    @GetMapping
    @Operation(summary = "Get job preferences for the authenticated candidate")
    public ResponseEntity<JobPreferencesResponse> getPreferences(@AuthenticationPrincipal CustomUserDetails principal) {
        return ResponseEntity.ok(jobPreferenceService.getPreferences(principal.getId()));
    }

    @PutMapping
    @Operation(summary = "Update job preferences, preferred roles, and preferred locations")
    public ResponseEntity<JobPreferencesResponse> updatePreferences(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody JobPreferencesRequest request
    ) {
        return ResponseEntity.ok(jobPreferenceService.updatePreferences(principal.getId(), request));
    }
}
