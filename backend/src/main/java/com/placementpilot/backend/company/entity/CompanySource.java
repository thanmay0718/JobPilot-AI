package com.placementpilot.backend.company.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Hiring portal or ATS feed associated with a registered company.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "company_sources")
public class CompanySource extends BaseAuditEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Enumerated(EnumType.STRING)
    @Column(name = "ats_platform", nullable = false, length = 40)
    private AtsPlatform atsPlatform = AtsPlatform.UNKNOWN;

    @Column(name = "ats_tenant_identifier", length = 200)
    private String atsTenantIdentifier;

    @Enumerated(EnumType.STRING)
    @Column(name = "job_source_type", nullable = false, length = 30)
    private JobSourceType jobSourceType = JobSourceType.UNKNOWN;

    @Column(name = "source_url", nullable = false, length = 1000)
    private String sourceUrl;

    @Column(name = "is_primary", nullable = false)
    private boolean primary = false;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "last_crawled_at")
    private Instant lastCrawledAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "last_crawl_status", length = 30)
    private CrawlStatus lastCrawlStatus;
}
