package com.placementpilot.backend.matching.entity;

import com.placementpilot.backend.common.entity.BaseCreatedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Versioned matching algorithm configuration for auditability across rescoring runs.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "matching_algorithm_versions")
public class MatchingAlgorithmVersion extends BaseCreatedEntity {

    @Column(name = "version_code", nullable = false, length = 50, unique = true)
    private String versionCode;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
