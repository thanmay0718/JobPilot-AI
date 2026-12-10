package com.placementpilot.backend.skill.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import com.placementpilot.backend.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;

/**
 * Candidate job search and compensation preferences (1:1 with User).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "job_preferences")
public class JobPreference extends BaseAuditEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "remote_preference", nullable = false, length = 30)
    private RemotePreference remotePreference = RemotePreference.ANY;

    @Column(name = "min_expected_salary", precision = 12, scale = 2)
    private BigDecimal minExpectedSalary;

    @Column(name = "max_expected_salary", precision = 12, scale = 2)
    private BigDecimal maxExpectedSalary;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "salary_currency", nullable = false, length = 3, columnDefinition = "CHAR(3)")
    private String salaryCurrency = "INR";

    @Column(name = "min_match_score", nullable = false)
    private Short minMatchScore = 70;

    @Column(name = "notice_period_days")
    private Short noticePeriodDays;
}
