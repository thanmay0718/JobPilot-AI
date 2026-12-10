package com.placementpilot.backend.company.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * Target employer in the PlacementPilot AI company registry.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "companies")
public class Company extends BaseAuditEntity {

    @Column(name = "slug", nullable = false, length = 120, unique = true)
    private String slug;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "normalized_name", length = 200)
    private String normalizedName;

    @Column(name = "official_website", nullable = false, length = 500)
    private String officialWebsite;

    @Column(name = "normalized_domain", nullable = false, length = 255, unique = true)
    private String normalizedDomain;

    @Column(name = "careers_url", length = 500)
    private String careersUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "industry", nullable = false, length = 40)
    private CompanyIndustry industry;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "country_code", nullable = false, length = 2, columnDefinition = "CHAR(2)")
    private String countryCode = "IN";

    @Column(name = "headquarters_location", nullable = false, length = 150)
    private String headquartersLocation;

    @Enumerated(EnumType.STRING)
    @Column(name = "company_size_category", nullable = false, length = 30)
    private CompanySizeCategory companySizeCategory;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false, length = 30)
    private CompanyVerificationStatus verificationStatus = CompanyVerificationStatus.PENDING_VERIFICATION;

    @Column(name = "last_verified_at")
    private Instant lastVerifiedAt;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "discovery_priority", nullable = false)
    private int discoveryPriority = 100;

    @Column(name = "source_provenance", length = 100)
    private String sourceProvenance;

    @Column(name = "manual_override", nullable = false)
    private boolean manualOverride = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "careers_verification_status", nullable = false, length = 40)
    private CareersVerificationStatus careersVerificationStatus = CareersVerificationStatus.NOT_CHECKED;

    @Column(name = "careers_last_checked_at")
    private Instant careersLastCheckedAt;

    @Column(name = "careers_check_notes", length = 500)
    private String careersCheckNotes;
}
