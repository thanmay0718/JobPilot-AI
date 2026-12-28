package com.placementpilot.backend.profile.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import com.placementpilot.backend.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Logical grouping for versioned resume documents belonging to one candidate.
 * Tracks monotonic {@code nextVersionNumber} so version numbers are never reused after deletion.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "resume_collections")
public class ResumeCollection extends BaseAuditEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Column(name = "next_version_number", nullable = false)
    private Integer nextVersionNumber = 2;
}
