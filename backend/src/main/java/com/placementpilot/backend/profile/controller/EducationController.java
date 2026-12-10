package com.placementpilot.backend.profile.controller;

import com.placementpilot.backend.profile.dto.EducationRequest;
import com.placementpilot.backend.profile.dto.EducationResponse;
import com.placementpilot.backend.profile.service.EducationService;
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
 * REST endpoints for managing the authenticated candidate's education history.
 */
@RestController
@RequestMapping("/api/v1/profile/education")
@Tag(name = "Education", description = "Manage candidate education entries")
@SecurityRequirement(name = "bearerAuth")
public class EducationController {

    private final EducationService educationService;

    public EducationController(EducationService educationService) {
        this.educationService = educationService;
    }

    @GetMapping
    @Operation(summary = "List education entries for the authenticated candidate")
    public ResponseEntity<List<EducationResponse>> list(@AuthenticationPrincipal CustomUserDetails principal) {
        return ResponseEntity.ok(educationService.list(principal.getId()));
    }

    @PostMapping
    @Operation(summary = "Add an education entry")
    public ResponseEntity<EducationResponse> create(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody EducationRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(educationService.create(principal.getId(), request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an owned education entry")
    public ResponseEntity<EducationResponse> update(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id,
            @Valid @RequestBody EducationRequest request
    ) {
        return ResponseEntity.ok(educationService.update(principal.getId(), id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an owned education entry")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        educationService.delete(principal.getId(), id);
        return ResponseEntity.noContent().build();
    }
}
