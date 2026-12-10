package com.placementpilot.backend.company.repository;

import com.placementpilot.backend.company.entity.CompanySource;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CompanySourceRepository extends JpaRepository<CompanySource, UUID> {

    List<CompanySource> findByCompanyIdAndActiveTrue(UUID companyId);
}
