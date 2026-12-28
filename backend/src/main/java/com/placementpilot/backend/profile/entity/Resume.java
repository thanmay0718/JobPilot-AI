package com.placementpilot.backend.profile.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import com.placementpilot.backend.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * Resume metadata stored in PostgreSQL; binary content is stored externally via ResumeStorageService.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "resumes")
public class Resume extends BaseAuditEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "collection_id", nullable = false)
    private ResumeCollection collection;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Column(name = "version_number", nullable = false)
    private Integer versionNumber = 1;

    @Column(name = "change_notes", length = 1000)
    private String changeNotes;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "file_size_bytes", nullable = false)
    private Long fileSizeBytes;

    @Enumerated(EnumType.STRING)
    @Column(name = "storage_provider", nullable = false, length = 30)
    private ResumeStorageProvider storageProvider;

    @Column(name = "storage_key", nullable = false, length = 500, unique = true)
    private String storageKey;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "checksum_sha256", nullable = false, length = 64, columnDefinition = "CHAR(64)")
    private String checksumSha256;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt;

    @Column(name = "is_primary", nullable = false)
    private boolean primary = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "parse_status", nullable = false, length = 30)
    private ResumeParseStatus parseStatus = ResumeParseStatus.PENDING;

    @Column(name = "parsed_at")
    private Instant parsedAt;

    @Override
    @PrePersist
    protected void onPrePersist() {
        super.onPrePersist();
        if (this.uploadedAt == null) {
            this.uploadedAt = getCreatedAt();
        }
    }
}
