package com.placementpilot.backend.company.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceConflictException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.company.dto.CompanyRequest;
import com.placementpilot.backend.company.dto.CompanyResponse;
import com.placementpilot.backend.company.dto.CompanySourceDtos.CompanySourceRequest;
import com.placementpilot.backend.company.dto.CompanySourceDtos.CompanySourceResponse;
import com.placementpilot.backend.company.dto.DiscoveryOverviewResponse;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.CareersVerificationStatus;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.company.entity.JobSourceType;
import com.placementpilot.backend.company.entity.SourceHealthStatus;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.company.repository.CompanySourceRepository;
import com.placementpilot.backend.discovery.ats.AtsDetectionEvidence;
import com.placementpilot.backend.discovery.ats.AtsDetectionResult;
import com.placementpilot.backend.discovery.ats.AtsDetectionService;
import com.placementpilot.backend.discovery.health.SourceHealthService;
import com.placementpilot.backend.discovery.verification.CareersUrlVerificationService;
import com.placementpilot.backend.discovery.verification.CareersVerificationResult;
import com.placementpilot.backend.discovery.verification.UrlSafetyValidator;
import com.placementpilot.backend.job.repository.JobSourceRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Core service for managing the company registry, company career sources,
 * safe URL verification, and ATS detection orchestration.
 */
@Service
public class CompanyRegistryService {

    private final CompanyRepository companyRepository;
    private final CompanySourceRepository companySourceRepository;
    private final JobSourceRepository jobSourceRepository;
    private final UrlSafetyValidator urlSafetyValidator;
    private final CareersUrlVerificationService verificationService;
    private final AtsDetectionService atsDetectionService;
    private final SourceHealthService sourceHealthService;

    public CompanyRegistryService(
            CompanyRepository companyRepository,
            CompanySourceRepository companySourceRepository,
            JobSourceRepository jobSourceRepository,
            UrlSafetyValidator urlSafetyValidator,
            CareersUrlVerificationService verificationService,
            AtsDetectionService atsDetectionService,
            SourceHealthService sourceHealthService
    ) {
        this.companyRepository = companyRepository;
        this.companySourceRepository = companySourceRepository;
        this.jobSourceRepository = jobSourceRepository;
        this.urlSafetyValidator = urlSafetyValidator;
        this.verificationService = verificationService;
        this.atsDetectionService = atsDetectionService;
        this.sourceHealthService = sourceHealthService;
    }

    @Transactional(readOnly = true)
    public Page<CompanyResponse> listCompanies(
            String search,
            Boolean active,
            CompanyVerificationStatus verificationStatus,
            CompanyIndustry industry,
            Pageable pageable
    ) {
        String normalizedSearch = (search == null || search.isBlank()) ? null : search.trim();
        return companyRepository.searchCompanies(normalizedSearch, active, verificationStatus, industry, pageable)
                .map(CompanyRegistryService::toCompanyResponse);
    }

    @Transactional(readOnly = true)
    public CompanyResponse getCompany(UUID id) {
        return toCompanyResponse(findCompany(id));
    }

    @Transactional
    public CompanyResponse createCompany(CompanyRequest request) {
        String slug = normalizeSlug(request.slug());
        String normalizedName = normalizeCompanyName(request.name());
        String officialWebsite = urlSafetyValidator.normalizeUrl(request.officialWebsite());
        String normalizedDomain = urlSafetyValidator.extractNormalizedDomain(officialWebsite);
        String careersUrl = normalizeOptionalUrl(request.careersUrl());

        if (companyRepository.existsBySlug(slug)) {
            throw new ResourceConflictException("Company with slug already exists: " + slug);
        }
        if (companyRepository.existsByNormalizedDomain(normalizedDomain)) {
            throw new ResourceConflictException("Company with domain already exists: " + normalizedDomain);
        }
        if (companyRepository.existsByNormalizedName(normalizedName)) {
            throw new ResourceConflictException("Company with normalized name already exists: " + request.name().trim());
        }

        Company company = new Company();
        company.setSlug(slug);
        company.setName(request.name().trim());
        company.setNormalizedName(normalizedName);
        company.setOfficialWebsite(officialWebsite);
        company.setNormalizedDomain(normalizedDomain);
        company.setCareersUrl(careersUrl);
        company.setIndustry(request.industry());
        company.setDescription(trimToNull(request.description()));
        company.setCountryCode(request.countryCode().trim().toUpperCase(Locale.ROOT));
        company.setHeadquartersLocation(request.headquartersLocation().trim());
        company.setCompanySizeCategory(request.companySizeCategory());
        company.setVerificationStatus(request.verificationStatus() != null
                ? request.verificationStatus()
                : CompanyVerificationStatus.PENDING_VERIFICATION);
        if (company.getVerificationStatus() == CompanyVerificationStatus.VERIFIED) {
            company.setLastVerifiedAt(Instant.now());
        }
        company.setDiscoveryPriority(request.discoveryPriority() != null ? request.discoveryPriority() : 100);
        company.setSourceProvenance("ADMIN_MANUAL");
        company.setManualOverride(true);

        return toCompanyResponse(companyRepository.save(company));
    }

    @Transactional
    public CompanyResponse updateCompany(UUID id, CompanyRequest request) {
        Company company = findCompany(id);
        String slug = normalizeSlug(request.slug());
        String normalizedName = normalizeCompanyName(request.name());
        String officialWebsite = urlSafetyValidator.normalizeUrl(request.officialWebsite());
        String normalizedDomain = urlSafetyValidator.extractNormalizedDomain(officialWebsite);
        String careersUrl = normalizeOptionalUrl(request.careersUrl());

        if (!slug.equals(company.getSlug()) && companyRepository.existsBySlug(slug)) {
            throw new ResourceConflictException("Company with slug already exists: " + slug);
        }
        if (!normalizedDomain.equals(company.getNormalizedDomain())
                && companyRepository.existsByNormalizedDomain(normalizedDomain)) {
            throw new ResourceConflictException("Company with domain already exists: " + normalizedDomain);
        }
        if (!normalizedName.equals(company.getNormalizedName())
                && companyRepository.existsByNormalizedName(normalizedName)) {
            throw new ResourceConflictException("Company with normalized name already exists: " + request.name().trim());
        }

        company.setSlug(slug);
        company.setName(request.name().trim());
        company.setNormalizedName(normalizedName);
        company.setOfficialWebsite(officialWebsite);
        company.setNormalizedDomain(normalizedDomain);
        company.setCareersUrl(careersUrl);
        company.setIndustry(request.industry());
        company.setDescription(trimToNull(request.description()));
        company.setCountryCode(request.countryCode().trim().toUpperCase(Locale.ROOT));
        company.setHeadquartersLocation(request.headquartersLocation().trim());
        company.setCompanySizeCategory(request.companySizeCategory());
        if (request.verificationStatus() != null) {
            company.setVerificationStatus(request.verificationStatus());
            if (request.verificationStatus() == CompanyVerificationStatus.VERIFIED && company.getLastVerifiedAt() == null) {
                company.setLastVerifiedAt(Instant.now());
            }
        }
        if (request.discoveryPriority() != null) {
            company.setDiscoveryPriority(request.discoveryPriority());
        }
        company.setManualOverride(true);
        company.setSourceProvenance("ADMIN_MANUAL");

        return toCompanyResponse(companyRepository.save(company));
    }

    @Transactional
    public CompanyResponse updateCompanyStatus(UUID id, boolean active) {
        Company company = findCompany(id);
        company.setActive(active);
        return toCompanyResponse(companyRepository.save(company));
    }

    @Transactional(readOnly = true)
    public List<CompanySourceResponse> listCompanySources(UUID companyId) {
        findCompany(companyId);
        return companySourceRepository.findByCompanyIdOrderByPrimaryDescCreatedAtAsc(companyId).stream()
                .map(CompanyRegistryService::toCompanySourceResponse)
                .toList();
    }

    @Transactional
    public CompanySourceResponse addCompanySource(UUID companyId, CompanySourceRequest request) {
        Company company = findCompany(companyId);
        String sourceUrl = urlSafetyValidator.normalizeUrl(request.sourceUrl());
        if (companySourceRepository.existsByCompanyIdAndSourceUrl(companyId, sourceUrl)) {
            throw new ResourceConflictException("Source URL already exists for this company.");
        }

        if (request.primary()) {
            clearPrimaryFlag(companyId);
        }

        CompanySource source = new CompanySource();
        source.setCompany(company);
        source.setAtsPlatform(request.atsPlatform());
        source.setAtsTenantIdentifier(trimToNull(request.atsTenantIdentifier()));
        source.setJobSourceType(request.jobSourceType());
        source.setSourceUrl(sourceUrl);
        source.setPrimary(request.primary());
        source.setSourcePriority(request.sourcePriority() != null ? request.sourcePriority() : 100);
        source.setSourceProvenance("ADMIN_MANUAL");

        return toCompanySourceResponse(companySourceRepository.save(source));
    }

    @Transactional
    public CompanySourceResponse updateCompanySource(UUID sourceId, CompanySourceRequest request) {
        CompanySource source = findCompanySource(sourceId);
        String sourceUrl = urlSafetyValidator.normalizeUrl(request.sourceUrl());
        UUID companyId = source.getCompany().getId();

        if (!sourceUrl.equals(source.getSourceUrl())
                && companySourceRepository.existsByCompanyIdAndSourceUrl(companyId, sourceUrl)) {
            throw new ResourceConflictException("Source URL already exists for this company.");
        }
        if (request.primary() && !source.isPrimary()) {
            clearPrimaryFlag(companyId);
        }

        source.setAtsPlatform(request.atsPlatform());
        source.setAtsTenantIdentifier(trimToNull(request.atsTenantIdentifier()));
        source.setJobSourceType(request.jobSourceType());
        source.setSourceUrl(sourceUrl);
        source.setPrimary(request.primary());
        if (request.sourcePriority() != null) {
            source.setSourcePriority(request.sourcePriority());
        }

        return toCompanySourceResponse(companySourceRepository.save(source));
    }

    @Transactional
    public CompanySourceResponse updateCompanySourceStatus(UUID sourceId, boolean active) {
        CompanySource source = findCompanySource(sourceId);
        source.setActive(active);
        if (!active) {
            source.setHealthStatus(SourceHealthStatus.DISABLED);
        } else if (source.getHealthStatus() == SourceHealthStatus.DISABLED) {
            source.setHealthStatus(source.getConsecutiveFailureCount() > 0
                    ? SourceHealthStatus.DEGRADED
                    : SourceHealthStatus.UNKNOWN);
        }
        return toCompanySourceResponse(companySourceRepository.save(source));
    }

    @Transactional
    public CompanySourceResponse verifyCompanySource(UUID sourceId) {
        CompanySource source = findCompanySource(sourceId);
        CareersVerificationResult result = verificationService.verify(source.getSourceUrl());

        if (result.status() == CareersVerificationStatus.VERIFIED
                || result.status() == CareersVerificationStatus.REDIRECTED) {
            sourceHealthService.recordCompanySourceSuccess(source, result.httpStatus(), result.responseDurationMs(), result.checkedAt());
            source.setVerificationStatus(result.status());
        } else {
            sourceHealthService.recordCompanySourceFailure(
                    source, result.httpStatus(), result.errorCategory(), result.responseDurationMs(), result.checkedAt()
            );
            // Do not overwrite an already-verified official source with an unverified transient state
            if (source.getVerificationStatus() != CareersVerificationStatus.VERIFIED) {
                source.setVerificationStatus(result.status());
            }
        }

        Company company = source.getCompany();
        company.setCareersLastCheckedAt(result.checkedAt());
        company.setCareersCheckNotes(trimToLength(result.reason(), 500));
        if (company.getCareersVerificationStatus() != CareersVerificationStatus.VERIFIED
                || result.status() == CareersVerificationStatus.VERIFIED) {
            company.setCareersVerificationStatus(result.status());
        }
        companyRepository.save(company);

        return toCompanySourceResponse(companySourceRepository.save(source));
    }

    @Transactional
    public AtsDetectionResult detectAtsForCompany(UUID companyId) {
        Company company = findCompany(companyId);
        List<CompanySource> existingSources = companySourceRepository.findByCompanyIdOrderByPrimaryDescCreatedAtAsc(companyId);
        String targetUrl = company.getCareersUrl();
        if (targetUrl == null && !existingSources.isEmpty()) {
            targetUrl = existingSources.get(0).getSourceUrl();
        }
        if (targetUrl == null) {
            throw new BusinessValidationException("Company has no careers URL or company source to inspect.");
        }

        AtsDetectionResult detection = atsDetectionService.detect(targetUrl);
        String effectiveUrl = detection.finalUrl() != null ? detection.finalUrl() : targetUrl;

        CompanySource source = companySourceRepository.findByCompanyIdAndSourceUrl(companyId, effectiveUrl)
                .orElseGet(() -> {
                    CompanySource created = new CompanySource();
                    created.setCompany(company);
                    created.setSourceUrl(effectiveUrl);
                    created.setPrimary(existingSources.isEmpty());
                    created.setSourceProvenance("ATS_DETECTION");
                    return created;
                });

        source.setAtsPlatform(detection.detectedProvider());
        source.setAtsTenantIdentifier(detection.tenantIdentifier());
        source.setJobSourceType(resolveJobSourceType(detection.detectedProvider()));
        source.setAtsConfidence(detection.confidence());
        source.setAtsConfidenceScore((short) detection.confidenceScore());
        source.setAtsEvidence(formatEvidence(detection.evidence()));
        source.setLastCheckedAt(detection.detectedAt());

        if (detection.verificationStatus() == CareersVerificationStatus.VERIFIED
                || detection.verificationStatus() == CareersVerificationStatus.REDIRECTED) {
            source.setVerificationStatus(detection.verificationStatus());
            sourceHealthService.recordCompanySourceSuccess(source, 200, 0L, detection.detectedAt());
        } else if (source.getVerificationStatus() != CareersVerificationStatus.VERIFIED) {
            source.setVerificationStatus(detection.verificationStatus());
        }

        companySourceRepository.save(source);

        company.setCareersLastCheckedAt(detection.detectedAt());
        company.setCareersCheckNotes(trimToLength(detection.notes(), 500));
        if (company.getCareersVerificationStatus() != CareersVerificationStatus.VERIFIED
                || detection.verificationStatus() == CareersVerificationStatus.VERIFIED) {
            company.setCareersVerificationStatus(detection.verificationStatus());
        }
        companyRepository.save(company);

        return detection;
    }

    @Transactional(readOnly = true)
    public List<CompanySourceResponse> getAtsDetection(UUID companyId) {
        return listCompanySources(companyId);
    }

    @Transactional(readOnly = true)
    public DiscoveryOverviewResponse getOverview() {
        return new DiscoveryOverviewResponse(
                companyRepository.count(),
                companyRepository.countByActiveTrue(),
                companyRepository.countByVerificationStatus(CompanyVerificationStatus.VERIFIED),
                companyRepository.countByCareersUrlIsNotNull(),
                companySourceRepository.countCompaniesWithDetectedAts(),
                companyRepository.countByVerificationStatus(CompanyVerificationStatus.PENDING_VERIFICATION),
                companySourceRepository.countByActiveTrue(),
                companySourceRepository.countByHealthStatus(SourceHealthStatus.HEALTHY),
                companySourceRepository.countByHealthStatus(SourceHealthStatus.DEGRADED),
                companySourceRepository.countByHealthStatus(SourceHealthStatus.FAILING),
                jobSourceRepository.countByActiveTrue(),
                jobSourceRepository.countByHealthStatus(SourceHealthStatus.HEALTHY),
                jobSourceRepository.countByHealthStatus(SourceHealthStatus.DEGRADED),
                jobSourceRepository.countByHealthStatus(SourceHealthStatus.FAILING)
        );
    }

    private void clearPrimaryFlag(UUID companyId) {
        for (CompanySource existing : companySourceRepository.findByCompanyIdOrderByPrimaryDescCreatedAtAsc(companyId)) {
            if (existing.isPrimary()) {
                existing.setPrimary(false);
                companySourceRepository.save(existing);
            }
        }
    }

    private Company findCompany(UUID id) {
        return companyRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Company not found."));
    }

    private CompanySource findCompanySource(UUID id) {
        return companySourceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Company source not found."));
    }

    private String normalizeOptionalUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        return urlSafetyValidator.normalizeUrl(rawUrl);
    }

    public static String normalizeSlug(String raw) {
        return raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9-]+", "-");
    }

    public static String normalizeCompanyName(String raw) {
        return raw.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static JobSourceType resolveJobSourceType(AtsPlatform platform) {
        return switch (platform) {
            case GREENHOUSE, LEVER, ASHBY, SMARTRECRUITERS -> JobSourceType.ATS_API;
            case WORKDAY, ICIMS, WORKABLE, TALEO -> JobSourceType.ATS_BOARD;
            case CUSTOM -> JobSourceType.CAREER_PAGE;
            case UNKNOWN -> JobSourceType.UNKNOWN;
        };
    }

    private static String formatEvidence(List<AtsDetectionEvidence> evidence) {
        return evidence.stream()
                .map(e -> e.signalType() + "(" + e.weight() + "): " + e.detail())
                .collect(Collectors.joining("; "));
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String trimToLength(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }

    public static CompanyResponse toCompanyResponse(Company c) {
        return new CompanyResponse(
                c.getId(),
                c.getSlug(),
                c.getName(),
                c.getNormalizedName(),
                c.getOfficialWebsite(),
                c.getNormalizedDomain(),
                c.getCareersUrl(),
                c.getIndustry(),
                c.getDescription(),
                c.getCountryCode(),
                c.getHeadquartersLocation(),
                c.getCompanySizeCategory(),
                c.getVerificationStatus(),
                c.getCareersVerificationStatus(),
                c.getCareersLastCheckedAt(),
                c.getCareersCheckNotes(),
                c.getLastVerifiedAt(),
                c.isActive(),
                c.getDiscoveryPriority(),
                c.getSourceProvenance(),
                c.isManualOverride(),
                c.getCreatedAt(),
                c.getUpdatedAt()
        );
    }

    public static CompanySourceResponse toCompanySourceResponse(CompanySource cs) {
        return new CompanySourceResponse(
                cs.getId(),
                cs.getCompany().getId(),
                cs.getAtsPlatform(),
                cs.getAtsTenantIdentifier(),
                cs.getJobSourceType(),
                cs.getSourceUrl(),
                cs.isPrimary(),
                cs.isActive(),
                cs.getVerificationStatus(),
                cs.getHealthStatus(),
                cs.getAtsConfidence(),
                cs.getAtsConfidenceScore(),
                cs.getAtsEvidence(),
                cs.getLastCheckedAt(),
                cs.getLastSuccessAt(),
                cs.getLastFailureAt(),
                cs.getFailureCount(),
                cs.getConsecutiveFailureCount(),
                cs.getLastHttpStatus(),
                cs.getLastErrorCategory(),
                cs.getLastResponseDurationMs(),
                cs.getSourcePriority(),
                cs.getSourceProvenance(),
                cs.getLastCrawledAt(),
                cs.getLastCrawlStatus(),
                cs.getCreatedAt(),
                cs.getUpdatedAt()
        );
    }
}
