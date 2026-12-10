package com.placementpilot.backend.company.entity;

import com.placementpilot.backend.common.entity.BaseCreatedEntity;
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

/**
 * Normalized company metadata tag (e.g., supported roles, sector tags, hiring tiers).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "company_tags")
public class CompanyTag extends BaseCreatedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Enumerated(EnumType.STRING)
    @Column(name = "tag_type", nullable = false, length = 30)
    private CompanyTagType tagType;

    @Column(name = "tag_value", nullable = false, length = 100)
    private String tagValue;
}
