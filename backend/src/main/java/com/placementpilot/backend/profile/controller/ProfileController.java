package com.placementpilot.backend.profile.controller;

import com.placementpilot.backend.profile.dto.FullProfileResponse;
import com.placementpilot.backend.profile.dto.ProfileUpdateRequest;
import com.placementpilot.backend.profile.service.ProfileService;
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
 * REST endpoints for retrieving and updating the authenticated candidate's profile.
 */
@RestController
@RequestMapping("/api/v1/profile")
@Tag(name = "Candidate Profile", description = "Retrieve and update candidate personal and academic profile")
@SecurityRequirement(name = "bearerAuth")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    @Operation(summary = "Get the authenticated candidate's full profile")
    public ResponseEntity<FullProfileResponse> getProfile(@AuthenticationPrincipal CustomUserDetails principal) {
        return ResponseEntity.ok(profileService.getFullProfile(principal.getId()));
    }

    @PutMapping
    @Operation(summary = "Update the authenticated candidate's personal and academic profile")
    public ResponseEntity<FullProfileResponse> updateProfile(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody ProfileUpdateRequest request
    ) {
        return ResponseEntity.ok(profileService.updateProfile(principal.getId(), request));
    }
}
