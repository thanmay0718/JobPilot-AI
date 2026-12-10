package com.placementpilot.backend.company.repository;

import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CompanyRepository extends JpaRepository<Company, UUID> {

    Optional<Company> findBySlug(String slug);

    Optional<Company> findByNormalizedDomain(String normalizedDomain);

    Page<Company> findByVerificationStatusAndActiveTrue(CompanyVerificationStatus verificationStatus, Pageable pageable);
}
