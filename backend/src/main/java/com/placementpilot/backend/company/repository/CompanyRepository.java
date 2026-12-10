package com.placementpilot.backend.company.repository;

import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface CompanyRepository extends JpaRepository<Company, UUID> {

    Optional<Company> findBySlug(String slug);

    Optional<Company> findByNormalizedDomain(String normalizedDomain);

    Optional<Company> findByNormalizedName(String normalizedName);

    boolean existsBySlug(String slug);

    boolean existsByNormalizedDomain(String normalizedDomain);

    boolean existsByNormalizedName(String normalizedName);

    Page<Company> findByVerificationStatusAndActiveTrue(CompanyVerificationStatus verificationStatus, Pageable pageable);

    long countByActiveTrue();

    long countByVerificationStatus(CompanyVerificationStatus verificationStatus);

    long countByCareersUrlIsNotNull();

    @Query("""
            SELECT c FROM Company c
            WHERE (:active IS NULL OR c.active = :active)
              AND (:verificationStatus IS NULL OR c.verificationStatus = :verificationStatus)
              AND (:industry IS NULL OR c.industry = :industry)
              AND (:search IS NULL OR LOWER(c.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(c.normalizedDomain) LIKE LOWER(CONCAT('%', :search, '%')))
            """)
    Page<Company> searchCompanies(
            @Param("search") String search,
            @Param("active") Boolean active,
            @Param("verificationStatus") CompanyVerificationStatus verificationStatus,
            @Param("industry") CompanyIndustry industry,
            Pageable pageable
    );
}
