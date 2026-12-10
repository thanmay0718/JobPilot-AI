package com.placementpilot.backend.job.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.company.entity.Company;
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

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Canonical deduplicated job opening across all discovery sources.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "jobs")
public class Job extends BaseAuditEntity {

    public static final Duration EXPIRATION_STALENESS_THRESHOLD = Duration.ofHours(72);

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Column(name = "canonical_url", nullable = false, length = 1000)
    private String canonicalUrl;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "canonical_url_hash", nullable = false, length = 64, unique = true, columnDefinition = "CHAR(64)")
    private String canonicalUrlHash;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "dedup_fingerprint", nullable = false, length = 64, columnDefinition = "CHAR(64)")
    private String dedupFingerprint;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "normalized_title", nullable = false, length = 255)
    private String normalizedTitle;

    @Enumerated(EnumType.STRING)
    @Column(name = "role_category", nullable = false, length = 60)
    private RoleCategory roleCategory;

    @Enumerated(EnumType.STRING)
    @Column(name = "work_mode", nullable = false, length = 20)
    private WorkMode workMode = WorkMode.UNSPECIFIED;

    @Enumerated(EnumType.STRING)
    @Column(name = "employment_type", nullable = false, length = 30)
    private JobEmploymentType employmentType = JobEmploymentType.FULL_TIME;

    @Column(name = "experience_min_years", precision = 4, scale = 1)
    private BigDecimal experienceMinYears;

    @Column(name = "experience_max_years", precision = 4, scale = 1)
    private BigDecimal experienceMaxYears;

    @Column(name = "graduation_year_min")
    private Short graduationYearMin;

    @Column(name = "graduation_year_max")
    private Short graduationYearMax;

    @Column(name = "salary_min", precision = 12, scale = 2)
    private BigDecimal salaryMin;

    @Column(name = "salary_max", precision = 12, scale = 2)
    private BigDecimal salaryMax;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "salary_currency", length = 3, columnDefinition = "CHAR(3)")
    private String salaryCurrency = "INR";

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "required_qualifications", columnDefinition = "TEXT")
    private String requiredQualifications;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private JobStatus status = JobStatus.ACTIVE;

    @Column(name = "posted_at")
    private Instant postedAt;

    @Column(name = "application_deadline")
    private Instant applicationDeadline;

    @Column(name = "first_seen_at", nullable = false)
    private Instant firstSeenAt;

    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;

    @Column(name = "expired_at")
    private Instant expiredAt;

    @Column(name = "repost_count", nullable = false)
    private Integer repostCount = 0;

    @Column(name = "last_reposted_at")
    private Instant lastRepostedAt;

    /**
     * Records a successful source observation. Only transitions from EXPIRED/CLOSED back to ACTIVE
     * increment repostCount and update lastRepostedAt; routine active observations only advance lastSeenAt.
     */
    public void recordSuccessfulObservation(Instant observedAt) {
        Objects.requireNonNull(observedAt, "observedAt must not be null");
        if (this.firstSeenAt == null || observedAt.isBefore(this.firstSeenAt)) {
            this.firstSeenAt = observedAt;
        }
        if (this.lastSeenAt == null || observedAt.isAfter(this.lastSeenAt)) {
            this.lastSeenAt = observedAt;
        }
        if (this.status == JobStatus.EXPIRED || this.status == JobStatus.CLOSED) {
            this.status = JobStatus.ACTIVE;
            this.expiredAt = null;
            this.repostCount = (this.repostCount == null ? 0 : this.repostCount) + 1;
            this.lastRepostedAt = observedAt;
        }
    }

    /**
     * Determines whether an ACTIVE job has exceeded the 72-hour staleness threshold or its deadline.
     */
    public boolean isEligibleForExpiration(Instant evaluationTime) {
        Objects.requireNonNull(evaluationTime, "evaluationTime must not be null");
        if (this.status != JobStatus.ACTIVE) {
            return false;
        }
        Instant staleCutoff = evaluationTime.minus(EXPIRATION_STALENESS_THRESHOLD);
        boolean stale = this.lastSeenAt != null && this.lastSeenAt.isBefore(staleCutoff);
        boolean pastDeadline = this.applicationDeadline != null && this.applicationDeadline.isBefore(evaluationTime);
        return stale || pastDeadline;
    }

    /**
     * Marks an eligible job as EXPIRED during a controlled lifecycle sweep.
     */
    public void markExpired(Instant expiredAt) {
        Objects.requireNonNull(expiredAt, "expiredAt must not be null");
        this.status = JobStatus.EXPIRED;
        this.expiredAt = expiredAt;
    }
}
