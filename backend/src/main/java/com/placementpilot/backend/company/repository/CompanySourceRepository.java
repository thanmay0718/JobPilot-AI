package com.placementpilot.backend.company.repository;

import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.company.entity.SourceHealthStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CompanySourceRepository extends JpaRepository<CompanySource, UUID> {

    List<CompanySource> findByCompanyIdAndActiveTrue(UUID companyId);

    List<CompanySource> findByCompanyIdOrderByPrimaryDescCreatedAtAsc(UUID companyId);

    Optional<CompanySource> findByCompanyIdAndSourceUrl(UUID companyId, String sourceUrl);

    boolean existsByCompanyIdAndSourceUrl(UUID companyId, String sourceUrl);

    long countByActiveTrue();

    long countByHealthStatus(SourceHealthStatus status);

    @Query("""
            SELECT COUNT(DISTINCT cs.company.id)
            FROM CompanySource cs
            WHERE cs.atsPlatform NOT IN (
                com.placementpilot.backend.company.entity.AtsPlatform.CUSTOM,
                com.placementpilot.backend.company.entity.AtsPlatform.UNKNOWN
            )
            """)
    long countCompaniesWithDetectedAts();
}
