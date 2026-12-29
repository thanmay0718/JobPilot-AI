package com.placementpilot.backend.company.controller;

import com.placementpilot.backend.company.dto.CandidateCompanyDtos.CompanyDetailResponse;
import com.placementpilot.backend.company.dto.CandidateCompanyDtos.CompanyDirectoryResponse;
import com.placementpilot.backend.company.dto.CandidateCompanyDtos.CompanyFilterOptionsResponse;
import com.placementpilot.backend.company.dto.CandidateCompanyDtos.CompanyHistoryResponse;
import com.placementpilot.backend.company.dto.CandidateCompanyDtos.CompanyInsightsResponse;
import com.placementpilot.backend.company.service.CandidateCompanyService;
import com.placementpilot.backend.user.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Authenticated, read-only candidate endpoints for Company Intelligence.
 * Returns only active, VERIFIED companies and strictly user-scoped matching/history data.
 */
@RestController
@RequestMapping("/api/v1/companies")
@Tag(name = "Companies", description = "Candidate-safe company directory, profiles, skill intelligence, and personal history")
@SecurityRequirement(name = "bearerAuth")
public class CandidateCompanyController {

    private final CandidateCompanyService companyService;

    public CandidateCompanyController(CandidateCompanyService companyService) {
        this.companyService = companyService;
    }

    @GetMapping
    @Operation(summary = "Search and filter active, verified companies with personalized job/match summaries")
    public ResponseEntity<CompanyDirectoryResponse> list(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String industry,
            @RequestParam(required = false) String sizeCategory,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String workMode,
            @RequestParam(required = false) String employmentType,
            @RequestParam(defaultValue = "false") boolean fresherOnly,
            @RequestParam(defaultValue = "false") boolean hasOpenings,
            @RequestParam(defaultValue = "false") boolean hasQualifiedMatches,
            @RequestParam(defaultValue = "false") boolean previouslyApplied,
            @RequestParam(defaultValue = "false") boolean hasSavedJobs,
            @RequestParam(required = false) BigDecimal minMatchScore,
            @RequestParam(defaultValue = "relevant") String sortBy,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size
    ) {
        return ResponseEntity.ok(companyService.listCompanies(
                principal.getId(), q, industry, sizeCategory, location, role, workMode, employmentType,
                fresherOnly, hasOpenings, hasQualifiedMatches, previouslyApplied, hasSavedJobs,
                minMatchScore, sortBy, page, size
        ));
    }

    @GetMapping("/filters")
    @Operation(summary = "Filter dropdown options for verified companies")
    public ResponseEntity<CompanyFilterOptionsResponse> filters() {
        return ResponseEntity.ok(companyService.getFilterOptions());
    }

    @GetMapping("/{companyId}")
    @Operation(summary = "Retrieve candidate-safe profile details for an active, verified company")
    public ResponseEntity<CompanyDetailResponse> detail(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID companyId
    ) {
        return ResponseEntity.ok(companyService.getCompanyDetail(principal.getId(), companyId));
    }

    @GetMapping("/{companyId}/insights")
    @Operation(summary = "Company-specific skill demand and match intelligence from non-stale active matches")
    public ResponseEntity<CompanyInsightsResponse> insights(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID companyId
    ) {
        return ResponseEntity.ok(companyService.getCompanyInsights(principal.getId(), companyId));
    }

    @GetMapping("/{companyId}/history")
    @Operation(summary = "Authenticated candidate's personal application history for this company")
    public ResponseEntity<CompanyHistoryResponse> history(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID companyId
    ) {
        return ResponseEntity.ok(companyService.getCompanyHistory(principal.getId(), companyId));
    }
}
