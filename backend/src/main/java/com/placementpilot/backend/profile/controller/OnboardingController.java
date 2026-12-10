package com.placementpilot.backend.profile.controller;

import com.placementpilot.backend.profile.dto.OnboardingStatusResponse;
import com.placementpilot.backend.profile.service.ProfileCompletionService;
import com.placementpilot.backend.user.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for checking onboarding progress and marking onboarding as complete.
 */
@RestController
@RequestMapping("/api/v1/onboarding")
@Tag(name = "Onboarding", description = "Inspect profile completion status and complete candidate onboarding")
@SecurityRequirement(name = "bearerAuth")
public class OnboardingController {

    private final ProfileCompletionService profileCompletionService;

    public OnboardingController(ProfileCompletionService profileCompletionService) {
        this.profileCompletionService = profileCompletionService;
    }

    @GetMapping("/status")
    @Operation(summary = "Get the authenticated candidate's onboarding status and completion breakdown")
    public ResponseEntity<OnboardingStatusResponse> getStatus(@AuthenticationPrincipal CustomUserDetails principal) {
        return ResponseEntity.ok(profileCompletionService.getStatus(principal.getId()));
    }

    @PutMapping("/complete")
    @Operation(summary = "Validate required profile sections and mark onboarding as complete")
    public ResponseEntity<OnboardingStatusResponse> complete(@AuthenticationPrincipal CustomUserDetails principal) {
        return ResponseEntity.ok(profileCompletionService.completeOnboarding(principal.getId()));
    }
}
