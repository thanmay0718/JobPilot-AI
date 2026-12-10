package com.placementpilot.backend.company.repository;

import com.placementpilot.backend.company.entity.CompanyTag;
import com.placementpilot.backend.company.entity.CompanyTagType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CompanyTagRepository extends JpaRepository<CompanyTag, UUID> {

    List<CompanyTag> findByCompanyIdAndTagType(UUID companyId, CompanyTagType tagType);

    boolean existsByCompanyIdAndTagTypeAndTagValue(UUID companyId, CompanyTagType tagType, String tagValue);
}
