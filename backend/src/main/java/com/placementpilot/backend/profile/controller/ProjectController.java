package com.placementpilot.backend.profile.controller;

import com.placementpilot.backend.profile.dto.ProjectRequest;
import com.placementpilot.backend.profile.dto.ProjectResponse;
import com.placementpilot.backend.profile.service.ProjectService;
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
 * REST endpoints for managing the authenticated candidate's portfolio projects.
 */
@RestController
@RequestMapping("/api/v1/profile/projects")
@Tag(name = "Projects", description = "Manage candidate portfolio project entries")
@SecurityRequirement(name = "bearerAuth")
public class ProjectController {

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @GetMapping
    @Operation(summary = "List projects for the authenticated candidate")
    public ResponseEntity<List<ProjectResponse>> list(@AuthenticationPrincipal CustomUserDetails principal) {
        return ResponseEntity.ok(projectService.list(principal.getId()));
    }

    @PostMapping
    @Operation(summary = "Add a project entry")
    public ResponseEntity<ProjectResponse> create(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody ProjectRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(projectService.create(principal.getId(), request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an owned project entry")
    public ResponseEntity<ProjectResponse> update(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id,
            @Valid @RequestBody ProjectRequest request
    ) {
        return ResponseEntity.ok(projectService.update(principal.getId(), id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an owned project entry")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        projectService.delete(principal.getId(), id);
        return ResponseEntity.noContent().build();
    }
}
