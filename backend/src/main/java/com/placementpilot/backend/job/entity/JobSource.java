package com.placementpilot.backend.job.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Registry of job discovery source adapters (ATS platforms, career pages, approved feeds).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "job_sources")
public class JobSource extends BaseAuditEntity {

    @Column(name = "source_code", nullable = false, length = 60, unique = true)
    private String sourceCode;

    @Column(name = "source_name", nullable = false, length = 150)
    private String sourceName;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_category", nullable = false, length = 30)
    private JobSourceCategory sourceCategory;

    @Column(name = "base_url", length = 500)
    private String baseUrl;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
