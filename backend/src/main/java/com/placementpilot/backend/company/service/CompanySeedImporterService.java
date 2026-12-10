package com.placementpilot.backend.company.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.company.dto.CompanyImportSummaryResponse;
import com.placementpilot.backend.company.dto.CompanyImportSummaryResponse.RowError;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.company.entity.CompanyTag;
import com.placementpilot.backend.company.entity.CompanyTagType;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.company.entity.JobSourceType;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.company.repository.CompanySourceRepository;
import com.placementpilot.backend.company.repository.CompanyTagRepository;
import com.placementpilot.backend.discovery.verification.UrlSafetyValidator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Idempotent RFC 4180 CSV importer for the 16-column PlacementPilot company seed specification.
 * Supports dry-run preview mode, invalid-row reporting, and preservation of manual overrides.
 */
@Service
public class CompanySeedImporterService {

    static final List<String> EXPECTED_HEADERS = List.of(
            "company_id",
            "company_name",
            "official_website",
            "careers_url",
            "country",
            "headquarters_location",
            "industry",
            "company_size_category",
            "supported_roles",
            "ats_platform",
            "ats_tenant_identifier",
            "job_source_type",
            "source_url",
            "verification_status",
            "last_verified_at",
            "is_active"
    );

    private final CompanyRepository companyRepository;
    private final CompanySourceRepository companySourceRepository;
    private final CompanyTagRepository companyTagRepository;
    private final UrlSafetyValidator urlSafetyValidator;

    public CompanySeedImporterService(
            CompanyRepository companyRepository,
            CompanySourceRepository companySourceRepository,
            CompanyTagRepository companyTagRepository,
            UrlSafetyValidator urlSafetyValidator
    ) {
        this.companyRepository = companyRepository;
        this.companySourceRepository = companySourceRepository;
        this.companyTagRepository = companyTagRepository;
        this.urlSafetyValidator = urlSafetyValidator;
    }

    @Transactional
    public CompanyImportSummaryResponse importCsv(InputStream csvStream, boolean dryRun) {
        List<List<String>> rows = parseCsv(csvStream);
        if (rows.isEmpty()) {
            throw new BusinessValidationException("CSV file is empty and missing header row.");
        }

        List<String> headers = rows.get(0).stream().map(String::trim).toList();
        if (!EXPECTED_HEADERS.equals(headers)) {
            throw new BusinessValidationException("Invalid CSV headers. Expected: " + String.join(",", EXPECTED_HEADERS));
        }

        int totalRows = rows.size() - 1;
        int validRows = 0;
        int inserted = 0;
        int updated = 0;
        int skippedDuplicates = 0;
        int invalidRows = 0;
        int missingCareersUrls = 0;
        int needsManualVerification = 0;
        List<RowError> rowErrors = new ArrayList<>();

        Set<String> seenSlugsInBatch = new HashSet<>();
        Set<String> seenDomainsInBatch = new HashSet<>();

        for (int i = 1; i < rows.size(); i++) {
            int rowNum = i + 1;
            List<String> cols = rows.get(i);
            if (cols.size() != EXPECTED_HEADERS.size()) {
                invalidRows++;
                rowErrors.add(new RowError(rowNum, cols.isEmpty() ? "" : cols.get(0),
                        "Expected " + EXPECTED_HEADERS.size() + " columns, found " + cols.size()));
                continue;
            }

            try {
                ParsedSeedRow parsed = parseAndValidateRow(cols);
                if (!seenSlugsInBatch.add(parsed.slug()) || !seenDomainsInBatch.add(parsed.normalizedDomain())) {
                    skippedDuplicates++;
                    continue;
                }

                validRows++;
                if (parsed.careersUrl() == null) {
                    missingCareersUrls++;
                }
                if (parsed.verificationStatus() == CompanyVerificationStatus.PENDING_VERIFICATION) {
                    needsManualVerification++;
                }

                Company existing = companyRepository.findByNormalizedDomain(parsed.normalizedDomain())
                        .or(() -> companyRepository.findBySlug(parsed.slug()))
                        .orElse(null);

                if (existing == null) {
                    inserted++;
                    if (!dryRun) {
                        persistNewCompany(parsed);
                    }
                } else {
                    updated++;
                    if (!dryRun) {
                        updateExistingRespectingManualOverride(existing, parsed);
                    }
                }
            } catch (RuntimeException ex) {
                invalidRows++;
                rowErrors.add(new RowError(rowNum, cols.get(0).trim(), ex.getMessage()));
            }
        }

        return new CompanyImportSummaryResponse(
                dryRun,
                totalRows,
                validRows,
                inserted,
                updated,
                skippedDuplicates,
                invalidRows,
                missingCareersUrls,
                needsManualVerification,
                rowErrors
        );
    }

    private void persistNewCompany(ParsedSeedRow parsed) {
        Company company = new Company();
        company.setSlug(parsed.slug());
        company.setName(parsed.companyName());
        company.setNormalizedName(CompanyRegistryService.normalizeCompanyName(parsed.companyName()));
        company.setOfficialWebsite(parsed.officialWebsite());
        company.setNormalizedDomain(parsed.normalizedDomain());
        company.setCareersUrl(parsed.careersUrl());
        company.setCountryCode(parsed.countryCode());
        company.setHeadquartersLocation(parsed.headquartersLocation());
        company.setIndustry(parsed.industry());
        company.setCompanySizeCategory(parsed.companySizeCategory());
        company.setVerificationStatus(parsed.verificationStatus());
        company.setLastVerifiedAt(parsed.lastVerifiedAt());
        company.setActive(parsed.active());
        company.setSourceProvenance("SEED_CSV");
        company.setManualOverride(false);
        company = companyRepository.save(company);

        persistTagsAndSource(company, parsed);
    }

    private void updateExistingRespectingManualOverride(Company existing, ParsedSeedRow parsed) {
        // Never overwrite manually verified/overridden company fields with seed CSV data
        if (!existing.isManualOverride() && existing.getVerificationStatus() != CompanyVerificationStatus.VERIFIED) {
            existing.setName(parsed.companyName());
            existing.setNormalizedName(CompanyRegistryService.normalizeCompanyName(parsed.companyName()));
            existing.setOfficialWebsite(parsed.officialWebsite());
            if (parsed.careersUrl() != null) {
                existing.setCareersUrl(parsed.careersUrl());
            }
            existing.setCountryCode(parsed.countryCode());
            existing.setHeadquartersLocation(parsed.headquartersLocation());
            existing.setIndustry(parsed.industry());
            existing.setCompanySizeCategory(parsed.companySizeCategory());
            existing.setVerificationStatus(parsed.verificationStatus());
            existing.setLastVerifiedAt(parsed.lastVerifiedAt());
            existing.setActive(parsed.active());
            existing.setSourceProvenance("SEED_CSV");
            companyRepository.save(existing);
        }
        persistTagsAndSource(existing, parsed);
    }

    private void persistTagsAndSource(Company company, ParsedSeedRow parsed) {
        for (String roleTag : parsed.supportedRoles()) {
            if (!companyTagRepository.existsByCompanyIdAndTagTypeAndTagValue(
                    company.getId(), CompanyTagType.SUPPORTED_ROLE, roleTag)) {
                CompanyTag tag = new CompanyTag();
                tag.setCompany(company);
                tag.setTagType(CompanyTagType.SUPPORTED_ROLE);
                tag.setTagValue(roleTag);
                companyTagRepository.save(tag);
            }
        }

        if (!companySourceRepository.existsByCompanyIdAndSourceUrl(company.getId(), parsed.sourceUrl())) {
            CompanySource source = new CompanySource();
            source.setCompany(company);
            source.setAtsPlatform(parsed.atsPlatform());
            source.setAtsTenantIdentifier(parsed.atsTenantIdentifier());
            source.setJobSourceType(parsed.jobSourceType());
            source.setSourceUrl(parsed.sourceUrl());
            source.setPrimary(companySourceRepository.findByCompanyIdOrderByPrimaryDescCreatedAtAsc(company.getId()).isEmpty());
            source.setSourceProvenance("SEED_CSV");
            companySourceRepository.save(source);
        }
    }

    private ParsedSeedRow parseAndValidateRow(List<String> cols) {
        String slug = requireNonBlank(cols.get(0), "company_id").toLowerCase(Locale.ROOT);
        String name = requireNonBlank(cols.get(1), "company_name");
        String officialWebsite = urlSafetyValidator.normalizeUrl(requireNonBlank(cols.get(2), "official_website"));
        String normalizedDomain = urlSafetyValidator.extractNormalizedDomain(officialWebsite);

        String rawCareers = cols.get(3).trim();
        String careersUrl = rawCareers.isEmpty() ? null : urlSafetyValidator.normalizeUrl(rawCareers);

        String country = requireNonBlank(cols.get(4), "country").toUpperCase(Locale.ROOT);
        if (country.length() != 2) {
            throw new BusinessValidationException("country must be ISO-3166-1 alpha-2.");
        }
        String hq = requireNonBlank(cols.get(5), "headquarters_location");
        CompanyIndustry industry = parseEnum(CompanyIndustry.class, requireNonBlank(cols.get(6), "industry"), "industry");
        CompanySizeCategory size = parseEnum(CompanySizeCategory.class, requireNonBlank(cols.get(7), "company_size_category"), "company_size_category");

        String rawRoles = requireNonBlank(cols.get(8), "supported_roles");
        List<String> supportedRoles = List.of(rawRoles.split("\\|")).stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        if (supportedRoles.isEmpty()) {
            throw new BusinessValidationException("supported_roles must contain at least one role.");
        }

        AtsPlatform atsPlatform = parseEnum(AtsPlatform.class, requireNonBlank(cols.get(9), "ats_platform"), "ats_platform");
        String tenant = cols.get(10).trim().isEmpty() ? null : cols.get(10).trim();
        JobSourceType sourceType = parseEnum(JobSourceType.class, requireNonBlank(cols.get(11), "job_source_type"), "job_source_type");
        String sourceUrl = urlSafetyValidator.normalizeUrl(requireNonBlank(cols.get(12), "source_url"));
        CompanyVerificationStatus verificationStatus = parseEnum(
                CompanyVerificationStatus.class, requireNonBlank(cols.get(13), "verification_status"), "verification_status"
        );

        String rawLastVerified = cols.get(14).trim();
        Instant lastVerifiedAt = rawLastVerified.isEmpty()
                ? null
                : LocalDate.parse(rawLastVerified).atStartOfDay(ZoneOffset.UTC).toInstant();

        String rawActive = requireNonBlank(cols.get(15), "is_active").toLowerCase(Locale.ROOT);
        if (!"true".equals(rawActive) && !"false".equals(rawActive)) {
            throw new BusinessValidationException("is_active must be true or false.");
        }
        boolean active = Boolean.parseBoolean(rawActive);

        if (verificationStatus == CompanyVerificationStatus.VERIFIED && careersUrl == null) {
            throw new BusinessValidationException("VERIFIED records must provide careers_url.");
        }
        if ((verificationStatus == CompanyVerificationStatus.VERIFIED || verificationStatus == CompanyVerificationStatus.REJECTED)
                && lastVerifiedAt == null) {
            throw new BusinessValidationException("VERIFIED and REJECTED records must provide last_verified_at.");
        }
        if (verificationStatus == CompanyVerificationStatus.REJECTED && active) {
            throw new BusinessValidationException("REJECTED records must have is_active=false.");
        }

        return new ParsedSeedRow(
                slug, name, officialWebsite, normalizedDomain, careersUrl, country, hq,
                industry, size, supportedRoles, atsPlatform, tenant, sourceType, sourceUrl,
                verificationStatus, lastVerifiedAt, active
        );
    }

    private static String requireNonBlank(String value, String field) {
        if (value == null || value.trim().isEmpty()) {
            throw new BusinessValidationException("Missing required field: " + field);
        }
        return value.trim();
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> enumClass, String value, String field) {
        try {
            return Enum.valueOf(enumClass, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessValidationException("Invalid value for " + field + ": " + value);
        }
    }

    static List<List<String>> parseCsv(InputStream inputStream) {
        List<List<String>> records = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            StringBuilder currentRecord = new StringBuilder();
            boolean inQuotes = false;
            int ch;
            while ((ch = reader.read()) != -1) {
                char c = (char) ch;
                if (c == '"') {
                    inQuotes = !inQuotes;
                    currentRecord.append(c);
                } else if ((c == '\n' || c == '\r') && !inQuotes) {
                    if (currentRecord.length() > 0) {
                        records.add(splitCsvLine(currentRecord.toString()));
                        currentRecord.setLength(0);
                    }
                } else {
                    currentRecord.append(c);
                }
            }
            if (currentRecord.length() > 0) {
                records.add(splitCsvLine(currentRecord.toString()));
            }
        } catch (IOException ex) {
            throw new BusinessValidationException("Unable to read CSV stream.");
        }
        return records;
    }

    private static List<String> splitCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == ',' && !inQuotes) {
                fields.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        fields.add(current.toString());
        return fields;
    }

    private record ParsedSeedRow(
            String slug,
            String companyName,
            String officialWebsite,
            String normalizedDomain,
            String careersUrl,
            String countryCode,
            String headquartersLocation,
            CompanyIndustry industry,
            CompanySizeCategory companySizeCategory,
            List<String> supportedRoles,
            AtsPlatform atsPlatform,
            String atsTenantIdentifier,
            JobSourceType jobSourceType,
            String sourceUrl,
            CompanyVerificationStatus verificationStatus,
            Instant lastVerifiedAt,
            boolean active
    ) {
    }
}
