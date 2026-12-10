package com.placementpilot.backend.skill.controller;

import com.placementpilot.backend.skill.dto.UserSkillRequest;
import com.placementpilot.backend.skill.dto.UserSkillResponse;
import com.placementpilot.backend.skill.service.UserSkillService;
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
 * REST endpoints for managing the authenticated candidate's skills.
 */
@RestController
@RequestMapping("/api/v1/profile/skills")
@Tag(name = "Skills", description = "Manage candidate skills and proficiency levels")
@SecurityRequirement(name = "bearerAuth")
public class UserSkillController {

    private final UserSkillService userSkillService;

    public UserSkillController(UserSkillService userSkillService) {
        this.userSkillService = userSkillService;
    }

    @GetMapping
    @Operation(summary = "List skills for the authenticated candidate")
    public ResponseEntity<List<UserSkillResponse>> list(@AuthenticationPrincipal CustomUserDetails principal) {
        return ResponseEntity.ok(userSkillService.list(principal.getId()));
    }

    @PostMapping
    @Operation(summary = "Add a skill to the candidate profile")
    public ResponseEntity<UserSkillResponse> add(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody UserSkillRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(userSkillService.add(principal.getId(), request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an owned candidate skill association")
    public ResponseEntity<UserSkillResponse> update(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id,
            @Valid @RequestBody UserSkillRequest request
    ) {
        return ResponseEntity.ok(userSkillService.update(principal.getId(), id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Remove an owned skill from the candidate profile")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        userSkillService.delete(principal.getId(), id);
        return ResponseEntity.noContent().build();
    }
}
