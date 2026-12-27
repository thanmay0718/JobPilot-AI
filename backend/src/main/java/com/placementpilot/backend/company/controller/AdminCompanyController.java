package com.placementpilot.backend.company.controller;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.company.dto.CompanyImportSummaryResponse;
import com.placementpilot.backend.common.response.PageResponseDto;
import com.placementpilot.backend.company.dto.CompanyRequest;
import com.placementpilot.backend.company.dto.CompanyResponse;
import com.placementpilot.backend.company.dto.CompanySourceDtos.CompanySourceRequest;
import com.placementpilot.backend.company.dto.CompanySourceDtos.CompanySourceResponse;
import com.placementpilot.backend.company.dto.CompanySourceDtos.StatusToggleRequest;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.company.service.CompanyRegistryService;
import com.placementpilot.backend.company.service.CompanySeedImporterService;
import com.placementpilot.backend.discovery.ats.AtsDetectionResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;

/**
 * Admin endpoints for managing the company registry, CSV seed imports, and ATS detection.
 */
@RestController
@RequestMapping("/api/v1/admin/companies")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Companies", description = "Manage registered companies, seed imports, sources, and ATS detection")
@SecurityRequirement(name = "bearerAuth")
public class AdminCompanyController {

    private final CompanyRegistryService companyRegistryService;
    private final CompanySeedImporterService seedImporterService;

    public AdminCompanyController(
            CompanyRegistryService companyRegistryService,
            CompanySeedImporterService seedImporterService
    ) {
        this.companyRegistryService = companyRegistryService;
        this.seedImporterService = seedImporterService;
    }

    @GetMapping
    @Operation(summary = "List registered companies with pagination and filtering")
    public ResponseEntity<PageResponseDto<CompanyResponse>> listCompanies(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) CompanyVerificationStatus verificationStatus,
            @RequestParam(required = false) CompanyIndustry industry,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(PageResponseDto.from(
                companyRegistryService.listCompanies(search, active, verificationStatus, industry, pageable)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a registered company by ID")
    public ResponseEntity<CompanyResponse> getCompany(@PathVariable UUID id) {
        return ResponseEntity.ok(companyRegistryService.getCompany(id));
    }

    @PostMapping
    @Operation(summary = "Register a new company")
    public ResponseEntity<CompanyResponse> createCompany(@Valid @RequestBody CompanyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(companyRegistryService.createCompany(request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a registered company")
    public ResponseEntity<CompanyResponse> updateCompany(
            @PathVariable UUID id,
            @Valid @RequestBody CompanyRequest request
    ) {
        return ResponseEntity.ok(companyRegistryService.updateCompany(id, request));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Activate or deactivate a company")
    public ResponseEntity<CompanyResponse> updateCompanyStatus(
            @PathVariable UUID id,
            @RequestBody StatusToggleRequest request
    ) {
        return ResponseEntity.ok(companyRegistryService.updateCompanyStatus(id, request.active()));
    }

    @PostMapping(value = "/import/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Dry-run preview of a company seed CSV import")
    public ResponseEntity<CompanyImportSummaryResponse> previewImport(@RequestPart("file") MultipartFile file) {
        return ResponseEntity.ok(runImport(file, true));
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Execute an idempotent company seed CSV import")
    public ResponseEntity<CompanyImportSummaryResponse> executeImport(@RequestPart("file") MultipartFile file) {
        return ResponseEntity.ok(runImport(file, false));
    }

    @GetMapping("/{id}/sources")
    @Operation(summary = "List career sources for a company")
    public ResponseEntity<List<CompanySourceResponse>> listSources(@PathVariable UUID id) {
        return ResponseEntity.ok(companyRegistryService.listCompanySources(id));
    }

    @PostMapping("/{id}/sources")
    @Operation(summary = "Add a career source to a company")
    public ResponseEntity<CompanySourceResponse> addSource(
            @PathVariable UUID id,
            @Valid @RequestBody CompanySourceRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(companyRegistryService.addCompanySource(id, request));
    }

    @PostMapping("/{id}/detect-ats")
    @Operation(summary = "Run safe ATS detection on a company's careers URL")
    public ResponseEntity<AtsDetectionResult> detectAts(@PathVariable UUID id) {
        return ResponseEntity.ok(companyRegistryService.detectAtsForCompany(id));
    }

    @GetMapping("/{id}/ats-detection")
    @Operation(summary = "Get ATS detection results and sources for a company")
    public ResponseEntity<List<CompanySourceResponse>> getAtsDetection(@PathVariable UUID id) {
        return ResponseEntity.ok(companyRegistryService.getAtsDetection(id));
    }

    private CompanyImportSummaryResponse runImport(MultipartFile file, boolean dryRun) {
        if (file == null || file.isEmpty()) {
            throw new BusinessValidationException("CSV file must not be empty.");
        }
        try (InputStream in = file.getInputStream()) {
            return seedImporterService.importCsv(in, dryRun);
        } catch (IOException ex) {
            throw new BusinessValidationException("Unable to read uploaded CSV file.");
        }
    }
}
