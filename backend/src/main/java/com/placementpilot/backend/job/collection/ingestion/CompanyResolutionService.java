package com.placementpilot.backend.job.collection.ingestion;

import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.company.repository.CompanyRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Safely resolves company identity for multi-company aggregator observations.
 * Never fabricates or auto-creates trusted {@link Company} rows from unverified
 * aggregator input; unknown or ambiguous companies are returned as unresolved.
 */
@Service
public class CompanyResolutionService {

    private final CompanyRepository companyRepository;

    public CompanyResolutionService(CompanyRepository companyRepository) {
        this.companyRepository = companyRepository;
    }

    public ResolutionResult resolve(String claimedCompanyName, String claimedDomain) {
        // 1. Highest confidence: exact normalized domain match against active verified company.
        if (claimedDomain != null && !claimedDomain.isBlank()) {
            String domain = claimedDomain.trim().toLowerCase(Locale.ROOT);
            Optional<Company> byDomain = companyRepository.findByNormalizedDomain(domain);
            if (byDomain.isPresent() && isTrustedActive(byDomain.get())) {
                return ResolutionResult.resolved(byDomain.get(), "NORMALIZED_DOMAIN");
            }
        }

        // 2. Fallback: exact normalized name match — ambiguous if >1 company matches.
        if (claimedCompanyName != null && !claimedCompanyName.isBlank()) {
            String normalizedName = claimedCompanyName.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            List<Company> matches = companyRepository.findAll().stream()
                    .filter(this::isTrustedActive)
                    .filter(c -> normalizedName.equals(c.getNormalizedName()))
                    .toList();
            if (matches.size() == 1) {
                return ResolutionResult.resolved(matches.get(0), "NORMALIZED_NAME");
            }
            if (matches.size() > 1) {
                return ResolutionResult.unresolved(ResolutionStatus.AMBIGUOUS_COMPANY,
                        "Multiple verified companies match normalized name.");
            }
        }

        return ResolutionResult.unresolved(ResolutionStatus.UNKNOWN_COMPANY,
                "No active verified company matches observation metadata.");
    }

    private boolean isTrustedActive(Company company) {
        return company.isActive() && company.getVerificationStatus() == CompanyVerificationStatus.VERIFIED;
    }

    public enum ResolutionStatus {
        RESOLVED,
        UNKNOWN_COMPANY,
        AMBIGUOUS_COMPANY
    }

    public record ResolutionResult(
            ResolutionStatus status,
            Company company,
            String evidence
    ) {
        public static ResolutionResult resolved(Company company, String evidence) {
            return new ResolutionResult(ResolutionStatus.RESOLVED, company, evidence);
        }

        public static ResolutionResult unresolved(ResolutionStatus status, String evidence) {
            return new ResolutionResult(status, null, evidence);
        }

        public boolean isResolved() {
            return status == ResolutionStatus.RESOLVED && company != null;
        }
    }
}
