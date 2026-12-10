package com.placementpilot.backend.company.controller;

import com.placementpilot.backend.company.dto.CompanySourceDtos.CompanySourceRequest;
import com.placementpilot.backend.company.dto.CompanySourceDtos.CompanySourceResponse;
import com.placementpilot.backend.company.dto.CompanySourceDtos.StatusToggleRequest;
import com.placementpilot.backend.company.service.CompanyRegistryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Admin endpoints for managing individual company sources and triggering verification.
 */
@RestController
@RequestMapping("/api/v1/admin/company-sources")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Company Sources", description = "Update, toggle, and verify company career sources")
@SecurityRequirement(name = "bearerAuth")
public class AdminCompanySourceController {

    private final CompanyRegistryService companyRegistryService;

    public AdminCompanySourceController(CompanyRegistryService companyRegistryService) {
        this.companyRegistryService = companyRegistryService;
    }

    @PutMapping("/{sourceId}")
    @Operation(summary = "Update a company source")
    public ResponseEntity<CompanySourceResponse> updateSource(
            @PathVariable UUID sourceId,
            @Valid @RequestBody CompanySourceRequest request
    ) {
        return ResponseEntity.ok(companyRegistryService.updateCompanySource(sourceId, request));
    }

    @PatchMapping("/{sourceId}/status")
    @Operation(summary = "Enable or disable a company source")
    public ResponseEntity<CompanySourceResponse> updateStatus(
            @PathVariable UUID sourceId,
            @RequestBody StatusToggleRequest request
    ) {
        return ResponseEntity.ok(companyRegistryService.updateCompanySourceStatus(sourceId, request.active()));
    }

    @PostMapping("/{sourceId}/verify")
    @Operation(summary = "Safely verify a company source URL and update health metrics")
    public ResponseEntity<CompanySourceResponse> verifySource(@PathVariable UUID sourceId) {
        return ResponseEntity.ok(companyRegistryService.verifyCompanySource(sourceId));
    }
}
