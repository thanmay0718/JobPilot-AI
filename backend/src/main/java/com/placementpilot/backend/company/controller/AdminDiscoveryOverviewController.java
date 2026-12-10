package com.placementpilot.backend.company.controller;

import com.placementpilot.backend.company.dto.DiscoveryOverviewResponse;
import com.placementpilot.backend.company.service.CompanyRegistryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin overview endpoint reporting company registry and source health metrics.
 */
@RestController
@RequestMapping("/api/v1/admin/discovery")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Discovery Overview", description = "Registry coverage and source health metrics")
@SecurityRequirement(name = "bearerAuth")
public class AdminDiscoveryOverviewController {

    private final CompanyRegistryService companyRegistryService;

    public AdminDiscoveryOverviewController(CompanyRegistryService companyRegistryService) {
        this.companyRegistryService = companyRegistryService;
    }

    @GetMapping("/overview")
    @Operation(summary = "Get aggregated discovery registry and source health metrics")
    public ResponseEntity<DiscoveryOverviewResponse> getOverview() {
        return ResponseEntity.ok(companyRegistryService.getOverview());
    }
}
