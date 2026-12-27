package com.placementpilot.backend.skill.entity;

import com.placementpilot.backend.common.entity.BaseCreatedEntity;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.user.entity.User;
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
 * Preferred target role category with candidate priority ordering.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "preferred_roles")
public class PreferredRole extends BaseCreatedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "role_category", length = 60)
    private RoleCategory roleCategory;

    @Column(name = "custom_role_label", length = 120)
    private String customRoleLabel;

    @Column(name = "priority_rank", nullable = false)
    private Short priorityRank = 1;
}
