package com.placementpilot.backend.job.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import com.placementpilot.backend.company.entity.CompanySource;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * Provenance record linking a canonical job to an observation from a specific discovery source.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "job_source_records")
public class JobSourceRecord extends BaseAuditEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private Job job;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_source_id", nullable = false)
    private JobSource jobSource;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_source_id")
    private CompanySource companySource;

    @Column(name = "external_job_id", nullable = false, length = 255)
    private String externalJobId;

    @Column(name = "original_url", nullable = false, length = 1000)
    private String originalUrl;

    @Column(name = "normalized_url", nullable = false, length = 1000)
    private String normalizedUrl;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "content_hash", nullable = false, length = 64, columnDefinition = "CHAR(64)")
    private String contentHash;

    @Column(name = "collected_at", nullable = false)
    private Instant collectedAt;

    @Column(name = "first_seen_at", nullable = false)
    private Instant firstSeenAt;

    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;

    @Column(name = "is_active_at_source", nullable = false)
    private boolean activeAtSource = true;

    /**
     * Exactly what the provider returned for this observation (raw JSON), preserved
     * for auditability, re-normalization, and provider payload-change tracking.
     */
    @Column(name = "raw_payload", nullable = false, columnDefinition = "TEXT")
    private String rawPayload = "";

    @Enumerated(EnumType.STRING)
    @Column(name = "processing_status", nullable = false, length = 20)
    private ProcessingStatus processingStatus = ProcessingStatus.PENDING;

    @Column(name = "processing_error_category", length = 60)
    private String processingErrorCategory;

    @Enumerated(EnumType.STRING)
    @Column(name = "dedup_decision", length = 40)
    private DedupDecision dedupDecision;

    @Column(name = "dedup_evidence", length = 1000)
    private String dedupEvidence;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "collection_run_id")
    private JobCollectionRun collectionRun;
}
